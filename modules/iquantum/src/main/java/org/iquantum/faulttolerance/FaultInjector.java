/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.predicates.PredicateAny;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.core.QuantumTags;
import org.iquantum.datacenters.QDatacenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Injects QNode failures and repairs into a running simulation, on the shared CloudSim clock.
 * <p>
 * For every QNode of the given quantum datacenters, the injector draws a time to failure from its
 * {@link FailureModel}; at that time the QNode's datacenter takes it down (the QTasks it was running or queuing
 * go back to their brokers as {@link org.iquantum.tasks.QTask#FAILED_RESOURCE_UNAVAILABLE}), and after a drawn
 * repair time it comes back. Failures stop being injected after the horizon, or as soon as {@link #stop()} is
 * called, so the simulation can end. Explicit failures can also be scheduled with
 * {@link #scheduleFailure(QNode, double, double)}.
 */
public class FaultInjector extends SimEntity {

    /** The injector's own event tags. */
    public enum Tag implements CloudSimTags {
        /** Take a QNode down (data: the QNode). */
        INJECT_FAILURE,
        /** Bring a QNode back (data: the QNode). */
        INJECT_REPAIR
    }

    /**
     * One failure or repair.
     *
     * @param time    the simulated time
     * @param qNodeId the QNode id
     * @param failure {@code true} for a failure, {@code false} for a repair
     */
    public record Event(double time, int qNodeId, boolean failure) {
    }

    private record Planned(QNode node, double downtime) {
    }

    private final List<QDatacenter> datacenters;
    private final FailureModel model;
    private final Random rng;
    private final double horizon;
    private final List<Event> log = new ArrayList<>();
    private final List<Object[]> explicit = new ArrayList<>();
    private boolean stopped;

    /**
     * @param name        the entity name
     * @param datacenters the quantum datacenters whose QNodes may fail
     * @param model       the failure model ({@link FailureModel#none()} for explicit failures only)
     * @param seed        the random seed
     * @param horizon     no failure is injected after this simulated time
     */
    public FaultInjector(String name, List<? extends QDatacenter> datacenters, FailureModel model, long seed,
                         double horizon) {
        super(name);
        if (datacenters == null || datacenters.isEmpty()) {
            throw new IllegalArgumentException("at least one quantum datacenter is needed");
        }
        if (!(horizon > 0)) {
            throw new IllegalArgumentException("horizon must be positive");
        }
        this.datacenters = new ArrayList<>(datacenters);
        this.model = model;
        this.rng = new Random(seed);
        this.horizon = horizon;
    }

    /**
     * Schedules one failure at a fixed time, in addition to the model's failures. Call before the simulation
     * starts.
     *
     * @param node     the QNode
     * @param at       the failure time
     * @param downtime how long it stays down
     */
    public void scheduleFailure(QNode node, double at, double downtime) {
        if (at < 0 || !(downtime > 0)) {
            throw new IllegalArgumentException("time must be non-negative and downtime positive");
        }
        explicit.add(new Object[]{node, at, downtime});
    }

    @Override
    public void startEntity() {
        Log.printlnConcat(getName(), " is starting (", model, ", horizon ", horizon, " s)");
        for (QDatacenter dc : datacenters) {
            for (QNode node : dc.getCharacteristics().getQNodeList()) {
                scheduleNextFailure(node);
            }
        }
        for (Object[] e : explicit) {
            schedule(getId(), (Double) e[1], Tag.INJECT_FAILURE, new Planned((QNode) e[0], (Double) e[2]));
        }
    }

    private void scheduleNextFailure(QNode node) {
        double delay = model.timeToFailure(node, rng);
        if (Double.isFinite(delay) && CloudSim.clock() + delay <= horizon) {
            schedule(getId(), delay, Tag.INJECT_FAILURE, node);
        }
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (stopped) {
            return;
        }
        if (ev.getTag() == Tag.INJECT_FAILURE) {
            QNode node;
            double downtime;
            boolean fromModel;
            if (ev.getData() instanceof Planned p) {
                node = p.node();
                downtime = p.downtime();
                fromModel = false;
            } else {
                node = (QNode) ev.getData();
                downtime = model.timeToRepair(node, rng);
                fromModel = true;
            }
            if (!node.isOperational()) {
                return;     // already down (an explicit and a modelled failure overlapped)
            }
            log.add(new Event(CloudSim.clock(), node.getId(), true));
            sendNow(node.getQDatacenter().getId(), QuantumTags.QNODE_FAILURE, node.getId());
            schedule(getId(), downtime, Tag.INJECT_REPAIR, fromModel ? node : new Planned(node, 0));
        } else if (ev.getTag() == Tag.INJECT_REPAIR) {
            boolean fromModel = !(ev.getData() instanceof Planned);
            QNode node = fromModel ? (QNode) ev.getData() : ((Planned) ev.getData()).node();
            log.add(new Event(CloudSim.clock(), node.getId(), false));
            sendNow(node.getQDatacenter().getId(), QuantumTags.QNODE_REPAIR, node.getId());
            if (fromModel) {
                scheduleNextFailure(node);
            }
        }
    }

    /**
     * Stops injecting: pending failures are cancelled and QNodes that are down are repaired now. Brokers call this
     * once their work is done so that the simulation can end.
     */
    public void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        CloudSim.cancelAll(getId(), new PredicateAny());
        for (QDatacenter dc : datacenters) {
            for (QNode node : dc.getCharacteristics().getQNodeList()) {
                if (!node.isOperational()) {
                    log.add(new Event(CloudSim.clock(), node.getId(), false));
                    sendNow(dc.getId(), QuantumTags.QNODE_REPAIR, node.getId());
                }
            }
        }
    }

    /** @return whether {@link #stop()} has been called */
    public boolean isStopped() {
        return stopped;
    }

    /** @return every failure and repair so far, in time order */
    public List<Event> getEvents() {
        return Collections.unmodifiableList(log);
    }

    /** @return the number of failures injected so far */
    public long getFailureCount() {
        return log.stream().filter(Event::failure).count();
    }

    @Override
    public void shutdownEntity() {
        Log.printlnConcat(getName(), " is shutting down after ", getFailureCount(), " failure(s)");
    }
}
