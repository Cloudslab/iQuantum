/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.benchmarks;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.qnet.QuantumNetwork;
import org.iquantum.qnet.QuantumNetworkEntity;

import java.util.Calendar;
import java.util.Locale;

/**
 * Benchmark harness for the quantum-network comparison (iQuantum2 against SeQUeNCe and NetSquid).
 *
 * <pre>
 *   chain &lt;nodes,..&gt; &lt;hopKm&gt; &lt;pairs&gt; &lt;sourceFidelity&gt; &lt;coherenceS&gt; &lt;seed&gt; &lt;repeats&gt;
 * </pre>
 * Each line of output is one run on a linear chain of equally spaced nodes ({@code nodes - 2} repeaters):
 * {@code nodes,hop_km,pairs,delivered,sim_s,rate,mean_fidelity,link_attempts,swaps,wall_s}.
 */
public final class NetBench {

    private NetBench() {
    }

    public static void main(String[] args) {
        if (args.length < 8 || !args[0].equals("chain")) {
            System.err.println("usage: chain <nodes,..> <hopKm> <pairs> <sourceFidelity> <coherenceS> <seed> <repeats>");
            System.exit(2);
        }
        double hop = Double.parseDouble(args[2]);
        int pairs = Integer.parseInt(args[3]);
        double fidelity = Double.parseDouble(args[4]);
        double coherence = Double.parseDouble(args[5]);
        long seed = Long.parseLong(args[6]);
        int repeats = Integer.parseInt(args[7]);
        Log.setDisabled(true);
        run(chain(5, hop, fidelity, coherence), 5, seed);            // warm-up
        System.out.println("nodes,hop_km,pairs,delivered,sim_s,rate,mean_fidelity,link_attempts,swaps,wall_s");
        for (String ns : args[1].split(",")) {
            int nodes = Integer.parseInt(ns);
            for (int r = 0; r < repeats; r++) {
                QuantumNetwork net = chain(nodes, hop, fidelity, coherence);
                long t0 = System.nanoTime();
                EntanglementRequest req = run(net, pairs, seed + r);
                double wall = (System.nanoTime() - t0) / 1e9;
                System.out.printf(Locale.ROOT, "%d,%s,%d,%d,%.9g,%.9g,%.9g,%d,%d,%.6f%n", nodes, args[2], pairs,
                        req.getDelivered().size(), req.getDuration(), req.getRate(), req.getMeanFidelity(),
                        req.getLinkAttempts(), req.getSwaps(), wall);
            }
        }
    }

    /** A chain {@code N0 - N1 - ... - N(k-1)} of fibre links with the given source fidelity. */
    static QuantumNetwork chain(int nodes, double hopKm, double sourceFidelity, double coherence) {
        QuantumNetwork net = new QuantumNetwork();
        for (int i = 0; i < nodes; i++) {
            net.addNode(QuantumNetwork.Node.of("N" + i, coherence));
        }
        for (int i = 0; i + 1 < nodes; i++) {
            net.addChannel(new QuantumNetwork.Channel("N" + i, "N" + (i + 1), hopKm, 0.2, 1e6, sourceFidelity, 0.9));
        }
        return net;
    }

    static EntanglementRequest run(QuantumNetwork net, int pairs, long seed) {
        CloudSim.init(1, Calendar.getInstance(), false);
        QuantumNetworkEntity entity = new QuantumNetworkEntity("QNet", net, seed);
        int last = net.nodes().size() - 1;
        EntanglementRequest req = entity.submit(EntanglementRequest.between("N0", "N" + last).pairs(pairs).build());
        CloudSim.startSimulation();
        CloudSim.stopSimulation();
        return req;
    }
}
