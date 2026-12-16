package br.com.gradechecker.core.port;

import br.com.gradechecker.core.group.Group;
import br.com.gradechecker.core.period.PeriodResolver;

/** Periods (milestones) of a group: those of its class, or the same for every group in an application without classes. */
@FunctionalInterface
public interface GroupPeriods {

    PeriodResolver of(Group group);

    /** The same periods for every group. */
    static GroupPeriods always(PeriodResolver periods) {
        return group -> periods;
    }
}
