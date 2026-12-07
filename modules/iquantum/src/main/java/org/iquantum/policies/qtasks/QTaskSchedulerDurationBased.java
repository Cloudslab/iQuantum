/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.policies.qtasks;

import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.tasks.QTask;
import org.iquantum.tasks.ResQTask;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A space-shared QTask scheduler (one QTask at a time, first come first served) whose execution times
 * come from a {@link QTaskDurationModel} instead of being derived from CLOPS.
 * <p>
 * This is the scheduler to use whenever a QTask's run time is known from outside the CLOPS model: the
 * hardware-time estimate of a QPUTwin digital twin, the run time of a fault-tolerant (error-corrected)
 * execution plan, or a measured trace. The chosen duration is stored on the QTask as the attribute
 * {@value #DURATION_ATTRIBUTE}.
 */
public class QTaskSchedulerDurationBased extends QTaskSchedulerSpaceShared {

    /** QTask attribute holding the duration (seconds) this scheduler assigned. */
    public static final String DURATION_ATTRIBUTE = "duration.s";

    private final QTaskDurationModel model;
    private final Map<ResQTask, double[]> timing = new IdentityHashMap<>();   // {start, finish}

    /**
     * @param model the duration model
     */
    public QTaskSchedulerDurationBased(QTaskDurationModel model) {
        super();
        if (model == null) {
            throw new IllegalArgumentException("model must not be null");
        }
        this.model = model;
    }

    /**
     * @return the duration model
     */
    public QTaskDurationModel getModel() {
        return model;
    }

    @Override
    public double qtaskSubmit(QTask qTask, double fileTransferTime) {
        ResQTask rql = new ResQTask(qTask);
        if (getQTaskExecList().isEmpty()) {
            // the datacenter ignores updates closer together than the minimal time between events, so the
            // completion check must not be scheduled earlier than that (the finish time itself is kept exact)
            return Math.max(start(rql, CloudSim.clock()), CloudSim.getMinTimeBetweenEvents());
        }
        rql.setQTaskStatus(QTask.QUEUED);
        getQTaskWaitingList().add(rql);
        return 0.0;
    }

    private double start(ResQTask rql, double now) {
        double duration = model.durationOf(rql.getQTask(), getQNode());
        if (!(duration > 0) || Double.isInfinite(duration)) {
            throw new IllegalStateException("duration model returned " + duration + " s for QTask #"
                    + rql.getQTaskId());
        }
        rql.getQTask().setAttribute(DURATION_ATTRIBUTE, duration);
        rql.setQTaskStatus(QTask.RUNNING);
        getQTaskExecList().add(rql);
        timing.put(rql, new double[]{now, now + duration});
        return duration;
    }

    @Override
    public double updateQNodeProcessing(double currentTime, double clops) {
        setCurrentClops(clops);
        List<ResQTask> done = new ArrayList<>();
        for (ResQTask rql : getQTaskExecList()) {
            double[] t = timing.get(rql);
            if (t != null && t[1] <= currentTime + 1e-9) {
                done.add(rql);
            }
        }
        for (ResQTask rql : done) {
            getQTaskExecList().remove(rql);
            timing.remove(rql);
            rql.updateQTaskFinishedSoFar(rql.getRemainingQTaskLength());
            qtaskFinish(rql);
        }
        while (getQTaskExecList().isEmpty() && !getQTaskWaitingList().isEmpty()) {
            ResQTask next = getQTaskWaitingList().remove(0);
            start(next, currentTime);
        }
        setPreviousTime(currentTime);
        double next = Double.MAX_VALUE;
        for (ResQTask rql : getQTaskExecList()) {
            double finish = Math.max(timing.get(rql)[1], currentTime + CloudSim.getMinTimeBetweenEvents());
            next = Math.min(next, finish);
        }
        return next == Double.MAX_VALUE ? 0.0 : next;
    }

    @Override
    protected double progressOf(ResQTask rql) {
        double[] t = timing.get(rql);
        if (t == null) {
            return 0.0;
        }
        double span = t[1] - t[0];
        return span <= 0 ? 1.0 : Math.max(0.0, Math.min(1.0, (CloudSim.clock() - t[0]) / span));
    }

    @Override
    public List<QTask> failAllQTasks() {
        List<QTask> interrupted = super.failAllQTasks();
        timing.clear();
        return interrupted;
    }

    @Override
    public QTask qtaskCancel(int qtaskId) {
        QTask cancelled = super.qtaskCancel(qtaskId);
        timing.keySet().removeIf(r -> r.getQTaskId() == qtaskId);
        return cancelled;
    }
}
