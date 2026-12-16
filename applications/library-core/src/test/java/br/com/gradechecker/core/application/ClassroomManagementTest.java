package br.com.gradechecker.core.application;

import br.com.gradechecker.core.application.ClassroomManagement.MilestoneDates;
import br.com.gradechecker.core.error.DomainException;
import br.com.gradechecker.core.grading.GradingConfig;
import br.com.gradechecker.core.group.Classroom;
import br.com.gradechecker.core.group.Group;
import br.com.gradechecker.core.history.HistoryCommit;
import br.com.gradechecker.core.history.RepositoryHistory;
import br.com.gradechecker.core.period.Milestones;

import org.junit.Before;
import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

/** Classes (capability core-use-cases): rules of the milestones, archiving, and grades with the dates of each class. */
public class ClassroomManagementTest {

    private final InMemoryPorts.Classes store = new InMemoryPorts.Classes();
    private final InMemoryPorts.Groups groups = new InMemoryPorts.Groups();
    private final InMemoryPorts.Aliases aliases = new InMemoryPorts.Aliases();
    private final InMemoryPorts.Members members = new InMemoryPorts.Members(aliases);
    private final InMemoryPorts.GitHub gitHub = new InMemoryPorts.GitHub();
    private ClassroomManagement classes;
    private GroupManagement management;

    @Before
    public void setUp() {
        groups.classes = store;
        classes = new ClassroomManagement(store, Milestones.DEFAULT_ZONE, Clock.fixed(Instant.parse("2027-12-01T12:00:00Z"), ZoneOffset.UTC));
        management = new GroupManagement(groups, members, gitHub, classes);
    }

    private static DomainException refused(Runnable action) {
        try {
            action.run();
        } catch (DomainException e) {
            return e;
        }
        throw new AssertionError("expected a DomainException");
    }

    private static MilestoneDates m(int number, String start, String end) {
        return new MilestoneDates(number, start, end);
    }

    @Test
    public void refusedMilestones() {
        Object[][] cases = {
                {List.of(m(1, "2027-02-10", null)), "Milestone 1: enter both dates or none."},
                {List.of(m(2, "2027-02-30", "2027-03-31")), "Milestone 2: invalid date."},
                {List.of(m(3, "2027-06-10", "2027-06-01")), "Milestone 3: the start date must not be after the end date."},
                {List.of(m(1, "2027-02-10", "2027-03-31"), m(2, "2027-03-31", "2027-05-01")),
                        "Milestone 2 must start after the end of the previous milestone."},
                // compared with the previous configured one
                {List.of(m(1, "2027-02-10", "2027-03-31"), m(3, "2027-03-01", "2027-05-01")),
                        "Milestone 3 must start after the end of the previous milestone."},
        };
        for (Object[] c : cases) {
            @SuppressWarnings("unchecked") List<MilestoneDates> dates = (List<MilestoneDates>) c[0];
            DomainException e = refused(() -> classes.create("2027-1", dates));
            assertEquals(DomainException.Kind.INVALID, e.getKind());
            assertEquals(c[1], e.getMessage());
        }
        assertTrue(store.findAll().isEmpty());
    }

    @Test
    public void nameIsRequiredAndUniqueEvenAgainstArchivedClasses() {
        assertEquals(ClassroomManagement.NAME_REQUIRED, refused(() -> classes.create(" ", null)).getMessage());
        Classroom old = classes.create("Turma A", null);
        classes.archive(old.getId());
        assertEquals(DomainException.Kind.CONFLICT, refused(() -> classes.create(" turma a ", null)).getKind());
        Classroom other = classes.create("Turma B", null);
        assertEquals("turma b", classes.update(other.getId(), "turma b", null).getName());   // its own name
    }

    @Test
    public void newestFirstAndTheDefaultClass() {
        long a = classes.create("a", null).getId();
        long b = classes.create("b", null).getId();
        assertEquals("b", classes.all().get(0).getName());
        assertEquals(b, classes.current().getId());
        classes.archive(b);
        assertEquals(a, classes.current().getId());
        classes.archive(a);
        assertEquals("none active: the newest one", b, classes.current().getId());
    }

