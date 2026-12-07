/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopologyExtended;

import java.util.Map;

/**
 * Plans the fault-tolerant execution of a logical workload with the rotated surface code: picks the code
 * distance that meets an error budget, lays out the logical patches, sizes magic-state distillation for the
 * T gates, and estimates the physical qubits and run time.
 * <p>
 * The model follows the usual lattice-surgery resource estimates: one logical time step lasts {@code d}
 * syndrome-extraction rounds; data patches use the "fast block" layout of {@code 2n + ⌈√(8n)⌉ + 1} tiles
 * (Litinski, Quantum 3, 128, 2019); one tile is a distance-{@code d} patch of {@code 2d²} physical qubits; a
 * level of 15-to-1 distillation takes 11 tiles and 5.5{@code d} rounds per magic state. Logical errors follow
 * {@link LogicalErrorModel#surfaceCodePerRound}.
 */
public final class FaultTolerantPlanner {

    /** Largest code distance the planner will consider. */
    public static final int MAX_DISTANCE = 61;

    /** Most levels of 15-to-1 distillation the planner will stack. */
    public static final int MAX_DISTILLATION_LEVELS = 3;

    /**
     * A logical (error-corrected) workload.
     *
     * @param logicalQubits      logical qubits
     * @param logicalDepth       logical time steps (layers of Clifford operations)
     * @param tCount             non-Clifford T gates (each needs one magic state)
     * @param targetLogicalError the acceptable probability that any logical error happens in one run
     */
    public record Workload(int logicalQubits, int logicalDepth, long tCount, double targetLogicalError) {
        public Workload {
            if (logicalQubits <= 0 || logicalDepth <= 0) {
                throw new IllegalArgumentException("logical qubits and depth must be positive");
            }
            if (tCount < 0) {
                throw new IllegalArgumentException("tCount must be non-negative");
            }
            if (!(targetLogicalError > 0 && targetLogicalError < 1)) {
                throw new IllegalArgumentException("targetLogicalError must be in (0, 1)");
            }
        }
    }

    /**
     * The physical device the workload runs on.
     *
     * @param physicalError   the error rate per physical operation (two-qubit gates dominate)
     * @param cycleSeconds    the duration of one syndrome-extraction round
     * @param availableQubits the physical qubits of the device
     */
    public record PhysicalProfile(double physicalError, double cycleSeconds, int availableQubits) {

        /** Physical error rate assumed when a QNode carries no calibration data. */
        public static final double DEFAULT_ERROR = 1e-3;

        /** Syndrome-round duration assumed when a QNode carries no gate timings (1 µs). */
        public static final double DEFAULT_CYCLE_SECONDS = 1e-6;

        public PhysicalProfile {
            if (!(physicalError > 0 && physicalError < 1)) {
                throw new IllegalArgumentException("physicalError must be in (0, 1)");
            }
            if (!(cycleSeconds > 0)) {
                throw new IllegalArgumentException("cycleSeconds must be positive");
            }
            if (availableQubits <= 0) {
                throw new IllegalArgumentException("availableQubits must be positive");
            }
        }

        /**
         * Derives the profile of a QNode. With calibration data ({@link QubitTopologyExtended}) the error rate
         * is the mean two-qubit gate error (broken couplers with error ≥ 0.5 are skipped) and a syndrome round
         * lasts four two-qubit gates, two single-qubit gates (35 ns each) and one readout. Without it, the
         * defaults above are used.
         *
         * @param node the QNode
         * @return its physical profile
         */
        public static PhysicalProfile of(QNode node) {
            if (node.getQubitTopology() instanceof QubitTopologyExtended ext) {
                double errSum = 0;
                double timeSum = 0;
                int edges = 0;
                for (int q = 0; q < ext.getNumQubits(); q++) {
                    Map<Integer, QubitTopologyExtended.QubitEdge> props = ext.getEdgeProperties(q);
                    if (props == null) {
                        continue;
                    }
                    for (QubitTopologyExtended.QubitEdge e : props.values()) {
                        double err = e.getCnotErrorRate();
                        if (err > 0 && err < 0.5) {
                            errSum += err;
                            timeSum += e.getGateTime();
                            edges++;
                        }
                    }
                }
                double readoutSum = 0;
                int qubits = 0;
                for (int q = 0; q < ext.getNumQubits(); q++) {
                    QubitTopologyExtended.QubitProperties p = ext.getQubitProperties(q);
                    if (p != null && p.getReadoutLengthNs() > 0) {
                        readoutSum += p.getReadoutLengthNs();
                        qubits++;
                    }
                }
                if (edges > 0) {
                    double t2qNs = timeSum / edges;
                    double readoutNs = qubits > 0 ? readoutSum / qubits : 1000;
                    double cycleNs = 4 * t2qNs + 2 * 35 + readoutNs;
                    return new PhysicalProfile(errSum / edges, cycleNs * 1e-9, node.getNumQubits());
                }
            }
            return new PhysicalProfile(DEFAULT_ERROR, DEFAULT_CYCLE_SECONDS, node.getNumQubits());
        }
    }

