/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.benchmarks;

import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.E91;
import org.iquantum.qcomm.Eavesdropper;
import org.iquantum.qcomm.EntanglementApplications;
import org.iquantum.qcomm.OpticalChannel;

import java.util.Locale;

/**
 * Benchmark harness for the protocol comparison (iQuantum2 against QuNetSim).
 *
 * <pre>
 *   teleport &lt;trials&gt; &lt;pairFidelity&gt; &lt;seed&gt;          protocol,trials,mean,stderr,wall_s
 *   dense    &lt;trials&gt; &lt;pairFidelity&gt; &lt;seed&gt;          protocol,trials,mean,stderr,wall_s
 *   qkd      &lt;km,..&gt; &lt;pulses&gt; &lt;mu&gt; &lt;decoy 0|1&gt; &lt;seed&gt;
 *            km,pulses,mu,decoy,q_mu,q_nu,y0,qber,single_photon_fraction,e1,sifted,raw,leaked,final_key,aborted,
 *            key_rate_per_pulse,wall_s (fibre 0.2 dB/km, 1 % misalignment, SNSPD 90 %, dark count 1e-7)
 *   chsh     &lt;errorRate,..&gt; &lt;pairs&gt; &lt;seed&gt;           error_rate,pairs,coincidences,s,s_error,wall_s
 *            (E91 on lossless channels whose misalignment error is e on each arm)
 *   bb84     &lt;qubits&gt; &lt;eveFraction&gt; &lt;seed&gt;          protocol,qubits,sifted,qber,final_key,eve_known,wall_s
 * </pre>
 * Channels are ideal (lossless, noiseless, perfect detectors), as in QuNetSim's default network.
 */
public final class CommBench {

    private CommBench() {
    }

    public static void main(String[] args) {
        if (args.length < 4 || (args[0].equals("qkd") && args.length < 6)) {
            System.err.println("usage: teleport|dense <trials> <pairFidelity> <seed> | bb84 <qubits> <eveFraction> <seed>");
            System.exit(2);
        }
        long seed = args[0].equals("qkd") ? 0 : Long.parseLong(args[3]);
        switch (args[0]) {
            case "teleport", "dense" -> {
                int trials = Integer.parseInt(args[1]);
                double f = Double.parseDouble(args[2]);
                estimate(args[0], 2000, f, seed);                     // warm-up
                long t0 = System.nanoTime();
                EntanglementApplications.Estimate e = estimate(args[0], trials, f, seed);
                double wall = (System.nanoTime() - t0) / 1e9;
                System.out.println("protocol,trials,mean,stderr,wall_s");
                System.out.printf(Locale.ROOT, "%s,%d,%.9f,%.9f,%.6f%n", args[0], trials, e.mean(), e.standardError(),
                        wall);
            }
            case "bb84" -> {
                long qubits = Long.parseLong(args[1]);
                double eve = Double.parseDouble(args[2]);
                BB84.Config c = BB84.Config.singlePhoton(qubits, OpticalChannel.ideal(), seed);
                if (eve > 0) {
                    c = c.withEve(Eavesdropper.interceptResend(eve));
                }
                BB84.run(c.withSeed(seed + 1));                       // warm-up
                long t0 = System.nanoTime();
                BB84.Result r = BB84.run(c);
                double wall = (System.nanoTime() - t0) / 1e9;
                long sample = Math.round(r.siftedSignal() * c.sampleFraction());   // the QBER is measured on this sample
                System.out.println("protocol,qubits,sifted,qber_sample,qber,final_key,eve_known,wall_s");
                System.out.printf(Locale.ROOT, "bb84,%d,%d,%d,%.6f,%d,%d,%.6f%n", qubits, r.siftedSignal(), sample,
                        r.qber(), r.finalKeyBits(), r.eveKnownRawBits(), wall);
            }
            case "chsh" -> {
                long pairs = Long.parseLong(args[2]);
                System.out.println("error_rate,pairs,coincidences,s,s_error,wall_s");
                for (String es : args[1].split(",")) {
                    OpticalChannel arm = new OpticalChannel(1.0, Double.parseDouble(es), OpticalChannel.Detector.ideal());
                    E91.Config c = new E91.Config(pairs, arm, arm, Eavesdropper.none(), 0.1, 40, seed);
                    long t0 = System.nanoTime();
                    E91.Result r = E91.run(c);
                    double wall = (System.nanoTime() - t0) / 1e9;
                    System.out.printf(Locale.ROOT, "%s,%d,%d,%.6f,%.6f,%.4f%n", es, pairs, r.coincidences(), r.chsh(),
                            r.chshError(), wall);
                }
            }
            case "qkd" -> {
                long pulses = Long.parseLong(args[2]);
                double mu = Double.parseDouble(args[3]);
                boolean decoy = args[4].equals("1");
                long qkdSeed = Long.parseLong(args[5]);
                System.out.println("km,pulses,mu,decoy,q_mu,q_nu,y0,qber,single_photon_fraction,e1,sifted,raw,leaked,"
                        + "final_key,aborted,key_rate_per_pulse,wall_s");
                for (String ks : args[1].split(",")) {
                    double km = Double.parseDouble(ks);
                    BB84.Config c = BB84.Config.weakCoherent(pulses, mu, decoy, OpticalChannel.fibre(km), qkdSeed);
                    long t0 = System.nanoTime();
                    BB84.Result r = BB84.run(c);
                    double wall = (System.nanoTime() - t0) / 1e9;
                    double[] g = r.gains();
                    System.out.printf(Locale.ROOT, "%s,%d,%s,%b,%.9e,%.9e,%.9e,%.6f,%.6f,%.6f,%d,%d,%d,%d,%b,%.9e,%.4f%n",
                            ks, pulses, args[3], decoy, g[0], g[1], g[2], r.qber(), r.singlePhotonFraction(),
                            r.singlePhotonError(), r.siftedSignal(), r.rawKeyBits(), r.leakedBits(), r.finalKeyBits(),
                            r.aborted(), r.keyRatePerPulse(), wall);
                }
            }
            default -> {
                System.err.println("unknown protocol " + args[0]);
                System.exit(2);
            }
        }
    }

    private static EntanglementApplications.Estimate estimate(String protocol, int trials, double f, long seed) {
        return protocol.equals("teleport")
                ? EntanglementApplications.teleportation(f, trials, seed)
                : EntanglementApplications.superdenseCoding(f, OpticalChannel.ideal(), trials, seed);
    }
}