    @Test
    public void archivedClassIsNotEditedAndRepeatedChangesAreNotFound() {
        long id = classes.create("a", null).getId();
        classes.archive(id);
        assertEquals(ClassroomManagement.CLASS_NOT_FOUND, refused(() -> classes.archive(id)).getMessage());
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> classes.update(id, "b", null)).getKind());
        classes.restore(id);
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> classes.restore(id)).getKind());
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> classes.get(99)).getKind());
    }

    @Test
    public void aGroupNeedsAnActiveClass() {
        gitHub.repository("acme/demo", "acme", "demo", false);
        String url = "https://github.com/acme/demo";
        assertEquals(GroupManagement.CLASS_REQUIRED, refused(() -> management.create("A", url, null, "t")).getMessage());
        long first = classes.create("first", null).getId();
        long second = classes.create("second", null).getId();
        classes.archive(first);
        assertEquals(ClassroomManagement.CLASS_NOT_FOUND, refused(() -> management.create("A", url, first, "t")).getMessage());
        assertEquals("checked before calling GitHub", 0, gitHub.calls);

        Group g = management.create("A", url, second, "t");
        assertEquals("second", g.getClassName());
        classes.restore(first);
        assertEquals(first, management.update(g.getId(), "A", url, first, "t").getClassId());

        management.archive(g.getId());
        classes.archive(first);
        assertEquals(GroupManagement.CLASS_ARCHIVED, refused(() -> management.restore(g.getId())).getMessage());
        classes.restore(first);
        assertFalse(management.restore(g.getId()).isArchived());
    }

    /** Same history, two classes with other dates: each milestone counts the commits of its own period. */
    @Test
    public void gradesUseTheMilestonesOfTheClassEvenWhenArchived() {
        long oldClass = classes.create("2027-1", List.of(m(1, "2027-02-10", "2027-03-31"))).getId();
        long newClass = classes.create("2027-2", List.of(m(1, "2027-08-10", "2027-09-30"))).getId();
        long oldGroup = groups.add("old", "https://github.com/acme/old", false, oldClass).getId();
        long newGroup = groups.add("new", "https://github.com/acme/new", false, newClass).getId();
        long gone = groups.add("gone", "https://github.com/acme/gone", true, oldClass).getId();
        for (long id : new long[]{oldGroup, newGroup, gone}) members.addIfAbsent(id, "ana", "Ana", false);
        gitHub.history = r -> {
            List<HistoryCommit> commits = List.of(new HistoryCommit("a", "m", null, "2027-03-01T12:00:00Z", 50, 0, 1, 1, "Ana", "ana@x.com", "ana"));
            boolean inside = r.getSince() == null || r.getSince().compareTo("2027-03-01") < 0;
            return new RepositoryHistory(r.getSince(), r.getUntil(), false, inside ? commits : List.of());
        };
        Membership membership = new Membership(groups, members, aliases, gitHub, GradingConfig.defaults());
        ClassGradesQuery grades = new ClassGradesQuery(management, membership, aliases, gitHub, classes, GradingConfig.defaults());
        ContributionsQuery report = new ContributionsQuery(management, members, aliases, gitHub, classes, GradingConfig.defaults());
        CommitHistoryQuery history = new CommitHistoryQuery(management, aliases, gitHub, classes, GradingConfig.defaults());

        assertEquals(3.0, grades.grades(oldGroup, "t").getStudents().get(0).get("m1"), 0.001);
        assertEquals(0.0, grades.grades(newGroup, "t").getStudents().get(0).get("m1"), 0.001);
        assertEquals("2027-08-10T03:00:00Z", report.report(newGroup, "m1", null, null, "t").getPeriod().getSinceIso());
        assertEquals("2027-02-10T03:00:00Z", history.history(oldGroup, "ana", "m1", null, null, "t").getPeriod().getSinceIso());

        classes.archive(oldClass);
        assertEquals("archived class: still graded with its own dates", 3.0,
                grades.grades(oldGroup, "t").getStudents().get(0).get("m1"), 0.001);
        assertEquals(1, grades.groups(oldClass).size());                       // without the group archived itself
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> grades.grades(gone, "t")).getKind());
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> report.report(oldGroup, "m1", null, null, "t")).getKind());
        assertEquals(DomainException.Kind.NOT_FOUND, refused(() -> history.history(oldGroup, "ana", "all", null, null, "t")).getKind());
        assertEquals(1, management.activeGroups().size());
    }

    /** Only milestone 1 has dates: chart, explanation, report and grades work. */
    @Test
    public void incompleteCalendar() {
        long id = classes.create("x", List.of(m(1, "2027-02-10", "2027-03-31"))).getId();
        long group = groups.add("g", "https://github.com/acme/g", false, id).getId();
        members.addIfAbsent(group, "ana", "Ana", false);
        gitHub.history = r -> new RepositoryHistory(r.getSince(), r.getUntil(), false, List.of(
                new HistoryCommit("a", "m", null, "2027-03-01T12:00:00Z", 50, 0, 1, 1, "Ana", "ana@x.com", "ana"),
                new HistoryCommit("b", "m", null, "2027-05-01T12:00:00Z", 50, 0, 1, 1, "Ana", "ana@x.com", "ana")));
        CommitHistoryQuery.History h = new CommitHistoryQuery(management, aliases, gitHub, classes, GradingConfig.defaults())
                .history(group, "ana", "all", null, null, "t");
        assertEquals(List.of("m1", "outside"), List.of(h.getActivity().getSeries().get(0).getKey(), h.getActivity().getSeries().get(1).getKey()));

        ContributionsQuery.Report r = new ContributionsQuery(management, members, aliases, gitHub, classes, GradingConfig.defaults())
                .report(group, "all", null, null, "t");
        assertNull(r.getRows().get(0).getMilestoneGrades().get("m2"));
        assertEquals(3.0, r.getRows().get(0).getMilestoneGrades().getTotal(), 0.001);
    }
}
