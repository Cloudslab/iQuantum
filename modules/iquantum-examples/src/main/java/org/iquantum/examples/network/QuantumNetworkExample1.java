/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.network;

import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.qnet.QuantumNetwork;

/**
 * Quantum network example 1: why repeaters. Entangled pairs are distributed between two end nodes over 100, 200
 * and 400 km of fibre, directly and through 1, 3 and 7 repeaters with one-second memories. Direct transmission
 * loses photons exponentially with distance; repeaters split the distance and swap entanglement, trading a
 * little fidelity for orders of magnitude in rate.
 * <p>
 * Argument: the number of pairs per configuration (default 20).
 */
public class QuantumNetworkExample1 {

    public static void main(String[] args) {
        int pairs = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        System.out.println("Quantum network example 1: entanglement distribution with and without repeaters");
        System.out.printf("%n%8s %10s %14s %10s %8s %12s%n", "km", "repeaters", "pairs/s", "fidelity", "swaps",
                "sim time (s)");
        for (double km : new double[]{100, 200, 400}) {
            for (int repeaters : new int[]{0, 1, 3, 7}) {
                QuantumNetwork chain = QuantumNetwork.repeaterChain(km, repeaters, 1.0);
                HybridSimulation.Result r = HybridSimulation.builder("chain").quiet(true)
                        .network(n -> {
                            chain.nodes().forEach(n::addNode);
                            chain.channels().forEach(n::connect);
                            n.request(EntanglementRequest.between("A", "B").pairs(pairs).cutoff(0.05).build());
                        })
                        .run();
                EntanglementRequest req = r.entanglementRequests().get(0);
                System.out.printf("%8.0f %10d %14.4g %10.4f %8d %12.4g%n", km, repeaters, req.getRate(),
                        req.getMeanFidelity(), req.getSwaps(), req.getDuration());
            }
        }
        System.out.println("\nFibre: 0.2 dB/km, 1 MHz sources, 90% detectors, source fidelity 0.98, 50 ms cutoff.");
    }
}
