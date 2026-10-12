package org.iquantum.core;

import org.cloudbus.cloudsim.core.CloudSim;

import java.util.Calendar;
import java.util.List;

/**
 * Entry point for quantum simulations. It plays the role {@code iQuantum.init(...)} had in the
 * original iQuantum toolkit, but runs on top of the CloudSim engine: it initialises CloudSim
 * and additionally creates the {@link QuantumInformationService}.
 * <p>
 * Typical use:
 * <pre>{@code
 * QuantumSim.init(numUsers, Calendar.getInstance(), false);
 * ... create quantum datacenters and brokers ...
 * CloudSim.startSimulation();
 * CloudSim.stopSimulation();
 * }</pre>
 *
 * @since iQuantum Toolkit 1.0
 */
public final class QuantumSim {

    private static QuantumInformationService qis = null;
    private static boolean traceFlag = false;

    private QuantumSim() {
    }

    /**
     * Initialises CloudSim and the quantum entities. Must be called before creating any entity.
     *
     * @param numUser   the number of users (brokers) that take part in the simulation
     * @param cal       the simulation calendar, or {@code null} to use the current time
     * @param traceFlag {@code true} if the simulation trace needs to be written
     */
    public static void init(int numUser, Calendar cal, boolean traceFlag) {
        // CloudSim's three-argument init keeps the previous simulation's event gap; start from the default
        init(numUser, cal, traceFlag, CloudSimState.DEFAULT_MIN_TIME_BETWEEN_EVENTS);
    }

    /**
     * Initialises CloudSim and the quantum entities.
     *
     * @param numUser             the number of users (brokers) that take part in the simulation
     * @param cal                 the simulation calendar, or {@code null} to use the current time
     * @param traceFlag           {@code true} if the simulation trace needs to be written
     * @param minTimeBetweenEvents the minimum time difference between two events
     */
    public static void init(int numUser, Calendar cal, boolean traceFlag, double minTimeBetweenEvents) {
        CloudSim.init(numUser, cal, traceFlag, minTimeBetweenEvents);
        CloudSimState.resetNetworkTopology();
        initQuantum(traceFlag);
    }

    private static void initQuantum(boolean trace) {
        QuantumSim.traceFlag = trace;
        qis = new QuantumInformationService();
    }

    /**
     * Gets the id of the quantum information service entity.
     *
     * @return the id, or -1 if {@link #init} has not been called
     */
    public static int getQuantumInformationServiceEntityId() {
        return qis == null ? -1 : qis.getId();
    }

    /**
     * Gets the ids of all registered quantum datacenters.
     *
     * @return the list of ids
     * @throws NullPointerException if {@link #init} has not been called
     */
    public static List<Integer> getQuantumResourceList() {
        if (qis == null) {
            throw new NullPointerException("QuantumSim.getQuantumResourceList(): "
                    + "you have not initialised the simulation with QuantumSim.init().");
        }
        return qis.getQList();
    }

    /**
     * Checks if the simulation trace was requested.
     *
     * @return the trace flag given to {@link #init}
     */
    public static boolean getTraceFlag() {
        return traceFlag;
    }
}
