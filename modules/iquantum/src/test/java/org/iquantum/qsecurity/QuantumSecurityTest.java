package org.iquantum.qsecurity;

import org.iquantum.qcomm.OpticalChannel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuantumSecurityTest {

    private static final OpticalChannel LINK = OpticalChannel.fibre(5, 0.2, 0.03, OpticalChannel.Detector.snspd());

    @Test
    void entityAuthenticationMatchesTheBinomialTheory() {
        for (QuantumEntityAuthentication.Prover p : QuantumEntityAuthentication.Prover.values()) {
            QuantumEntityAuthentication.Config c = new QuantumEntityAuthentication.Config(32, 0.15, LINK, p, 0.5);
            QuantumEntityAuthentication.Result r = QuantumEntityAuthentication.experiment(c, 20_000, 1);
            double sigma = Math.sqrt(r.analyticAcceptance() * (1 - r.analyticAcceptance()) / r.sessions());
            assertEquals(r.analyticAcceptance(), r.acceptanceRate(), 4 * sigma + 1e-3, p.name());
        }
        QuantumEntityAuthentication.Config c = new QuantumEntityAuthentication.Config(64, 0.1, LINK,
                QuantumEntityAuthentication.Prover.IMPERSONATOR, 0);
        assertEquals(0.03 * 0.5 + 0.25, QuantumEntityAuthentication.perRoundError(c), 1e-12);
        assertTrue(QuantumEntityAuthentication.acceptanceProbability(64, 0.265, 0.1) < 1e-3);
        assertTrue(QuantumEntityAuthentication.acceptanceProbability(64, 0.03, 0.1) > 0.99);
        assertEquals(1, QuantumEntityAuthentication.acceptanceProbability(10, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new QuantumEntityAuthentication.Config(0, 0.1, LINK,
                QuantumEntityAuthentication.Prover.HONEST, 0));
    }

    @Test
    void quantumReadoutPufsResistAttackersWhoKnowTheirDescription() {
        QuantumReadoutPuf puf = new QuantumReadoutPuf(64, 0.02, 2);
        for (QuantumReadoutPuf.Responder r : QuantumReadoutPuf.Responder.values()) {
            QuantumReadoutPuf.Result x = puf.authenticate(10, 0.1, r, 3000, 3);
            assertEquals(x.analyticPerRound(), x.perRoundSuccess(), 0.01, r.name());
        }
        assertTrue(puf.authenticate(30, 0.1, QuantumReadoutPuf.Responder.GENUINE, 2000, 4).acceptanceRate() > 0.95);
        double clone10 = puf.authenticate(10, 0.1, QuantumReadoutPuf.Responder.OPTIMAL_CLONING, 2000, 5).acceptanceRate();
        double clone40 = puf.authenticate(40, 0.1, QuantumReadoutPuf.Responder.OPTIMAL_CLONING, 2000, 5).acceptanceRate();
        // a cloner fails 1/6 of the rounds, above the 10% tolerance, so more rounds shut it out
        assertTrue(clone40 < clone10 / 2, clone10 + " -> " + clone40);
        assertEquals(binomialAtMost(40, 1.0 / 6, 4), clone40, 0.04);
    }

    @Test
    void wiesnerMoneyCannotBeCopied() {
        WiesnerMoney.Result r = WiesnerMoney.run(4, 0, 0, 40_000, 6);
        assertEquals(1.0, r.genuineAcceptance());
        double sigma = Math.sqrt(r.analyticCounterfeit() * (1 - r.analyticCounterfeit()) / r.trials());
        assertEquals(Math.pow(5.0 / 8.0, 4), r.counterfeitRate(), 4 * sigma);
        assertTrue(r.counterfeitRate() <= r.optimalBound());
        WiesnerMoney.Result noisy = WiesnerMoney.run(16, 0.02, 2, 5_000, 7);
        assertTrue(noisy.genuineAcceptance() > 0.95);
        assertTrue(noisy.counterfeitRate() < noisy.genuineAcceptance() / 10, "counterfeit " + noisy.counterfeitRate());
    }

    private static double binomialAtMost(int n, double p, int k) {
        return QuantumEntityAuthentication.acceptanceProbability(n, p, (double) k / n);
    }
}
