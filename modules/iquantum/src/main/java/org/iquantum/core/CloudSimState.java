/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.core;

import org.cloudbus.cloudsim.NetworkTopology;

/**
 * Clears CloudSim's global state that {@code CloudSim.init} leaves behind, so that simulations run one after
 * another in the same JVM do not influence each other.
 * <p>
 * CloudSim's {@link NetworkTopology} is static and is not reset by {@code CloudSim.init}. Entity ids restart at
 * every initialisation, so links that one simulation declared (for example CloudSim's {@code NetworkExample4})
 * would add latency between unrelated entities of the next simulation that happen to get the same ids. Clearing
 * the topology makes CloudSim fall back to zero network delay until the new simulation declares its own links.
 */
public final class CloudSimState extends NetworkTopology {

    /** CloudSim's default minimal time between events. */
    public static final double DEFAULT_MIN_TIME_BETWEEN_EVENTS = 0.01;

    private CloudSimState() {
    }

    /** Forgets every link and node of CloudSim's static network topology. */
    public static void resetNetworkTopology() {
        graph = null;
        map = null;
        delayMatrix = null;
        bwMatrix = null;
        nextIdx = 0;
    }
}
