/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.communication;

import org.iquantum.qcomm.E91;
import org.iquantum.qcomm.Eavesdropper;

/**
 * QKD example 3: entanglement-based QKD with a Bell test. A source between Alice and Bob emits Bell pairs; the CHSH
 * value S certifies the entanglement and bounds Eve's knowledge device-independently. An eavesdropper on Bob's arm
 * pushes S below 2 and the key is refused.
 */
public class EntanglementQkdExample {

    public static void main(String[] args) {
        long pairs = args.length > 0 ? Long.parseLong(args[0]) : 400_000;
        System.out.println("QKD example 3: E91 with a CHSH test (" + pairs + " pairs per run)\n");
        System.out.printf("%-30s %12s %16s %8s %8s %10s  %s%n", "scenario", "coincidences", "S", "QBER", "DI frac",
                "final key", "decision");
        for (double km : new double[]{10, 40, 80}) {
            run(String.format("%3.0f km, honest source", km), E91.Config.symmetric(pairs, km, 31));
        }
        for (double f : new double[]{0.3, 1.0}) {
            run(String.format("20 km, Eve on %3.0f%% of pairs", 100 * f),
                    E91.Config.symmetric(pairs, 20, 32).withEve(Eavesdropper.interceptResend(f)));
        }
        System.out.println("\nS = 2√2 ≈ 2.828 for perfect pairs; S ≤ 2 for any local-realistic or intercepted source.");
    }

    private static void run(String label, E91.Config c) {
        E91.Result r = E91.run(c);
        System.out.printf("%-30s %12d %9.3f ± %.3f %8.4f %10.3f %10d  %s%n", label, r.coincidences(), r.chsh(),
                r.chshError(), r.qber(), E91.deviceIndependentFraction(r.chsh()), r.finalKeyBits(),
                r.aborted() ? "abort: " + r.abortReason() : (r.keysMatch() ? "key accepted" : "KEYS DIFFER"));
    }
}
