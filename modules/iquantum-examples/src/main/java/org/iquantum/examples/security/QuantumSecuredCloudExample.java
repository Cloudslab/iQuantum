/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.security;

import org.cloudbus.cloudsim.Cloudlet;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.Eavesdropper;
import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qcomm.QkdLinkEntity;
import org.iquantum.qcomm.WegmanCarterMac;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A quantum-secured hybrid cloud: a classical datacenter prepares data for a quantum datacenter 25 km away, and
 * every transfer is one-time-pad encrypted and Wegman–Carter authenticated with key from a QKD link between the
 * sites. The QKD link runs the BB84 emulation block after block on the same clock as the cloud and the QPU, so the
 * key rate limits the secure workload.
 * <p>
 * Between 3 s and 6 s an eavesdropper intercepts every photon: the blocks abort, the key pool stops growing, and
 * the transfers wait. The data is never sent unprotected, and the pipeline resumes when the attack ends.
 */
public class QuantumSecuredCloudExample {

    private static final int JOBS = 12;
    private static final int PAYLOAD_BITS = 16_384;                 // 2 KiB of preprocessed data per job

    public static void main(String[] args) {
        Map<Integer, double[]> times = new TreeMap<>();           // job -> {data ready, key granted, QPU done}
        List<QkdLinkEntity> link = new ArrayList<>();
        List<QNode> qpu = new ArrayList<>();
        long keyPerTransfer = PAYLOAD_BITS + WegmanCarterMac.PAD_BITS;

        HybridSimulation.Result result = HybridSimulation.builder("qkd-secured-cloud").quiet(true)
                .minTimeBetweenEvents(1e-4)
                .classical(c -> {
                    c.addDatacenter("SiteA-Cloud", 2, 4, 1000, 16_384);
                    c.addVms(3, 1000, 1, 2048);
                    c.addCloudlets(JOBS, 2000, 1);                 // 2 s of preprocessing each
                })
                .quantum(q -> {
                    qpu.add(q.newNode(27, 64, 40_000));
                    q.addDatacenter("SiteB-QPU", qpu.get(0));
                    BB84.Config block = BB84.Config.weakCoherent(200_000, 0.5, true, OpticalChannel.fibre(25), 99);
                    QkdLinkEntity l = new QkdLinkEntity("QKD-SiteA-SiteB", block, 0.2, 4 * WegmanCarterMac.PAD_BITS, 60);
                    l.setEavesdropperAt(3.0, Eavesdropper.interceptResend(1.0));
                    l.setEavesdropperAt(6.0, Eavesdropper.none());
                    link.add(l);
                })
                .onCloudletFinished((Cloudlet cl, HybridSimulation.Session s) -> {
                    int job = cl.getCloudletId();
                    times.put(job, new double[]{s.now(), Double.NaN, Double.NaN});
                    link.get(0).request(keyPerTransfer, () -> {
                        times.get(job)[1] = s.now();               // key granted: send encrypted, run on the QPU
                        QTask t = s.quantum().addQTask(5, 40, 1000, HybridSimulation.QuantumSide.GATES,
                                HybridSimulation.line(5), qpu.get(0));
                        t.setAttribute("job", job);
                    });
                })
                .onQTaskFinished((QTask t, HybridSimulation.Session s) -> {
                    times.get((Integer) t.getAttribute("job"))[2] = s.now();
                    if (s.quantum().finished().size() == JOBS) {
                        link.get(0).stop();
                    }
                })
                .run();

        QkdLinkEntity l = link.get(0);
        System.out.println("Quantum-secured hybrid cloud: OTP + Wegman-Carter over a 25 km decoy-state BB84 link\n");
        System.out.printf("%5s %14s %14s %12s %14s%n", "job", "data ready (s)", "key granted", "waited (s)", "QPU done (s)");
        times.forEach((job, t) -> System.out.printf("%5d %14.3f %14.3f %12.3f %14.3f%n", job, t[0], t[1], t[1] - t[0], t[2]));
        long aborted = l.getBlocks().stream().filter(QkdLinkEntity.Block::aborted).count();
        System.out.printf("%nQKD blocks: %d (%d aborted while Eve was on the line)%n", l.getBlocks().size(), aborted);
        System.out.printf("Key produced %d bits, consumed %d bits (%d per transfer incl. MAC pad), left %d bits%n",
                l.getProducedBits(), l.getConsumedBits(), keyPerTransfer, l.getPoolBits());
        System.out.printf("All jobs done securely: %b, simulated %.3f s%n", result.allSucceeded()
                && times.values().stream().allMatch(t -> !Double.isNaN(t[2])), result.simulatedTime());
    }
}
