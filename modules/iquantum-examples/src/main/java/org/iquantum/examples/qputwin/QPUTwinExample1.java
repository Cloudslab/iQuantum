/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qputwin.CircuitSynthesizer;
import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinDevice;
import org.iquantum.qputwin.QPUTwinExecutionScheduler;
import org.iquantum.qputwin.QPUTwinQNodeFactory;
import org.iquantum.qputwin.QPUTwinResult;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.List;

/**
 * QPUTwin example 1: a quantum cloud made of digital twins.
 * <p>
 * The example asks a running QPUTwin service which twins it serves, turns each into an iQuantum QNode with the
 * twin's coupling map and calibration, and runs a 5-qubit GHZ circuit on every twin inside one iQuantum
 * simulation. Each QTask is executed by the twin through the QPUTwin API; the simulation uses the twin's
 * hardware-time estimate as the QTask's run time and records the counts and the Hellinger fidelity against the
 * ideal emulator.
 * <p>
 * Uses the QPUTwin that comes with iQuantum2, started automatically (or the one at {@code QPUTWIN_URL}).
 */
public class QPUTwinExample1 {

    public static void main(String[] args) {
        QPUTwinClient client = QPUTwinSupport.client();
        if (client == null) {
            return;
        }
        System.out.println("QPUTwin example 1: GHZ-5 on every running digital twin at " + client.baseUrl() + "\n");
        List<QPUTwinDevice.Summary> backends = QPUTwinSupport.onlineTwins(client);
        if (backends.isEmpty()) {
            return;
        }
        System.out.printf("%-18s %-12s %-16s %6s %10s %8s%n", "twin", "vendor", "technology", "qubits", "2Q error",
                "QV est.");

        List<QTask> tasks = new ArrayList<>();
        List<String> twinOf = new ArrayList<>();
        HybridSimulation.Result result = HybridSimulation.builder("qputwin-cloud").quiet(true)
                .minTimeBetweenEvents(1e-6)
                .quantum(q -> {
                    List<QNode> nodes = new ArrayList<>();
                    int id = 0;
                    for (QPUTwinDevice.Summary b : backends) {
                        QPUTwinDevice d = client.device(b.id());
                        QNode node = QPUTwinQNodeFactory.create(id++, d, new QPUTwinExecutionScheduler(client, b.id(),
                                QPUTwinExecutionScheduler.Options.defaults().compareWithIdeal(true).seed(5)));
                        nodes.add(node);
                        System.out.printf("%-18s %-12s %-16s %6d %10.2e %8d%n", d.id(), d.vendor(), d.technology(),
                                d.numQubits(), d.twoQubitError(), node.getQuantumVolume());
                    }
                    q.addDatacenter("QPUTwinCloud", nodes);
                    for (QNode node : nodes) {
                        QTask t = q.addQTask(5, 5, 2000, List.of("h", "cx", "measure"), HybridSimulation.line(5), node);
                        t.setAttribute(QPUTwinExecutionScheduler.QASM, CircuitSynthesizer.ghz(5));
                        tasks.add(t);
                        twinOf.add(backends.get(node.getId()).id());
                    }
                })
                .run();

        System.out.printf("%n%-18s %8s %8s %14s %12s %10s  %s%n", "twin", "depth", "2Q gates", "hardware (s)",
                "finished (s)", "fidelity", "top outcomes");
        for (int i = 0; i < tasks.size(); i++) {
            QTask t = tasks.get(i);
            QPUTwinResult r = t.getAttribute(QPUTwinExecutionScheduler.RESULT, QPUTwinResult.class);
            if (r == null) {
                System.out.printf("%-18s not run: %s%n", twinOf.get(i), t.getAttribute(QPUTwinExecutionScheduler.ERROR));
                continue;
            }
            System.out.printf("%-18s %8d %8d %14.4f %12.4f %10.4f  00000:%d 11111:%d%n", twinOf.get(i),
                    r.nativeDepth(), r.nativeTwoQubitGates(), r.estimatedJobSeconds(), t.getFinishTime(),
                    (Double) t.getAttribute(QPUTwinExecutionScheduler.FIDELITY),
                    r.counts().getOrDefault("00000", 0L), r.counts().getOrDefault("11111", 0L));
        }
        System.out.printf("%nAll QTasks succeeded: %b; simulated time %.4f s%n", result.allSucceeded(),
                result.simulatedTime());
    }
}
