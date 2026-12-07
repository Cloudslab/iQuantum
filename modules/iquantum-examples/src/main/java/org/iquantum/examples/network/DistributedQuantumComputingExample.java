/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.network;

import org.cloudbus.cloudsim.Cloudlet;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qnet.EntanglementPhysics;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.List;

/**
 * Distributed quantum computing across two quantum datacenters: classical cloud, two QPUs and the quantum network
 * between them, on one clock.
 * <p>
 * A classical cloudlet partitions a 40-qubit circuit into two 20-qubit halves that need 12 non-local CNOTs. Each
 * non-local CNOT consumes one Bell pair between the two sites, distributed over a 90 km link with one repeater.
 * When the pairs have arrived, the two halves run on the two QPUs; when both are done, a classical cloudlet
 * merges the results. The pair fidelities give an estimate of how much the network costs the circuit.
 */
public class DistributedQuantumComputingExample {

    private static final int REMOTE_GATES = 12;

    public static void main(String[] args) {
        List<String> timeline = new ArrayList<>();
        List<QNode> sites = new ArrayList<>();
        HybridSimulation.Result result = HybridSimulation.builder("distributed-qc").quiet(true)
                .classical(c -> {
                    c.addDatacenter("ClassicalCloud", 1, 4, 2000, 16_384);
                    c.addVm(2000, 1, 4096);
                    c.addCloudlet(20_000, 1);                     // partitioning: 10 s at 2000 MIPS
                })
                .quantum(q -> {
                    sites.add(q.newNode(27, 64, 2_000));
                    sites.add(q.newNode(27, 64, 2_000));
                    q.addDatacenter("QDC-LabA", sites.get(0));
                    q.addDatacenter("QDC-LabB", sites.get(1));
                })
                .network(n -> n.addNode("LabA", 1.0).addNode("Repeater", 1.0).addNode("LabB", 1.0)
                        .connect("LabA", "Repeater", 45).connect("Repeater", "LabB", 45))
                .onCloudletFinished((Cloudlet cl, HybridSimulation.Session s) -> {
                    if (cl.getCloudletId() == 0) {
                        timeline.add(String.format("%8.3f s  circuit partitioned, requesting %d Bell pairs",
                                s.now(), REMOTE_GATES));
                        s.network().request(EntanglementRequest.between("LabA", "LabB").pairs(REMOTE_GATES)
                                .minFidelity(0.9).cutoff(0.02).startAt(s.now()).build());
                    } else {
                        timeline.add(String.format("%8.3f s  results merged", s.now()));
                    }
                })
                .onEntanglementFinished((req, s) -> {
                    timeline.add(String.format("%8.3f s  %d pairs delivered (mean fidelity %.4f), running both halves",
                            s.now(), req.getDelivered().size(), req.getMeanFidelity()));
                    double teleport = 1;
                    for (EntanglementRequest.DeliveredPair p : req.getDelivered()) {
                        teleport *= p.fidelity();
                    }
                    s.exchange().put("network.fidelity", teleport);
                    for (QNode site : sites) {
                        s.quantum().addQTask(20, 200, 4000, HybridSimulation.QuantumSide.GATES,
                                HybridSimulation.line(20), site);
                    }
                })
                .onQTaskFinished((QTask t, HybridSimulation.Session s) -> {
                    timeline.add(String.format("%8.3f s  half on QNode #%d done", s.now(), t.getQNodeId()));
                    if (s.quantum().finished().size() == 2) {
                        s.classical().addCloudlet(10_000, 1);     // merge: 5 s
                    }
                })
                .run();

        System.out.println("Distributed quantum computing over a quantum network\n");
        timeline.forEach(System.out::println);
        double f = result.exchange().getOrDefault("network.fidelity", Double.NaN);
        System.out.printf("%nEstimated fidelity factor from the %d teleported CNOTs: %.4f%n", REMOTE_GATES, f);
        System.out.printf("Average single-qubit teleportation fidelity with these pairs: %.4f%n",
                EntanglementPhysics.teleportationFidelity(result.entanglementRequests().get(0).getMeanFidelity()));
        System.out.printf("Mode %s, everything succeeded: %b, simulated %.3f s%n", result.mode(),
                result.allSucceeded(), result.simulatedTime());
    }
}
