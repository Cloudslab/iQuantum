/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.cloudbus.cloudsim.Cloudlet;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinExecutionScheduler;
import org.iquantum.qputwin.QPUTwinQNodeFactory;
import org.iquantum.qputwin.QPUTwinResult;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * QPUTwin hybrid example: a variational loop between a classical cloud and a QPU digital twin.
 * <p>
 * Three iterations of a toy variational algorithm: a classical cloudlet picks the next rotation angle, the
 * ansatz circuit runs on the IBM Heron twin through QPUTwin, and a classical cloudlet evaluates the measured
 * energy before the next iteration. The cloud's VM time and the twin's hardware time advance one shared clock.
 */
public class QPUTwinHybridExample {

    private static final int ITERATIONS = 3;

    public static void main(String[] args) {
        QPUTwinClient client = QPUTwinSupport.client();
        if (client == null) {
            return;
        }
        List<String> running = QPUTwinSupport.onlineTwins(client).stream()
                .map(org.iquantum.qputwin.QPUTwinDevice.Summary::id).toList();
        if (running.isEmpty()) {
            return;
        }
        // the IBM Heron twin if it runs, otherwise the first twin that does
        String twin = running.contains("ibm_heron") ? "ibm_heron" : running.get(0);
        List<String> log = new ArrayList<>();
        List<QNode> qpu = new ArrayList<>();
        HybridSimulation.builder("variational").quiet(true).minTimeBetweenEvents(1e-6)
                .classical(c -> {
                    c.addDatacenter("Cloud", 1, 4, 4000, 16_384);
                    c.addVm(4000, 1, 4096);
                    c.addCloudlet(2_000, 1);                                 // first parameter choice
                })
                .quantum(q -> {
                    qpu.add(QPUTwinQNodeFactory.create(0, client.device(twin),
                            new QPUTwinExecutionScheduler(client, twin,
                                    QPUTwinExecutionScheduler.Options.defaults().seed(3))));
                    q.addDatacenter("QPUTwin-Heron", qpu.get(0));
                })
                .onCloudletFinished((Cloudlet cl, HybridSimulation.Session s) -> {
                    int iteration = s.exchange().getOrDefault("iteration", 0);
                    if (cl.getCloudletId() % 2 == 0 && iteration < ITERATIONS) {
                        double theta = 0.4 + 0.5 * iteration;
                        log.add(String.format(Locale.ROOT, "%9.4f s  classical: iteration %d chooses theta = %.2f",
                                s.now(), iteration + 1, theta));
                        QTask t = s.quantum().addQTask(2, 3, 2000, List.of("ry", "cx", "measure"),
                                HybridSimulation.line(2), qpu.get(0));
                        t.setAttribute(QPUTwinExecutionScheduler.QASM, ansatz(theta));
                    } else if (cl.getCloudletId() % 2 == 1) {
                        log.add(String.format(Locale.ROOT, "%9.4f s  classical: energy %.4f evaluated", s.now(),
                                (double) s.exchange().getOrDefault("energy", Double.NaN)));
                        s.exchange().put("iteration", iteration + 1);
                        if (iteration + 1 < ITERATIONS) {
                            s.classical().addCloudlet(2_000, 1);
                        }
                    }
                })
                .onQTaskFinished((QTask t, HybridSimulation.Session s) -> {
                    QPUTwinResult r = t.getAttribute(QPUTwinExecutionScheduler.RESULT, QPUTwinResult.class);
                    double energy = r == null ? Double.NaN
                            : r.probability("00") + r.probability("11") - r.probability("01") - r.probability("10");
                    s.exchange().put("energy", -energy);
                    log.add(String.format(Locale.ROOT, "%9.4f s  QPU twin: ansatz ran for %.4f s of hardware time",
                            s.now(), (Double) t.getAttribute(QPUTwinExecutionScheduler.HARDWARE_SECONDS)));
                    s.classical().addCloudlet(1_000, 1);                     // evaluate the measured energy
                })
                .run();
        System.out.println("QPUTwin hybrid example: a variational loop on the cloud and the " + twin + " twin\n");
        log.forEach(System.out::println);
    }

    /** A two-qubit hardware-efficient ansatz measuring ZZ. */
    private static String ansatz(double theta) {
        return String.format(Locale.ROOT, "OPENQASM 2.0;\ninclude \"qelib1.inc\";\nqreg q[2];\ncreg c[2];\n"
                + "ry(%.6f) q[0];\nry(%.6f) q[1];\ncx q[0],q[1];\nmeasure q -> c;\n", theta, theta / 2);
    }
}
