/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import java.util.List;
import java.util.Map;

/**
 * An environment described in a scenario file (YAML or JSON): any combination of a classical cloud, a quantum cloud
 * (calibrated devices, generic QPUs and QPUTwin digital twins, with failures and error-corrected workloads), a
 * quantum network, QKD links and stand-alone experiments, run by {@link ScenarioRunner} on one simulation clock.
 *
 * @param name        a short name
 * @param description what the scenario studies
 * @param seed        seed of every random choice (network, QKD, QNode placement, failures, experiments)
 * @param workflow    {@code independent}: every job starts at time 0; {@code pipeline}: the cloudlets run first, then
 *                    the entanglement requests, then the QTasks
 * @param classical   the classical cloud, or null
 * @param quantum     the quantum cloud, or null
 * @param network     the quantum network, or null
 * @param qkd         QKD links (possibly empty)
 * @param experiments stand-alone protocol, security and error-correction experiments (possibly empty)
 */
public record Scenario(String name, String description, long seed, Workflow workflow, Classical classical,
                       Quantum quantum, Network network, List<QkdLink> qkd, List<Experiment> experiments) {

    /** A scenario without experiments. */
    public Scenario(String name, String description, long seed, Workflow workflow, Classical classical,
                    Quantum quantum, Network network, List<QkdLink> qkd) {
        this(name, description, seed, workflow, classical, quantum, network, qkd, List.of());
    }

    /** How jobs of the different sides depend on each other. */
    public enum Workflow { INDEPENDENT, PIPELINE }

    /** The classical cloud. */
    public record Classical(List<Datacenter> datacenters, List<VmGroup> vms, List<CloudletGroup> cloudlets) { }

    /** A classical datacenter of identical hosts. */
    public record Datacenter(String name, int hosts, int pesPerHost, int mipsPerPe, int ramMb) { }

    /** {@code count} identical VMs. */
    public record VmGroup(int count, int mips, int pes, int ramMb) { }

    /** {@code count} identical cloudlets. */
    public record CloudletGroup(int count, long lengthMi, int pes) { }

    /**
     * The quantum cloud.
     *
     * @param datacenters quantum datacenters
     * @param qtasks      QTask groups
     * @param placement   how QTasks are placed (without fault tolerance)
     * @param faults      QNode failures and recovery, or null
     */
    public record Quantum(List<QDatacenter> datacenters, List<QTaskGroup> qtasks, Placement placement, Faults faults) {

        /** A quantum cloud without failures. */
        public Quantum(List<QDatacenter> datacenters, List<QTaskGroup> qtasks, Placement placement) {
            this(datacenters, qtasks, placement, null);
        }

        /** @return whether QTasks go through the fault-tolerant broker (failures or logical QTasks) */
        public boolean faultTolerant() {
            return faults != null || qtasks.stream().anyMatch(QTaskGroup::isLogical);
        }

        /** @return whether any QNode is a QPUTwin twin */
        public boolean usesTwins() {
            return datacenters.stream().flatMap(d -> d.nodes().stream()).anyMatch(QNodeSpec::isTwin);
        }
    }

    /** Where QTasks go without fault tolerance. */
    public enum Placement { ALL_DATACENTERS, FIRST_DATACENTER }

    /** A quantum datacenter. */
    public record QDatacenter(String name, List<QNodeSpec> nodes) { }

    /**
     * A QNode: a calibrated device from iQuantum's dataset ({@code ibm}, e.g. {@code ibm_oslo}), a QPUTwin digital
     * twin ({@code twin}, e.g. {@code ionq_forte}: QTasks really run on the twin), or a generic device.
     */
    public record QNodeSpec(String name, String ibm, String twin, int qubits, int quantumVolume, double clops) {

        /** A calibrated or generic QNode. */
        public QNodeSpec(String name, String ibm, int qubits, int quantumVolume, double clops) {
            this(name, ibm, null, qubits, quantumVolume, clops);
        }

        /** @return whether this is a calibrated IBM device */
        public boolean isIbm() {
            return ibm != null && !ibm.isBlank();
        }

        /** @return whether this is a QPUTwin twin */
        public boolean isTwin() {
            return twin != null && !twin.isBlank();
        }

        /** @return "ibm", "twin" or "generic" */
        public String kind() {
            return isTwin() ? "twin" : isIbm() ? "ibm" : "generic";
        }
    }

    /**
     * {@code count} identical QTasks.
     *
     * @param qasm    an OpenQASM circuit, run as it is on QPUTwin twins (other QNodes time it by its size), or null
     * @param logical an error-corrected workload planned with the surface code, or null
     */
    public record QTaskGroup(int count, int qubits, int layers, int shots, String qasm, Logical logical) {

        /** A plain QTask group. */
        public QTaskGroup(int count, int qubits, int layers, int shots) {
            this(count, qubits, layers, shots, null, null);
        }

        /** @return whether these are logical (error-corrected) QTasks */
        public boolean isLogical() {
            return logical != null;
        }
    }

    /** A logical workload: qubits, depth and T gates at the logical level, with a target failure probability. */
    public record Logical(int qubits, int depth, long tGates, double targetError) { }

    /**
     * QNode failures and how QTasks recover.
     *
     * @param model          {@code exponential}, {@code weibull} or {@code none} (only scheduled outages)
     * @param mtbfSeconds    mean time between failures (Weibull: its scale)
     * @param mttrSeconds    mean time to repair
     * @param weibullShape   Weibull shape
     * @param horizonSeconds no random failure after this time
     * @param outages        scheduled outages
     * @param recovery       {@code none}, {@code retry} or {@code checkpoint}
     * @param retries        resubmissions allowed
     * @param selection      {@code first_fit}, {@code least_loaded}, {@code lowest_error} or {@code fastest}
     */
    public record Faults(String model, double mtbfSeconds, double mttrSeconds, double weibullShape,
                         double horizonSeconds, List<Outage> outages, String recovery, int retries, String selection) { }

    /** A scheduled outage of a QNode. */
    public record Outage(String node, double at, double duration) { }

    /** The quantum network. */
    public record Network(List<NetNode> nodes, List<Link> links, List<Request> requests) { }

    /** A network node with a quantum memory. */
    public record NetNode(String name, double coherenceSeconds) { }

    /** A fibre link. */
    public record Link(String a, String b, double km) { }

    /** An entanglement request. */
    public record Request(String from, String to, int pairs, double minFidelity, double cutoffSeconds,
                          int purification) { }

    /** A QKD link that produces key on the clock. */
    public record QkdLink(String name, double km, long pulses, double blockSeconds, double horizonSeconds,
                          Attack attack) { }

    /** An eavesdropper on a QKD link, active from {@code from} to {@code until}. */
    public record Attack(String strategy, double fraction, double from, double until) { }

    /**
     * A stand-alone experiment ({@code bb84}, {@code e91}, {@code teleportation}, {@code superdense},
     * {@code swapping}, {@code authentication}, {@code puf}, {@code money}, {@code qec}, {@code plan} or
     * {@code twin_chsh}). Its parameters are validated and completed with defaults by the loader.
     *
     * @param type   the experiment
     * @param name   a label
     * @param params parameters (numbers, strings, booleans or lists of numbers)
     */
    public record Experiment(String type, String name, Map<String, Object> params) {

        /** @return a number parameter */
        public double num(String key) {
            return ((Number) params.get(key)).doubleValue();
        }

        /** @return an integer parameter */
        public long integer(String key) {
            return ((Number) params.get(key)).longValue();
        }

        /** @return a text parameter */
        public String str(String key) {
            Object v = params.get(key);
            return v == null ? null : String.valueOf(v);
        }

        /** @return a boolean parameter */
        public boolean flag(String key) {
            return Boolean.TRUE.equals(params.get(key));
        }

        /** @return a list-of-numbers parameter */
        @SuppressWarnings("unchecked")
        public List<Double> list(String key) {
            return (List<Double>) params.get(key);
        }
    }

    /** @return the twins this scenario needs (QNodes and experiments) */
    public List<String> twins() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (quantum != null) {
            quantum.datacenters().stream().flatMap(d -> d.nodes().stream()).filter(QNodeSpec::isTwin)
                    .forEach(n -> out.add(n.twin()));
        }
        for (Experiment e : experiments) {
            if (e.type().equals("twin_chsh")) {
                out.add(e.str("twin"));
            }
        }
        return List.copyOf(out);
    }

    /** @return whether the scenario describes nothing to simulate */
    public boolean isEmpty() {
        return classical == null && quantum == null && network == null && (qkd == null || qkd.isEmpty())
                && experiments.isEmpty();
    }
}
