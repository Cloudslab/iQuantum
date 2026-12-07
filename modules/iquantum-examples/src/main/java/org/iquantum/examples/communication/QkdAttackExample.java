/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.communication;

import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.Eavesdropper;
import org.iquantum.qcomm.OpticalChannel;

/**
 * QKD example 2: attacks on BB84 and a ground-truth security audit.
 * <p>
 * Intercept-resend raises the error rate (25% when every pulse is attacked) and is caught by the QBER check.
 * Photon-number splitting against weak coherent pulses causes no errors at all: a naive analysis that treats every
 * detection as a single photon accepts the key, and the emulator, which knows exactly which bits Eve holds, shows
 * that this key is not secret. With decoy states, Alice and Bob notice that their single-photon yield collapsed and
 * shorten the key accordingly.
 */
public class QkdAttackExample {

    public static void main(String[] args) {
        long pulses = args.length > 0 ? Long.parseLong(args[0]) : 600_000;
        OpticalChannel fibre = OpticalChannel.fibre(25);
        System.out.println("QKD example 2: attacks and the ground-truth audit (25 km, " + pulses + " pulses)\n");
        System.out.printf("%-38s %8s %8s %10s %12s %10s  %s%n", "scenario", "QBER", "Y1 frac", "final key",
                "Eve knows", "audit", "decision");
        for (double f : new double[]{0, 0.05, 0.1, 0.25, 0.5, 1.0}) {
            run(String.format("single photon, intercept-resend %3.0f%%", 100 * f),
                    BB84.Config.singlePhoton(pulses, fibre, 21).withEve(Eavesdropper.interceptResend(f)));
        }
        BB84.Config naive = BB84.Config.weakCoherent(pulses, 0.5, false, fibre, 22);
        BB84.Config decoy = BB84.Config.weakCoherent(pulses, 0.5, true, fibre, 22);
        run("weak coherent, no decoy, no attack", naive);
        run("weak coherent, no decoy, PNS attack", naive.withEve(Eavesdropper.photonNumberSplitting()));
        run("weak coherent + decoy, no attack", decoy);
        run("weak coherent + decoy, PNS attack", decoy.withEve(Eavesdropper.photonNumberSplitting()));
        System.out.println("\nAudit: SECURE when the final key is shorter than the raw bits Eve does not know minus"
                + " the disclosed parities (leftover hash lemma); LEAKED otherwise.");
    }

    private static void run(String label, BB84.Config c) {
        BB84.Result r = BB84.run(c);
        System.out.printf("%-38s %8.4f %8s %10d %11.1f%% %10s  %s%n", label, r.qber(),
                Double.isNaN(r.singlePhotonFraction()) ? "-" : String.format("%.3f", r.singlePhotonFraction()),
                r.finalKeyBits(), 100 * r.eveRawKnowledge(), r.aborted() ? "-" : r.secure() ? "SECURE" : "LEAKED",
                r.aborted() ? "abort: " + r.abortReason() : "key accepted");
    }
}
