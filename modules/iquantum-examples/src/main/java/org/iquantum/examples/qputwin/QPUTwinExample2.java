/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinDevice;
import org.iquantum.qputwin.QPUTwinExecutionScheduler;
import org.iquantum.qputwin.QPUTwinQNodeFactory;
import org.iquantum.tasks.QTask;
import org.iquantum.utils.DatasetPaths;
import org.iquantum.utils.QTaskImporter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * QPUTwin example 2: scheduling a workload across digital twins with iQuantum's broker.
 * <p>
 * Thirty abstract QTasks (2 to 10 qubits, 10 to 60 layers, 500 to 4000 shots), plus two wide circuits from
 * iQuantum's MQT dataset, are submitted to one quantum datacenter made of every QPUTwin twin. iQuantum's cloud
 * broker picks a twin for each QTask with its lottery policy; each twin runs a brickwork circuit of the QTask's
 * shape and the simulation advances by the twin's hardware-time estimate. QTasks too wide to emulate fall back to
 * iQuantum's CLOPS model. The table compares the twins' load and speed.
 */
public class QPUTwinExample2 {

    public static void main(String[] args) throws Exception {
        QPUTwinClient client = QPUTwinSupport.client();
        if (client == null) {
            return;
        }
        List<QPUTwinDevice.Summary> backends = QPUTwinSupport.onlineTwins(client);
        if (backends.isEmpty()) {
            return;
        }
        List<QTask> workload = new ArrayList<>();
        Random rng = new Random(2026);
        for (int i = 0; i < 30; i++) {
            int qubits = 2 + rng.nextInt(9);
            workload.add(new QTask(i, qubits, 10 + rng.nextInt(51), 500 + 500 * rng.nextInt(8),
                    new ArrayList<>(List.of("rz", "sx", "cx", "measure")), HybridSimulation.line(qubits)));
        }
        List<QTask> dataset = new QTaskImporter().importQTasksFromCsv(
                DatasetPaths.resolve("MQT-Set00-7-127-AllOpt-IBMMapped-Mini.csv").toString());
        for (QTask t : dataset.subList(0, 2)) {
            t.setQTaskId(100 + workload.size());
            workload.add(t);
        }

        HybridSimulation.Result result = HybridSimulation.builder("qputwin-workload").quiet(true)
                .minTimeBetweenEvents(1e-6)
                .quantum(q -> {
                    List<QNode> nodes = new ArrayList<>();
                    int id = 0;
                    for (QPUTwinDevice.Summary b : backends) {
                        nodes.add(QPUTwinQNodeFactory.create(id++, client.device(b.id()),
                                new QPUTwinExecutionScheduler(client, b.id(),
                                        QPUTwinExecutionScheduler.Options.defaults().synthesisLimits(10, 60).seed(9))));
                    }
                    q.addDatacenter("QPUTwinCloud", nodes);
                    q.submit(workload);
                })
                .run();

        Map<String, double[]> perTwin = new LinkedHashMap<>();    // {tasks, busy seconds, emulated, fallbacks}
        backends.forEach(b -> perTwin.put(b.id(), new double[4]));
        for (QTask t : result.qtasks()) {
            double[] row = perTwin.get(backends.get(t.getQNodeId()).id());
            row[0]++;
            row[1] += t.getFinishTime() - t.getExecStartTime();
            row[t.hasAttribute(QPUTwinExecutionScheduler.RESULT) ? 2 : 3]++;
        }
        System.out.println("QPUTwin example 2: " + workload.size() + " QTasks scheduled across "
                + backends.size() + " digital twins\n");
        System.out.printf("%-18s %7s %10s %10s %10s%n", "twin", "QTasks", "busy (s)", "emulated", "CLOPS");
        perTwin.forEach((twin, row) -> System.out.printf("%-18s %7.0f %10.3f %10.0f %10.0f%n", twin, row[0], row[1],
                row[2], row[3]));
        System.out.printf("%n%d of %d QTasks succeeded; workload finished at %.3f s of simulated time%n",
                result.qtasks().stream().filter(t -> t.getQTaskStatus() == QTask.SUCCESS).count(), workload.size(),
                result.simulatedTime());
        result.qtasks().stream().filter(t -> t.hasAttribute(QPUTwinExecutionScheduler.SKIPPED)).forEach(t ->
                System.out.printf("QTask #%d used CLOPS timing: %s%n", t.getQTaskId(),
                        t.getAttribute(QPUTwinExecutionScheduler.SKIPPED)));
    }
}
