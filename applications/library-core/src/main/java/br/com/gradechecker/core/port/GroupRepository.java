package br.com.gradechecker.core.port;

import br.com.gradechecker.core.group.Group;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Persistence of the groups (capability core-ports), implemented by each application (DynamoDB in the serverless
 * version, JDBC in the Jetty version). A repository URL belongs to one group, active or archived: the implementation
 * reserves it atomically when a group is created or edited. In an application with classes, a group is active only when
 * neither the group nor its class is archived; {@link Group#isArchived()} tells only about the group.
 */
public interface GroupRepository {

    List<Group> findActive();

    List<Group> findArchived();

    /**
     * Groups of a class, active or archived, without the groups archived one by one. An application without classes keeps
     * this default: its active groups.
     */
    default List<Group> findByClassId(long classId) {
        return findActive();
    }

    /** Class id -> number of its groups, without the groups archived one by one; empty in an application without classes. */
    default Map<Long, Integer> countByClassId() {
        return Collections.emptyMap();
    }

    /**
     * The group unless it was archived itself, even when its class is archived (grades of a past class); null otherwise.
     * An application without classes keeps this default.
     */
    default Group findGraded(long id) {
        return findActive(id);
    }

    /** The group, active or archived; null when missing. */
    Group find(long id);

    /** The group when it exists and is active; null otherwise. */
    Group findActive(long id);

    /** Another group (active or archived) with this repository; null when free or used only by {@code exceptGroupId}. */
    Group findByRepository(String repositoryUrl, Long exceptGroupId);

    /**
     * Creates the group (its id is set) and reserves its repository.
     *
     * @throws RepositoryTakenException when the repository belongs to another group
     */
    long create(Group group);

    /**
     * Edits name and repository of an active group; a new repository is reserved and the old one released.
     *
     * @return false when the group is missing or archived
     * @throws RepositoryTakenException when the new repository belongs to another group
     */
    boolean update(Group group);

    /** @return false when the group is missing or already archived */
    boolean archive(long id);

    /** @return false when the group is missing or not archived */
    boolean restore(long id);
}
