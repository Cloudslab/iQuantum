/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import java.util.List;

/**
 * Everything a report needs from one run: the environment as it was built and what happened in it.
 *
 * @param scenario        the scenario that was run
 * @param simulatedTime   simulated seconds until the last event
 * @param wallMillis      wall-clock milliseconds of the run
 * @param datacenters     classical datacenters
 * @param vms             VMs, with the host they ran on
 * @param cloudlets       finished cloudlets
 * @param qdatacenters    quantum datacenters
 * @param qnodes          QNodes
 * @param qtasks          finished QTasks
 * @param requests        entanglement requests
 * @param qkd             QKD links and their blocks
 * @param outages         QNode outages (failure to repair)
 * @param experiments     results of the stand-alone experiments
 */
public record RunRecord(Scenario scenario, double simulatedTime, long wallMillis, List<Dc> datacenters, List<VmRun> vms,
                        List<Job> cloudlets, List<QDc> qdatacenters, List<QNodeRun> qnodes, List<Job> qtasks,
                        List<RequestRun> requests, List<QkdRun> qkd, List<Outage> outages,
                        List<ExperimentResult> experiments) {

    /** A run without failures or experiments. */
    public RunRecord(Scenario scenario, double simulatedTime, long wallMillis, List<Dc> datacenters, List<VmRun> vms,
                     List<Job> cloudlets, List<QDc> qdatacenters, List<QNodeRun> qnodes, List<Job> qtasks,
                     List<RequestRun> requests, List<QkdRun> qkd) {
        this(scenario, simulatedTime, wallMillis, datacenters, vms, cloudlets, qdatacenters, qnodes, qtasks, requests,
                qkd, List.of(), List.of());
    }

    /** A classical datacenter. */
    public record Dc(int id, String name, int hosts, int pesPerHost, int mipsPerPe) { }

    /** A VM and the host (index within its datacenter) it was placed on, or -1 if it never ran a cloudlet. */
    public record VmRun(int id, int mips, int pes, int datacenterId, int host) { }

    /** A quantum datacenter. */
    public record QDc(int id, String name) { }

    /**
     * A QNode.
     *
     * @param kind    {@code ibm} (calibrated device), {@code twin} (QPUTwin digital twin) or {@code generic}
     * @param backend the IBM device or twin id, or null
     */
    public record QNodeRun(int id, String name, int datacenterId, int qubits, int quantumVolume, double clops,
                           boolean calibrated, List<int[]> couplings, String kind, String backend) {

        /** A calibrated or generic QNode. */
        public QNodeRun(int id, String name, int datacenterId, int qubits, int quantumVolume, double clops,
                        boolean calibrated, List<int[]> couplings) {
            this(id, name, datacenterId, qubits, quantumVolume, clops, calibrated, couplings,
                    calibrated ? "ibm" : "generic", null);
        }

        /** @return the same QNode in another datacenter */
        public QNodeRun inDatacenter(int dc) {
            return new QNodeRun(id, name, dc, qubits, quantumVolume, clops, calibrated, couplings, kind, backend);
        }

        /** @return whether it is a QPUTwin twin */
        public boolean twin() {
            return "twin".equals(kind);
        }
    }

    /**
     * A cloudlet or QTask.
     *
     * @param id         its id
     * @param resource   the VM id (cloudlet) or QNode id (QTask)
     * @param start      execution start
     * @param finish     execution finish
     * @param size       length in MI (cloudlet) or shots (QTask)
     * @param qubits     qubits (QTask), 0 for cloudlets
     * @param success    whether it finished successfully
     * @param attempts   dispatches (fault-tolerant runs: 1 + retries), 1 otherwise
     * @param failures   QNode failures that interrupted it
     * @param wasted     seconds of work lost to failures
     * @param hardwareSeconds run time reported by a QPUTwin twin, or NaN
     * @param fidelity   Hellinger fidelity of the twin's counts to the ideal ones, or NaN
     * @param plan       surface-code plan of a logical QTask ("d=7, 20 412 qubits"), or null
     * @param note       why it failed or was not run on a twin, or null
     */
    public record Job(int id, int resource, double start, double finish, long size, int qubits, boolean success,
                      int attempts, int failures, double wasted, double hardwareSeconds, double fidelity, String plan,
                      String note) {

        /** A job without fault tolerance or twin execution. */
        public Job(int id, int resource, double start, double finish, long size, int qubits, boolean success) {
            this(id, resource, start, finish, size, qubits, success, 1, 0, 0, Double.NaN, Double.NaN, null, null);
        }

        public double duration() {
            return finish - start;
        }
    }

    /** A QNode outage, from failure to repair (repair is NaN if it never came back during the run). */
    public record Outage(int qnodeId, double from, double to) { }

    /**
     * The result of a stand-alone experiment.
     *
     * @param type    the experiment type
     * @param name    its label
     * @param metrics rows of (quantity, value, note)
     * @param series  curves to plot (may be empty)
     * @param xLabel  x axis label of the curves
     * @param yLabel  y axis label of the curves
     * @param logY    whether the y axis is logarithmic
     * @param verdict a one-line conclusion
     */
    public record ExperimentResult(String type, String name, List<String[]> metrics, List<Series> series,
                                   String xLabel, String yLabel, boolean logY, String verdict) { }

    /** A curve of an experiment. */
    public record Series(String label, double[] x, double[] y) { }

    /** An entanglement request and its delivered pairs. */
    public record RequestRun(String from, String to, int pairsRequested, List<String> route, List<Pair> delivered,
                             String status, double minFidelity) {
        public double meanFidelity() {
            return delivered.stream().mapToDouble(Pair::fidelity).average().orElse(Double.NaN);
        }
    }

    /** A delivered entangled pair. */
    public record Pair(double time, double fidelity) { }

    /** A QKD link and its blocks. */
    public record QkdRun(String name, double km, Scenario.Attack attack, List<Block> blocks, long producedBits) { }

    /** One BB84 block. */
    public record Block(double time, int keyBits, boolean aborted, double qber) { }

    /** @return when the last cloudlet, QTask, pair or key block finished */
    public double makespan() {
        double m = 0;
        for (Job j : cloudlets) {
            m = Math.max(m, j.finish());
        }
        for (Job j : qtasks) {
            m = Math.max(m, j.finish());
        }
        for (RequestRun r : requests) {
            for (Pair p : r.delivered()) {
                m = Math.max(m, p.time());
            }
        }
        for (QkdRun q : qkd) {
            for (Block b : q.blocks()) {
                m = Math.max(m, b.time());
            }
        }
        return m;
    }
}
