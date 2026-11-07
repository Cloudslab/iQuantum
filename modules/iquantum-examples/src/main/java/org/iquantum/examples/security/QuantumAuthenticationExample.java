/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.security;

import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qsecurity.QuantumEntityAuthentication;
import org.iquantum.qsecurity.QuantumEntityAuthentication.Prover;
import org.iquantum.qsecurity.QuantumReadoutPuf;
import org.iquantum.qsecurity.WiesnerMoney;

/**
 * Quantum authentication experiments.
 * <ol>
 *   <li>Entity authentication with a shared secret: false-rejection rate (honest prover) and false-acceptance rate
 *   (impersonator, and an attacker who learned half the secret) as the acceptance threshold moves, emulated and
 *   exact.</li>
 *   <li>Quantum-readout PUF: a genuine object against an attacker who knows the PUF's complete description but must
 *   still handle unknown quantum challenges (measure-resend and optimal cloning).</li>
 *   <li>Wiesner quantum money: a measure-and-copy counterfeiter against the bank.</li>
 * </ol>
 */
public class QuantumAuthenticationExample {

    public static void main(String[] args) {
        int sessions = args.length > 0 ? Integer.parseInt(args[0]) : 20_000;
        OpticalChannel link = OpticalChannel.fibre(5, 0.2, 0.03, OpticalChannel.Detector.snspd());

        System.out.println("1. Entity authentication, 48 qubits per session, 3% channel error\n");
        System.out.printf("%10s %22s %26s %26s%n", "threshold", "FRR honest (exact)", "FAR impersonator (exact)",
                "FAR half secret (exact)");
        for (double t : new double[]{0.05, 0.08, 0.10, 0.15, 0.20}) {
            QuantumEntityAuthentication.Config c = new QuantumEntityAuthentication.Config(48, t, link, Prover.HONEST, 0.5);
            QuantumEntityAuthentication.Result h = QuantumEntityAuthentication.experiment(c, sessions, 1);
            QuantumEntityAuthentication.Result i = QuantumEntityAuthentication.experiment(c.with(Prover.IMPERSONATOR), sessions, 2);
            QuantumEntityAuthentication.Result p = QuantumEntityAuthentication.experiment(c.with(Prover.PARTIAL_KNOWLEDGE), sessions, 3);
            System.out.printf("%10.2f %11.4f (%.4f) %15.2e (%.2e) %15.2e (%.2e)%n", t, 1 - h.acceptanceRate(),
                    1 - h.analyticAcceptance(), i.acceptanceRate(), i.analyticAcceptance(), p.acceptanceRate(),
                    p.analyticAcceptance());
        }

        System.out.println("\n2. Quantum-readout PUF, 256 challenges, 2% readout noise, accept up to 10% failures\n");
        QuantumReadoutPuf puf = new QuantumReadoutPuf(256, 0.02, 42);
        System.out.printf("%8s %18s %18s %18s%n", "rounds", "genuine accepted", "measure-resend", "optimal cloning");
        for (int rounds : new int[]{5, 10, 20, 40}) {
            System.out.printf("%8d %18.4f %18.4f %18.4f%n", rounds,
                    puf.authenticate(rounds, 0.1, QuantumReadoutPuf.Responder.GENUINE, sessions / 4, 4).acceptanceRate(),
                    puf.authenticate(rounds, 0.1, QuantumReadoutPuf.Responder.MEASURE_RESEND, sessions / 4, 5).acceptanceRate(),
                    puf.authenticate(rounds, 0.1, QuantumReadoutPuf.Responder.OPTIMAL_CLONING, sessions / 4, 6).acceptanceRate());
        }
        System.out.println("   per-round success: genuine 0.98, measure-resend 3/4, optimal cloning 5/6");

        System.out.println("\n3. Wiesner quantum money, no storage noise, zero tolerance\n");
        System.out.printf("%8s %18s %22s %14s %16s%n", "qubits", "genuine accepted", "counterfeit success",
                "(5/8)^n", "optimal (3/4)^n");
        for (int n : new int[]{1, 2, 4, 8, 16}) {
            WiesnerMoney.Result m = WiesnerMoney.run(n, 0, 0, sessions, 7);
            System.out.printf("%8d %18.4f %22.5f %14.5f %16.5f%n", n, m.genuineAcceptance(), m.counterfeitRate(),
                    m.analyticCounterfeit(), m.optimalBound());
        }
    }
}
