/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

import org.iquantum.policies.qtasks.QTaskDurationModel;
import org.iquantum.policies.qtasks.QTaskSchedulerDurationBased;

/**
 * Entry points of the fault-tolerance package.
 */
public final class FaultTolerance {

    /** QTask attribute: execution time (seconds) of a QTask whose length comes from a fault-tolerant plan. */
    public static final String DURATION_ATTRIBUTE = "ft.duration.s";

    private FaultTolerance() {
    }

    /**
     * The QTask scheduler for QNodes that should run fault-tolerant ({@link LogicalQTask}) workloads: the run
     * time of a logical QTask comes from its plan, and ordinary QTasks keep iQuantum's CLOPS timing.
     *
     * @return a new scheduler (one per QNode)
     */
    public static QTaskSchedulerDurationBased scheduler() {
        return new QTaskSchedulerDurationBased(
                QTaskDurationModel.attributeOr(DURATION_ATTRIBUTE, QTaskDurationModel.clops()));
    }
}
