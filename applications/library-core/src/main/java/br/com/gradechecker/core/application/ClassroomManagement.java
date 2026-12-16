package br.com.gradechecker.core.application;

import br.com.gradechecker.core.error.DomainException;
import br.com.gradechecker.core.group.Classroom;
import br.com.gradechecker.core.group.Group;
import br.com.gradechecker.core.period.Milestones;
import br.com.gradechecker.core.period.PeriodResolver;
import br.com.gradechecker.core.port.ClassroomRepository;
import br.com.gradechecker.core.port.GroupPeriods;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Classes (capability core-use-cases): list, create, edit, archive and restore, and the periods of a group, resolved with
 * the milestones of its class. A milestone has both dates or none (not configured); the configured ones are in order and
 * never overlap, since a commit counts in one milestone only.
 */
public class ClassroomManagement implements GroupPeriods {

    public static final String CLASS_NOT_FOUND = "Class not found.";
    public static final String NAME_REQUIRED = "The class name is required.";
    public static final String NAME_TAKEN = "There is already a class with this name.";

    /** Dates of one milestone as typed (yyyy-MM-dd); both blank means not configured. */
    public static final class MilestoneDates {
        private final int number;
        private final String start;
        private final String end;

        public MilestoneDates(int number, String start, String end) {
            this.number = number;
            this.start = GroupManagement.blankToNull(start);
            this.end = GroupManagement.blankToNull(end);
        }
    }

    private final ClassroomRepository classes;
    private final ZoneId zone;
    private final Clock clock;

    /** @param zone zone of the milestones of every class */
    public ClassroomManagement(ClassroomRepository classes, ZoneId zone, Clock clock) {
        this.classes = classes;
        this.zone = zone;
        this.clock = clock;
    }

    /** Every class, active and archived, newest (highest id) first. */
    public List<Classroom> all() {
        List<Classroom> all = new ArrayList<>(classes.findAll());
        all.sort(Comparator.comparingLong(Classroom::getId).reversed());
        return all;
    }

    /** The class, active or archived; NOT_FOUND when missing. */
    public Classroom get(long id) {
        Classroom found = classes.find(id);
        if (found == null) throw notFound();
        return found;
    }

    /** The active class; NOT_FOUND when missing or archived. */
    public Classroom active(long id) {
        Classroom found = get(id);
        if (found.isArchived()) throw notFound();
        return found;
    }

    /** The class shown by default: the newest active one or, with none active, the newest one. */
    public Classroom current() {
        List<Classroom> all = all();
        if (all.isEmpty()) throw notFound();
        for (Classroom c : all) if (!c.isArchived()) return c;
        return all.get(0);
    }

    public Classroom create(String name, List<MilestoneDates> dates) {
        String checked = name(name, 0);
        return classes.create(checked, milestones(dates));
    }

    /** Replaces name and milestones of an active class; the grades of its groups follow the new dates. */
    public Classroom update(long id, String name, List<MilestoneDates> dates) {
        active(id);
        String checked = name(name, id);
        if (!classes.update(id, checked, milestones(dates))) throw notFound();
        return get(id);
    }

    public Classroom archive(long id) {
        if (!classes.archive(id)) throw notFound();
        return get(id);
    }

    public Classroom restore(long id) {
        if (!classes.restore(id)) throw notFound();
        return get(id);
    }

    @Override
    public PeriodResolver of(Group group) {
        return periods(get(group.getClassId()));
    }

    public PeriodResolver periods(Classroom classroom) {
        return new PeriodResolver(classroom.getMilestones(), clock);
    }

    private String name(String typed, long editedId) {
        String name = GroupManagement.blankToNull(typed);
        if (name == null) throw invalid(NAME_REQUIRED);
        if (name.length() > GroupManagement.MAX_NAME) name = name.substring(0, GroupManagement.MAX_NAME);
        for (Classroom c : classes.findAll()) {
            if (c.getId() != editedId && c.getName().equalsIgnoreCase(name)) throw DomainException.conflict("class_exists", NAME_TAKEN);
        }
        return name;
    }

    private Milestones milestones(List<MilestoneDates> typed) {
        LocalDate[] dates = new LocalDate[Milestones.COUNT * 2];
        LocalDate previousEnd = null;
        for (int n = 1; n <= Milestones.COUNT; n++) {
            MilestoneDates m = find(typed, n);
            if (m == null || (m.start == null && m.end == null)) continue;
            if (m.start == null || m.end == null) throw invalid("Milestone " + n + ": enter both dates or none.");
            LocalDate start = date(n, m.start);
            LocalDate end = date(n, m.end);
            if (start.isAfter(end)) throw invalid("Milestone " + n + ": the start date must not be after the end date.");
            if (previousEnd != null && !start.isAfter(previousEnd)) {
                throw invalid("Milestone " + n + " must start after the end of the previous milestone.");
            }
            dates[(n - 1) * 2] = start;
            dates[(n - 1) * 2 + 1] = end;
            previousEnd = end;
        }
        return Milestones.ofDates(zone, dates);
    }

    private static MilestoneDates find(List<MilestoneDates> typed, int number) {
        if (typed != null) for (MilestoneDates m : typed) if (m.number == number) return m;
        return null;
    }

    private static LocalDate date(int number, String value) {
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() >= 2000 && date.getYear() <= 9999) return date;
        } catch (DateTimeException e) {
            // falls through
        }
        throw invalid("Milestone " + number + ": invalid date.");
    }

    private static DomainException invalid(String message) {
        return DomainException.invalid("bad_request", message);
    }

    static DomainException notFound() {
        return DomainException.notFound("not_found", CLASS_NOT_FOUND);
    }
}
