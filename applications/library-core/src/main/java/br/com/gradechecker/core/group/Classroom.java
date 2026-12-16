package br.com.gradechecker.core.group;

import br.com.gradechecker.core.period.Milestones;

import java.time.Instant;

/**
 * A class ("turma"): its name, the dates of its milestones and, through {@link Group#getClassId()}, its groups. Archiving
 * a class makes all of its groups inactive, without changing them.
 */
public final class Classroom {

    private final long id;
    private final String name;
    private final Milestones milestones;
    private final Instant archivedAt;   // null = active

    public Classroom(long id, String name, Milestones milestones, Instant archivedAt) {
        this.id = id;
        this.name = name;
        this.milestones = milestones;
        this.archivedAt = archivedAt;
    }

    public long getId() { return id; }
    public String getName() { return name; }
    public Milestones getMilestones() { return milestones; }
    public Instant getArchivedAt() { return archivedAt; }
    public boolean isArchived() { return archivedAt != null; }
}
