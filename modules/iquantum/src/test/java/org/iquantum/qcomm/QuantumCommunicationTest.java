package org.iquantum.qcomm;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.qnet.EntanglementPhysics;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuantumCommunicationTest {

    // ------------------------------------------------------------------ qubit engine

    @Test
    void bb84StatesBehaveAsExpected() {
        Random rng = new Random(1);
        for (int bit = 0; bit < 2; bit++) {
            for (boolean x : new boolean[]{false, true}) {
                assertEquals(bit, QState.bb84(bit, x).probabilityOne(0, x ? Math.PI / 2 : 0), 1e-12);
                assertEquals(0.5, QState.bb84(bit, x).probabilityOne(0, x ? 0 : Math.PI / 2), 1e-12);
                assertEquals(bit, QState.bb84(bit, x).measureBB84(0, x, rng));
            }
        }
    }

    @Test
    void bellPairsAreCorrelatedAndWernerPairsHaveTheirFidelity() {
        Random rng = new Random(2);
        for (int i = 0; i < 200; i++) {
            QState pair = QState.bellPair();
            double theta = rng.nextDouble() * Math.PI;
            assertEquals(pair.measure(0, theta, rng), pair.measure(1, theta, rng));
        }
        for (double f : new double[]{1, 0.9, 0.6, 0.25}) {
            QState w = EntanglementApplications.wernerPair(f);
            assertEquals(f, w.bellFidelity(0, 1), 1e-12);
            assertEquals(1, w.trace(), 1e-12);
        }
        QState excited = QState.zero(1).apply(QState.Gate.X, 0).amplitudeDamp(0, 0.3);
        assertEquals(0.7, excited.probabilityOne(0, 0), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> QState.zero(2).cnot(1, 1));
        assertThrows(IllegalArgumentException.class, () -> QState.zero(7));
        assertEquals(3, QState.zero(1).tensor(QState.bellPair()).qubits());
        QState.Gate u = QState.Gate.random(rng);
        QState back = QState.zero(1).apply(u, 0).apply(u.dagger(), 0);
        assertEquals(0, back.probabilityOne(0, 0), 1e-12);
    }

    @Test
    void entanglementApplicationsMatchTheirClosedForms() {
        for (double f : new double[]{1, 0.9, 0.7}) {
            assertEquals((2 * f + 1) / 3, EntanglementApplications.teleportation(f, 300, 3).mean(), 1e-9);
            assertEquals(EntanglementPhysics.swap(f, 0.93, 1),
                    EntanglementApplications.entanglementSwapping(f, 0.93, 50, 4).mean(), 1e-9);
            EntanglementApplications.Estimate dense =
                    EntanglementApplications.superdenseCoding(f, OpticalChannel.ideal(), 20_000, 5);
            assertEquals(f, dense.mean(), 4 * dense.standardError() + 1e-3);
        }
    }

    // ------------------------------------------------------------------ classical post-processing

    @Test
    void cascadeCorrectsTheKeyAndLeaksAboutTheShannonLimit() {
        Random rng = new Random(6);
        int n = 20_000;
        for (double e : new double[]{0.01, 0.03, 0.06}) {
            BitSet alice = new BitSet(n);
            BitSet bob = new BitSet(n);
            for (int i = 0; i < n; i++) {
                boolean bit = rng.nextBoolean();
                alice.set(i, bit);
                bob.set(i, rng.nextDouble() < e != bit);
            }
            PostProcessing.Reconciliation r = PostProcessing.cascade(alice, bob, n, e, new Random(7));
            assertEquals(0, PostProcessing.mismatches(alice, r.corrected(), n), "e=" + e);
            double efficiency = r.leakedBits() / (n * PostProcessing.h(e));
            assertTrue(efficiency > 1.0 && efficiency < 1.6, "e=" + e + " efficiency " + efficiency);
        }
    }

    @Test
    void fastToeplitzHashingGivesTheSameBits() {
        Random rng = new Random(21);
        int[][] sizes = {{1, 1}, {63, 1}, {64, 64}, {65, 130}, {500, 120}, {1_000, 999}, {4_097, 2_001},
                {70_000, 35_000}, {130_001, 64}};
        for (int[] s : sizes) {
            for (double density : new double[]{0.02, 0.5}) {
                int n = s[0];
                int out = s[1];
                BitSet in = new BitSet(n + 7);
                for (int i = 0; i < n + 7; i++) {          // bits beyond n must be ignored
                    in.set(i, rng.nextDouble() < density);
                }
                BitSet t = PostProcessing.diagonals(n, out, n + out);
                assertEquals(PostProcessing.toeplitzDirect(in, n, out, t), PostProcessing.toeplitzProduct(in, n, out, t),
                        "n=" + n + " out=" + out + " density=" + density);
                assertEquals(PostProcessing.toeplitzDirect(in, n, out, t), PostProcessing.toeplitz(in, n, out, n + out));
            }
        }
    }

    @Test
    void toeplitzHashingIsLinear() {
        Random rng = new Random(8);
        BitSet a = new BitSet(500);
        BitSet b = new BitSet(500);
        for (int i = 0; i < 500; i++) {
            a.set(i, rng.nextBoolean());
            b.set(i, rng.nextBoolean());
        }
        BitSet sum = (BitSet) a.clone();
        sum.xor(b);
        BitSet ha = PostProcessing.toeplitz(a, 500, 120, 9);
        ha.xor(PostProcessing.toeplitz(b, 500, 120, 9));
        assertEquals(PostProcessing.toeplitz(sum, 500, 120, 9), ha);
        assertEquals(0.4999, PostProcessing.h(0.11), 1e-3);
    }

    @Test
    void wegmanCarterTagsDetectTampering() {
        WegmanCarterMac mac = new WegmanCarterMac(0x1234_5678_9ABCL);
        byte[] message = "bases: ZXXZ, sample: 17 errors".getBytes();
        long tag = mac.tag(message, 777);
        assertTrue(mac.verify(message, tag, 777));
        assertFalse(mac.verify("bases: ZXXZ, sample: 18 errors".getBytes(), tag, 777));
        assertFalse(mac.verify(message, tag, 778));
        assertTrue(WegmanCarterMac.forgeryProbability(1000) < 1e-15);
        BigInteger p = BigInteger.valueOf(WegmanCarterMac.PRIME);
        Random rng = new Random(10);
        for (int i = 0; i < 1000; i++) {
            long x = Math.floorMod(rng.nextLong(), WegmanCarterMac.PRIME);
            long y = Math.floorMod(rng.nextLong(), WegmanCarterMac.PRIME);
            assertEquals(BigInteger.valueOf(x).multiply(BigInteger.valueOf(y)).mod(p).longValueExact(),
                    WegmanCarterMac.mulMod(x, y));
        }
    }

    // ------------------------------------------------------------------ protocols

    @Test
    void bb84DistilsIdenticalSecretKeysWithoutAnEavesdropper() {
        BB84.Result r = BB84.run(BB84.Config.singlePhoton(300_000, OpticalChannel.fibre(25), 11));
        assertFalse(r.aborted(), r.abortReason());
        assertTrue(r.keysMatch());
        assertTrue(r.secure());
        assertEquals(0.01, r.qber(), 0.005);
        assertTrue(r.finalKeyBits() > 0.7 * r.rawKeyBits());
        assertEquals(r.finalKey(), BB84.run(BB84.Config.singlePhoton(300_000, OpticalChannel.fibre(25), 11)).finalKey());
    }

    @Test
    void interceptResendIsDetected() {
        BB84.Config c = BB84.Config.singlePhoton(300_000, OpticalChannel.fibre(25), 12);
        BB84.Result full = BB84.run(c.withEve(Eavesdropper.interceptResend(1)));
        assertTrue(full.aborted());
        assertEquals(0.25, full.qber(), 0.02);
        BB84.Result partial = BB84.run(c.withEve(Eavesdropper.interceptResend(0.1)));
        assertFalse(partial.aborted());
        assertEquals(0.05, partial.eveRawKnowledge(), 0.01);
        assertTrue(partial.secure());
    }

    @Test
    void photonNumberSplittingFoolsANaiveAnalysisButNotDecoyStates() {
        OpticalChannel fibre = OpticalChannel.fibre(25);
        BB84.Result naive = BB84.run(BB84.Config.weakCoherent(400_000, 0.5, false, fibre, 13)
                .withEve(Eavesdropper.photonNumberSplitting()));
        assertFalse(naive.aborted());
        assertTrue(naive.qber() < 0.02, "PNS causes no errors");
        assertTrue(naive.eveRawKnowledge() > 0.4);
        assertFalse(naive.secure(), "the naive key is not secret");

        BB84.Result honest = BB84.run(BB84.Config.weakCoherent(400_000, 0.5, true, fibre, 13));
        BB84.Result attacked = BB84.run(BB84.Config.weakCoherent(400_000, 0.5, true, fibre, 13)
                .withEve(Eavesdropper.photonNumberSplitting()));
        assertTrue(honest.secure());
        assertTrue(attacked.secure(), "decoy states keep the key secret");
        assertTrue(attacked.singlePhotonFraction() < 0.8 * honest.singlePhotonFraction());
    }

    @Test
    void e91ViolatesBellsInequalityUnlessIntercepted() {
        E91.Result honest = E91.run(E91.Config.symmetric(200_000, 20, 14));
        assertTrue(honest.bellViolation());
        assertEquals(2 * Math.sqrt(2) * Math.pow(1 - 2 * 0.01, 2), honest.chsh(), 0.06);
        assertFalse(honest.aborted(), honest.abortReason());
        assertTrue(honest.keysMatch());
        E91.Result attacked = E91.run(E91.Config.symmetric(200_000, 20, 14).withEve(Eavesdropper.interceptResend(1)));
        assertTrue(attacked.aborted());
        assertTrue(attacked.chsh() < 2);
        assertEquals(0, E91.deviceIndependentFraction(2.0));
        assertEquals(1, E91.deviceIndependentFraction(2 * Math.sqrt(2)), 1e-6);
    }

    // ------------------------------------------------------------------ QKD on the simulation clock

    @Test
    void aQkdLinkFeedsKeyToConsumersAndStallsUnderAttack() {
        boolean was = Log.isDisabled();
        Log.setDisabled(true);
        try {
            CloudSim.init(1, Calendar.getInstance(), false);
            BB84.Config block = BB84.Config.singlePhoton(40_000, OpticalChannel.fibre(25), 15);
            QkdLinkEntity link = new QkdLinkEntity("QKD", block, 0.04, 244, 100);
            link.setEavesdropperAt(0.1, Eavesdropper.interceptResend(1));
            link.setEavesdropperAt(0.3, Eavesdropper.none());
            double[] granted = new double[3];
            for (int i = 0; i < 3; i++) {
                int k = i;
                link.request(6000, () -> {
                    granted[k] = CloudSim.clock();
                    if (k == 2) {
                        link.stop();
                    }
                });
            }
            double end = CloudSim.startSimulation();
            CloudSim.stopSimulation();
            assertEquals(0, link.getWaitingRequests());
            assertEquals(18_000, link.getConsumedBits());
            assertTrue(granted[0] > 0 && granted[0] <= granted[1] && granted[1] <= granted[2]);
            assertTrue(link.getBlocks().stream().anyMatch(QkdLinkEntity.Block::aborted), "blocks abort under attack");
            assertTrue(link.getBlocks().stream().filter(b -> b.time() > 0.35).noneMatch(QkdLinkEntity.Block::aborted));
            // a block is exposed if the eavesdropper was active at any time while it was sent: 0.08-0.12 (attack
            // starts at 0.10) through 0.28-0.32 (attack ends at 0.30) abort, the blocks around them do not
            for (QkdLinkEntity.Block b : link.getBlocks()) {
                boolean exposed = b.time() > 0.1 + 1e-9 && b.time() - 0.04 < 0.3 - 1e-9;
                assertEquals(exposed, b.aborted(), "block ending at " + b.time());
            }
            assertTrue(end < 100, "the simulation ends when the link stops, not at the horizon");
        } finally {
            Log.setDisabled(was);
        }
    }
}
