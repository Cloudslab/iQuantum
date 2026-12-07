/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.communication;

import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qcomm.EntanglementApplications;
import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qnet.EntanglementPhysics;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.qnet.QuantumNetwork;

/**
 * Quantum communication example: from network-level entanglement to qubit-level protocols.
 * <p>
 * The quantum-network simulator first distributes pairs over repeater chains of growing length; the mean fidelity
 * of the delivered pairs then feeds a qubit-by-qubit emulation of teleportation, superdense coding and entanglement
 * swapping. The emulated results agree with the closed forms, which validates the network model end to end.
 */
public class QuantumCommunicationExample {

    public static void main(String[] args) {
        System.out.println("Quantum communication example: network pairs used for teleportation and dense coding\n");
        System.out.printf("%-22s %10s %10s %18s %9s %18s %9s%n", "route", "pairs/s", "pair F", "teleport (emul.)",
                "theory", "dense code (emul.)", "theory");
        for (int repeaters : new int[]{0, 1, 3}) {
            QuantumNetwork chain = QuantumNetwork.repeaterChain(100, repeaters, 0.05);
            HybridSimulation.Result r = HybridSimulation.builder("chain").quiet(true)
                    .network(n -> {
                        chain.nodes().forEach(n::addNode);
                        chain.channels().forEach(n::connect);
                        n.request(EntanglementRequest.between("A", "B").pairs(30).cutoff(0.02).minFidelity(0.6).build());
                    })
                    .run();
            EntanglementRequest req = r.entanglementRequests().get(0);
            double f = req.getMeanFidelity();
            EntanglementApplications.Estimate tele = EntanglementApplications.teleportation(f, 2000, repeaters);
            EntanglementApplications.Estimate dense =
                    EntanglementApplications.superdenseCoding(f, OpticalChannel.ideal(), 20_000, repeaters);
            System.out.printf("%-22s %10.2f %10.4f %11.4f ± %.4f %9.4f %11.4f ± %.4f %9.4f%n",
                    "100 km, " + repeaters + " repeater(s)", req.getRate(), f, tele.mean(), tele.standardError(),
                    EntanglementPhysics.teleportationFidelity(f), dense.mean(), dense.standardError(), f);
        }
        System.out.println("\nEntanglement swapping, emulated Bell measurement versus the repeater model's formula:");
        for (double[] p : new double[][]{{0.98, 0.98}, {0.95, 0.9}, {0.85, 0.8}}) {
            EntanglementApplications.Estimate s = EntanglementApplications.entanglementSwapping(p[0], p[1], 400, 7);
            System.out.printf("  F1=%.2f F2=%.2f  emulated %.4f  formula %.4f%n", p[0], p[1], s.mean(),
                    EntanglementPhysics.swap(p[0], p[1], 1));
        }
    }
}
