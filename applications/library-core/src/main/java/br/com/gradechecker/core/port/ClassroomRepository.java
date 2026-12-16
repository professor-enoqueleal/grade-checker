package br.com.gradechecker.core.port;

import br.com.gradechecker.core.group.Classroom;
import br.com.gradechecker.core.period.Milestones;

import java.util.List;

/** Persistence of the classes (capability core-ports), implemented by the applications that have classes. */
public interface ClassroomRepository {

    /** Every class, active and archived. */
    List<Classroom> findAll();

    /** The class, active or archived; null when missing. */
    Classroom find(long id);

    /** Creates an active class with the next id and returns it. */
    Classroom create(String name, Milestones milestones);

    /**
     * Replaces name and milestones of an active class.
     *
     * @return false when the class is missing or archived
     */
    boolean update(long id, String name, Milestones milestones);

    /** @return false when the class is missing or already archived */
    boolean archive(long id);

    /** @return false when the class is missing or not archived */
    boolean restore(long id);
}
