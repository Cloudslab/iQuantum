/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.network;

import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.qnet.QuantumNetwork;

import java.util.List;

/**
 * Quantum network example 2: a metropolitan quantum network shared by several users.
 * <p>
 * Four end users are joined through two repeaters; one long direct fibre also links Alice and Dave. Three
 * requests run at the same time and compete for the shared channels: Alice-Bob distil a QKD key, Carol-Dave
 * purify their pairs, and Alice-Dave need pairs before a deadline. Routing by generation time sends Alice-Dave
 * over the repeaters, routing by hops over the slow direct fibre.
 */
public class QuantumNetworkExample2 {

    public static void main(String[] args) {
        System.out.println("Quantum network example 2: a shared metropolitan quantum network");
        for (QuantumNetwork.Metric metric : List.of(QuantumNetwork.Metric.GENERATION_TIME, QuantumNetwork.Metric.HOPS)) {
            HybridSimulation.Result r = HybridSimulation.builder("metro").quiet(true)
                    .network(n -> {
                        for (String user : List.of("Alice", "Bob", "Carol", "Dave")) {
                            n.addNode(user, 0.5);
                        }
                        n.addNode(new QuantumNetwork.Node("R1", 0.1, 0.9, 0.99));   // imperfect repeaters
                        n.addNode(new QuantumNetwork.Node("R2", 0.1, 0.9, 0.99));
                        n.connect("Alice", "R1", 25).connect("Bob", "R1", 20).connect("R1", "R2", 30)
                                .connect("Carol", "R2", 15).connect("Dave", "R2", 25)
                                .connect("Alice", "Dave", 110);
                        n.request(EntanglementRequest.between("Alice", "Bob").pairs(300).minFidelity(0.9)
                                .cutoff(0.01).build());
                        n.request(EntanglementRequest.between("Carol", "Dave").pairs(50).purification(1)
                                .cutoff(0.01).build());
                        n.request(EntanglementRequest.between("Alice", "Dave").pairs(20).metric(metric)
                                .cutoff(0.01).deadline(30).build());
                    })
                    .run();
            System.out.printf("%nRouting Alice-Dave by %s%n", metric);
            System.out.printf("%-13s %-26s %-10s %9s %10s %9s %12s%n", "request", "route", "status", "pairs",
                    "pairs/s", "fidelity", "key bit/s");
            for (EntanglementRequest q : r.entanglementRequests()) {
                System.out.printf("%-13s %-26s %-10s %9d %10.3g %9.4f %12.3g%n",
                        q.getSource() + "-" + q.getDestination(), String.join("-", q.getRoute()), q.getStatus(),
                        q.getDelivered().size(), q.getRate(), q.getMeanFidelity(), q.getSecretKeyRate());
            }
        }
    }
}
