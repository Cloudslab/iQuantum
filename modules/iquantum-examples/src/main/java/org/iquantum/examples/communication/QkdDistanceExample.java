/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.communication;

import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.OpticalChannel;

/**
 * QKD example 1: how far BB84 reaches. One million pulses are emulated photon by photon over telecom fibre of
 * growing length, with a single-photon source and with weak coherent pulses plus decoy states; every run goes all
 * the way to a final key (sifting, QBER sample, Cascade, verification, privacy amplification).
 * <p>
 * Argument: pulses per run (default 1 000 000).
 */
public class QkdDistanceExample {

    public static void main(String[] args) {
        long pulses = args.length > 0 ? Long.parseLong(args[0]) : 1_000_000;
        System.out.println("QKD example 1: BB84 key rate versus fibre length (" + pulses + " pulses per run)\n");
        System.out.printf("%-26s %6s %10s %9s %8s %8s %10s %12s  %s%n", "source", "km", "detections", "raw key",
                "QBER", "leaked", "final key", "bits/pulse", "status");
        for (double km : new double[]{10, 50, 100, 150, 200}) {
            OpticalChannel fibre = OpticalChannel.fibre(km);
            print("single photon", km, BB84.run(BB84.Config.singlePhoton(pulses, fibre, 11)));
            print("weak coherent + decoy", km, BB84.run(BB84.Config.weakCoherent(pulses, 0.5, true, fibre, 11)));
        }
        System.out.println("\nFibre 0.2 dB/km, 1% misalignment, superconducting detectors (90%, 1e-7 dark counts).");
    }

    private static void print(String source, double km, BB84.Result r) {
        System.out.printf("%-26s %6.0f %10d %9d %8.4f %8d %10d %12.2e  %s%n", source, km, r.detections(),
                r.rawKeyBits(), r.qber(), r.leakedBits(), r.finalKeyBits(), r.keyRatePerPulse(),
                r.aborted() ? "aborted: " + r.abortReason() : (r.keysMatch() ? "keys match" : "KEYS DIFFER"));
    }
}