    /**
     * A fault-tolerant execution plan.
     *
     * @param feasible             whether the device can run it
     * @param reason               why not, or {@code "ok"}
     * @param distance             the surface-code distance
     * @param dataTiles            tiles holding and routing the logical qubits
     * @param factoryTiles         tiles of the magic-state factory
     * @param physicalQubits       total physical qubits
     * @param distillationLevels   levels of 15-to-1 distillation
     * @param logicalErrorPerRound surface-code logical error per patch and round
     * @param magicStateError      error of one distilled magic state
     * @param totalLogicalError    estimated probability of a logical error in one run
     * @param runtimeSeconds       estimated run time of one shot
     */
    public record Plan(boolean feasible, String reason, int distance, int dataTiles, int factoryTiles,
                       long physicalQubits, int distillationLevels, double logicalErrorPerRound,
                       double magicStateError, double totalLogicalError, double runtimeSeconds) {
    }

    /**
     * Plans a workload on a device.
     *
     * @param w the logical workload
     * @param d the physical device
     * @return the plan; {@link Plan#feasible()} tells whether the device can run it
     */
    public Plan plan(Workload w, PhysicalProfile d) {
        double p = d.physicalError();
        if (p >= LogicalErrorModel.SURFACE_CODE_THRESHOLD) {
            return infeasible(String.format("physical error %.2e is at or above the surface-code threshold %.0e",
                    p, LogicalErrorModel.SURFACE_CODE_THRESHOLD));
        }
        double dataBudget = w.tCount() > 0 ? w.targetLogicalError() / 2 : w.targetLogicalError();
        double magicBudget = w.targetLogicalError() / 2;

        int distance = 3;
        double perRound = LogicalErrorModel.surfaceCodePerRound(p, distance);
        while (dataError(w, distance, perRound) > dataBudget && distance < MAX_DISTANCE) {
            distance += 2;
            perRound = LogicalErrorModel.surfaceCodePerRound(p, distance);
        }
        if (dataError(w, distance, perRound) > dataBudget) {
            return infeasible("no distance up to " + MAX_DISTANCE + " meets the error budget");
        }

        int levels = 0;
        double magic = w.tCount() > 0 ? p : 0.0;      // an injected magic state is about as noisy as a gate
        while (w.tCount() * magic > magicBudget && levels < MAX_DISTILLATION_LEVELS) {
            magic = LogicalErrorModel.distill15to1(magic);
            levels++;
        }
        if (w.tCount() * magic > magicBudget) {
            return infeasible("magic states cannot be distilled below the budget in "
                    + MAX_DISTILLATION_LEVELS + " levels");
        }

        int n = w.logicalQubits();
        int dataTiles = 2 * n + (int) Math.ceil(Math.sqrt(8.0 * n)) + 1;
        int factoryTiles = levels == 0 ? 0 : 11 * (int) Math.pow(15, levels - 1);
        long physical = (long) (dataTiles + factoryTiles) * 2L * distance * distance;
        double roundsPerMagicState = levels == 0 ? 1 : 5.5 * levels;
        double steps = Math.max(w.logicalDepth(), w.tCount() * roundsPerMagicState);
        double runtime = steps * distance * d.cycleSeconds();
        double total = dataError(w, distance, perRound) + w.tCount() * magic;

        boolean fits = physical <= d.availableQubits();
        String reason = fits ? "ok" : "needs " + physical + " physical qubits, device has " + d.availableQubits();
        return new Plan(fits, reason, distance, dataTiles, factoryTiles, physical, levels, perRound, magic,
                total, runtime);
    }

    private static double dataError(Workload w, int distance, double perRound) {
        return (double) w.logicalQubits() * w.logicalDepth() * distance * perRound;
    }

    private static Plan infeasible(String reason) {
        return new Plan(false, reason, 0, 0, 0, 0, 0, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }
}
