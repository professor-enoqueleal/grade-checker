package br.com.gradechecker.core.application;

import br.com.gradechecker.core.grading.GradingConfig;
import br.com.gradechecker.core.group.Group;
import br.com.gradechecker.core.period.PeriodResolver;
import br.com.gradechecker.core.port.GitHubGateway;
import br.com.gradechecker.core.port.GroupPeriods;
import br.com.gradechecker.core.port.IdentityAliasRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Class grades (capability core-use-cases): the groups of a class with their students (no GitHub call), and the grades
 * of one group, the same as the period All of the report. The grades of an archived class can still be read, with the
 * milestones of that class.
 */
public class ClassGradesQuery {

    /** A group and its students. */
    public static final class GroupStudents {
        private final Group group;
        private final List<String> students;

        GroupStudents(Group group, List<String> students) {
            this.group = group;
            this.students = students;
        }

        public Group getGroup() { return group; }
        public List<String> getStudents() { return students; }
    }

    private final GroupManagement groups;
    private final Membership membership;
    private final GroupPeriods groupPeriods;
    private final MilestoneGrades milestoneGrades;

    public ClassGradesQuery(GroupManagement groups, Membership membership, IdentityAliasRepository aliases,
                            GitHubGateway gitHub, PeriodResolver periods, GradingConfig grading) {
        this(groups, membership, aliases, gitHub, GroupPeriods.always(periods), grading);
    }

    public ClassGradesQuery(GroupManagement groups, Membership membership, IdentityAliasRepository aliases,
                            GitHubGateway gitHub, GroupPeriods groupPeriods, GradingConfig grading) {
        this.groups = groups;
        this.membership = membership;
        this.milestoneGrades = new MilestoneGrades(gitHub, aliases, grading);
        this.groupPeriods = groupPeriods;
    }

    /** Active groups by name (ignoring case), then id, with their students. */
    public List<GroupStudents> groups() {
        return withStudents(groups.activeGroups());
    }

    /** Groups of a class, active or archived, by name (ignoring case), then id, with their students. */
    public List<GroupStudents> groups(long classId) {
        return withStudents(groups.groupsOfClass(classId));
    }

    private List<GroupStudents> withStudents(List<Group> found) {
        List<Group> sorted = new ArrayList<>(found);
        sorted.sort(Comparator.comparing((Group g) -> g.getName() == null ? "" : g.getName().toLowerCase(Locale.ROOT))
                .thenComparingLong(Group::getId));
        List<GroupStudents> result = new ArrayList<>();
        for (Group g : sorted) result.add(new GroupStudents(g, membership.students(g.getId())));
        return result;
    }

    /**
     * Grades of the students of a group not archived itself; no GitHub call when it has no students.
     *
     * @throws br.com.gradechecker.core.github.GitHubApiException when GitHub cannot be read
     */
    public MilestoneGrades.GroupGrades grades(long groupId, String accessToken) {
        Group group = groups.gradedGroup(groupId);
        List<String> students = membership.students(groupId);
        if (students.isEmpty()) return new MilestoneGrades.GroupGrades(Collections.emptyList(), Collections.emptyList(), 0);
        return milestoneGrades.grades(groupPeriods.of(group), group, students, accessToken);
    }
}
