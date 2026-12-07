/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.policies.qtasks;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.tasks.QTask;

/**
 * Decides how long a QTask occupies a QNode. Used by {@link QTaskSchedulerDurationBased}, which lets a
 * QTask's execution time come from anywhere: a calibrated timing model, a fault-tolerance plan, or the
 * hardware-time estimate a digital twin returns.
 */
@FunctionalInterface
public interface QTaskDurationModel {

    /**
     * @param qTask the QTask about to start
     * @param qNode the QNode that will run it (may be {@code null} if the scheduler is not bound yet)
     * @return the execution time in seconds, strictly positive
     */
    double durationOf(QTask qTask, QNode qNode);

    /**
     * iQuantum's default timing: {@code layers × shots / CLOPS}.
     *
     * @return the CLOPS-based duration model
     */
    static QTaskDurationModel clops() {
        return (task, node) -> {
            double clops = node == null ? 0.0 : node.getCLOPS();
            if (clops <= 0) {
                throw new IllegalStateException("CLOPS-based timing needs a QNode with positive CLOPS");
            }
            return (double) task.getNumLayers() * task.getNumShots() / clops;
        };
    }

    /**
     * Uses the duration stored in a QTask attribute (seconds) when present, and {@code fallback} otherwise.
     *
     * @param attribute the attribute holding a {@link Number} of seconds
     * @param fallback  the model for QTasks without the attribute
     * @return the combined model
     */
    static QTaskDurationModel attributeOr(String attribute, QTaskDurationModel fallback) {
        return (task, node) -> {
            Object value = task.getAttribute(attribute);
            if (value instanceof Number n && n.doubleValue() > 0) {
                return n.doubleValue();
            }
            return fallback.durationOf(task, node);
        };
    }
}
