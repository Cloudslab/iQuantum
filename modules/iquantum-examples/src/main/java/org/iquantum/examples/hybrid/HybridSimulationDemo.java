package org.iquantum.examples.hybrid;

import org.cloudbus.cloudsim.Cloudlet;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.hybrid.HybridSimulation.QuantumSide;
import org.iquantum.hybrid.HybridSimulation.Result;
import org.iquantum.tasks.QTask;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Demonstrates {@link HybridSimulation}: the same entry point for CloudSim-only, iQuantum-only and
 * hybrid simulations. Run one scenario or all of them:
 * <pre>
 * mvn exec:java -pl modules/iquantum-examples \
 *     -Dexec.mainClass=org.iquantum.examples.hybrid.HybridSimulationDemo -Dexec.args="hybrid"
 * </pre>
 * Arguments: {@code classical | quantum | hybrid | all} (default {@code all}).
 */
public class HybridSimulationDemo {

    public static void main(String[] args) {
        String which = args.length > 0 ? args[0] : "all";
        if (which.equals("classical") || which.equals("all")) {
            classicalOnly();
        }
        if (which.equals("quantum") || which.equals("all")) {
            quantumOnly();
        }
        if (which.equals("hybrid") || which.equals("all")) {
            hybridPipeline();
        }
    }

    /** CloudSim only: a small cloud with 6 cloudlets on 2 VMs. */
    static void classicalOnly() {
        Result r = HybridSimulation.builder("classical-demo").quiet(true).classical(c -> {
            c.addDatacenter("Datacenter_0", 2, 4, 1000, 8192);   // 2 hosts x 4 cores x 1000 MIPS
            c.addVms(2, 1000, 1, 1024);                          // 2 VMs, 1 core each
            c.addCloudlets(6, 40_000, 1);                        // 6 cloudlets of 40 000 MI
        }).run();
        r.print(System.out);
    }

    /** iQuantum only: two quantum nodes and three tasks (one is too big for any node). */
    static void quantumOnly() {
        Result r = HybridSimulation.builder("quantum-demo").quiet(true).quantum(q -> {
            QNode small = q.newNode(7, 128, 2600);
            QNode large = q.newNode(27, 128, 2400);
            q.addDatacenter("QDatacenter_0", small, large);
            // pinned tasks give reproducible results (unpinned tasks use a random lottery)
            q.addQTask(4, 52, 3000, QuantumSide.GATES, HybridSimulation.line(4), small);
            q.addQTask(20, 80, 2000, QuantumSide.GATES, HybridSimulation.line(20), large);
            q.addQTask(30, 10, 100, QuantumSide.GATES, HybridSimulation.line(30), large); // needs 30 > 27 qubits
        }).run();
        r.print(System.out);
    }

    /**
     * Hybrid pipeline on one clock: classical pre-processing (CloudSim) -> quantum circuit (iQuantum)
     * -> classical post-processing (CloudSim). Data moves through the shared exchange.
     */
    static void hybridPipeline() {
        AtomicReference<QNode> node = new AtomicReference<>();

        Result r = HybridSimulation.builder("hybrid-pipeline-demo").quiet(true)
                .classical(c -> {
                    c.addDatacenter("Datacenter_0", 1, 4, 1000, 8192);
                    c.addVms(1, 1000, 1, 1024);
                    c.addCloudlets(3, 20_000, 1);                              // stage 1: prepare data
                })
                .quantum(q -> {
                    node.set(q.newNode(7, 128, 2600));
                    q.addDatacenter("QDatacenter_0", node.get());
                })
                .onCloudletFinished((cloudlet, session) -> {
                    // stage 1 -> stage 2: when the last preparation job is done, start the quantum job
                    if (cloudlet.getCloudletId() >= 3) {
                        return;                                                 // post-processing job: nothing to hand over
                    }
                    session.exchange().put("prepared-" + cloudlet.getCloudletId(), cloudlet.getFinishTime());
                    boolean preparationDone = session.classical().finished().stream()
                            .filter(c -> c.getCloudletId() < 3).count() == 3;
                    if (preparationDone) {
                        int qubits = 4;                                         // derived from the classical stage
                        session.exchange().put("circuit-qubits", qubits);
                        session.quantum().addQTask(qubits, 52, 3000, QuantumSide.GATES,
                                HybridSimulation.line(qubits), node.get());
                    }
                })
                .onQTaskFinished((qtask, session) -> {
                    // stage 2 -> stage 3: the quantum result starts the classical post-processing
                    session.exchange().put("quantum-time", qtask.getActualQPUTime());
                    double postWork = qtask.getQTaskStatus() == QTask.SUCCESS ? 10_000 : 1_000;
                    session.classical().addCloudlet((long) postWork, 1);
                })
                .run();

        r.print(System.out);
        Cloudlet post = r.cloudlets().get(r.cloudlets().size() - 1);
        System.out.printf("%nPost-processing finished at t=%.2f s, after the quantum task (t=%.2f s).%n",
                post.getFinishTime(), r.qtasks().get(0).getFinishTime());
    }
}
