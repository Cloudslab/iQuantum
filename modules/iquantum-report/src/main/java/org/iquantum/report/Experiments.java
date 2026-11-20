/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.E91;
import org.iquantum.qcomm.Eavesdropper;
import org.iquantum.qcomm.EntanglementApplications;
import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qec.CodeLibrary;
import org.iquantum.qec.CssCode;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.qec.QecSimulator;
import org.iquantum.qputwin.ChshExperiment;
import org.iquantum.qputwin.QPUTwinService;
import org.iquantum.qsecurity.QuantumEntityAuthentication;
import org.iquantum.qsecurity.QuantumReadoutPuf;
import org.iquantum.qsecurity.WiesnerMoney;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runs the stand-alone experiments of a scenario (protocols, security, error correction, resource planning and Bell
 * tests on QPUTwin twins) with the same engines as the rest of iQuantum2, and turns each into a report entry.
 */
public final class Experiments {

    private Experiments() {
    }

    /**
     * @param s     the scenario
     * @param nodes the scenario's QNodes by name (for {@code plan} on a QNode), may be empty
     * @return one result per experiment, in order
     */
    public static List<RunRecord.ExperimentResult> run(Scenario s, Map<String, QNode> nodes) {
        List<RunRecord.ExperimentResult> out = new ArrayList<>();
        long seed = s.seed();
        for (Scenario.Experiment e : s.experiments()) {
            long sd = seed + 7919L * (out.size() + 1);
            out.add(switch (e.type()) {
                case "bb84" -> bb84(e, sd);
                case "e91" -> e91(e, sd);
                case "teleportation", "superdense", "swapping" -> entanglement(e, sd);
                case "authentication" -> authentication(e, sd);
                case "puf" -> puf(e, sd);
                case "money" -> money(e, sd);
                case "qec" -> qec(e, sd);
                case "plan" -> plan(e, nodes);
                case "twin_chsh" -> twinChsh(e, sd);
                default -> throw new IllegalArgumentException("unknown experiment " + e.type());
            });
        }
        return out;
    }

    private static String[] row(String quantity, String value, String note) {
        return new String[]{quantity, value, note == null ? "" : note};
    }

    private static String pct(double x) {
        return String.format(Locale.ROOT, "%.2f %%", 100 * x);
    }

    private static String num(double x) {
        if (Double.isNaN(x)) {
            return "–";
        }
        double a = Math.abs(x);
        return a != 0 && (a < 1e-3 || a >= 1e6) ? String.format(Locale.ROOT, "%.3e", x)
                : String.format(Locale.ROOT, "%.4g", x);
    }

    private static RunRecord.ExperimentResult result(Scenario.Experiment e, List<String[]> rows, String verdict) {
        return new RunRecord.ExperimentResult(e.type(), e.name(), rows, List.of(), "", "", false, verdict);
    }

    private static Eavesdropper eve(String strategy, double fraction) {
        return switch (strategy) {
            case "intercept_resend" -> Eavesdropper.interceptResend(fraction);
            case "photon_number_splitting" -> Eavesdropper.photonNumberSplitting();
            default -> Eavesdropper.none();
        };
    }

    static RunRecord.ExperimentResult bb84(Scenario.Experiment e, long seed) {
        BB84.Config c = BB84.Config.weakCoherent(e.integer("pulses"), e.num("mu"), e.flag("decoy"),
                OpticalChannel.fibre(e.num("km")), seed).withEve(eve(e.str("eavesdropper"), e.num("fraction")));
        BB84.Result r = BB84.run(c);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Fibre", num(e.num("km")) + " km", "0.2 dB/km"));
        rows.add(row("Pulses / detections", num(r.pulses()) + " / " + num(r.detections()), null));
        rows.add(row("Sifted bits", num(r.siftedSignal()), null));
        rows.add(row("QBER", pct(r.qber()), "abort above 11 %"));
        rows.add(row("Single-photon fraction (lower bound)", num(r.singlePhotonFraction()),
                e.flag("decoy") ? "finite-size decoy bound" : "no decoys"));
        rows.add(row("Final key", num(r.finalKeyBits()) + " bits", num(r.keyRatePerPulse()) + " bits/pulse"));
        rows.add(row("Eavesdropper", e.str("eavesdropper"), num(r.eveKnownRawBits()) + " raw bits known"));
        rows.add(row("Ground-truth audit", r.aborted() ? "aborted" : r.secure() ? "SECURE" : "LEAKED",
                r.aborted() ? r.abortReason() : null));
        String verdict = r.aborted() ? "The protocol aborted: " + r.abortReason() + "."
                : r.secure() ? "A secure key of " + r.finalKeyBits() + " bits; the eavesdropper learned nothing of it."
                : "The accepted key is LEAKED: the analysis under-estimated what the eavesdropper learned.";
        return result(e, rows, verdict);
    }

    static RunRecord.ExperimentResult e91(Scenario.Experiment e, long seed) {
        E91.Config c = E91.Config.symmetric(e.integer("pairs"), e.num("km"), seed)
                .withEve(eve(e.str("eavesdropper"), e.num("fraction")));
        E91.Result r = E91.run(c);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Pairs / coincidences", num(r.pairs()) + " / " + num(r.coincidences()), num(e.num("km")) + " km"));
        rows.add(row("CHSH S", String.format(Locale.ROOT, "%.3f ± %.3f", r.chsh(), r.chshError()),
                "bound 2, max 2.83"));
        rows.add(row("QBER", pct(r.qber()), null));
        rows.add(row("Device-independent key fraction", num(E91.deviceIndependentFraction(r.chsh())), null));
        rows.add(row("Final key", num(r.finalKeyBits()) + " bits", r.aborted() ? r.abortReason() : null));
        return result(e, rows, r.bellViolation() ? "Bell inequality violated: the source is certified entangled."
                : "No Bell violation: no device-independent key.");
    }

    static RunRecord.ExperimentResult entanglement(Scenario.Experiment e, long seed) {
        int trials = (int) e.integer("trials");
        EntanglementApplications.Estimate est;
        String what;
        String ideal;
        switch (e.type()) {
            case "teleportation" -> {
                est = EntanglementApplications.teleportation(e.num("fidelity"), trials, seed);
                what = "Teleportation fidelity";
                ideal = "classical limit 2/3";
            }
            case "superdense" -> {
                est = EntanglementApplications.superdenseCoding(e.num("fidelity"), OpticalChannel.fibre(e.num("km")),
                        trials, seed);
                what = "Superdense-coding success";
                ideal = "2 bits per qubit when 1";
            }
            default -> {
                est = EntanglementApplications.entanglementSwapping(e.num("f1"), e.num("f2"), trials, seed);
                what = "Swapped-pair fidelity";
                ideal = "Werner: F1·F2 + (1−F1)(1−F2)/3";
            }
        }
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Trials", num(est.trials()), null));
        rows.add(row(what, String.format(Locale.ROOT, "%.4f ± %.4f", est.mean(), est.standardError()), ideal));
        return result(e, rows, what + " " + String.format(Locale.ROOT, "%.3f", est.mean()) + ".");
    }

    static RunRecord.ExperimentResult authentication(Scenario.Experiment e, long seed) {
        QuantumEntityAuthentication.Prover p = QuantumEntityAuthentication.Prover.valueOf(
                e.str("prover").toUpperCase(Locale.ROOT));
        QuantumEntityAuthentication.Config c = new QuantumEntityAuthentication.Config((int) e.integer("rounds"),
                e.num("threshold"), OpticalChannel.fibre(e.num("km")), p, e.num("known_fraction"));
        QuantumEntityAuthentication.Result r = QuantumEntityAuthentication.experiment(c, (int) e.integer("sessions"),
                seed);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Prover", e.str("prover"), e.integer("rounds") + " rounds, threshold " + pct(e.num("threshold"))));
        rows.add(row("Per-round error", pct(r.perRoundError()), null));
        rows.add(row("Accepted sessions", r.accepted() + " / " + r.sessions(), pct(r.acceptanceRate())));
        rows.add(row("Analytic acceptance", pct(r.analyticAcceptance()), "binomial tail"));
        boolean honest = p == QuantumEntityAuthentication.Prover.HONEST;
        return result(e, rows, (honest ? "False-reject rate " + pct(1 - r.acceptanceRate())
                : "False-accept rate " + pct(r.acceptanceRate())) + ".");
    }

    static RunRecord.ExperimentResult puf(Scenario.Experiment e, long seed) {
        QuantumReadoutPuf puf = new QuantumReadoutPuf((int) e.integer("challenges"), e.num("noise"), seed);
        QuantumReadoutPuf.Responder who = QuantumReadoutPuf.Responder.valueOf(e.str("responder").toUpperCase(Locale.ROOT));
        QuantumReadoutPuf.Result r = puf.authenticate((int) e.integer("rounds"), e.num("threshold"), who,
                (int) e.integer("sessions"), seed + 1);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Responder", e.str("responder"), e.integer("challenges") + " challenges"));
        rows.add(row("Per-round success", pct(r.perRoundSuccess()), "analytic " + pct(r.analyticPerRound())));
        rows.add(row("Accepted sessions", r.accepted() + " / " + r.sessions(), pct(r.acceptanceRate())));
        return result(e, rows, (who == QuantumReadoutPuf.Responder.GENUINE ? "Genuine acceptance "
                : "Attack success ") + pct(r.acceptanceRate()) + ".");
    }

    static RunRecord.ExperimentResult money(Scenario.Experiment e, long seed) {
        WiesnerMoney.Result r = WiesnerMoney.run((int) e.integer("qubits"), e.num("noise"),
                (int) e.integer("tolerance"), (int) e.integer("trials"), seed);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Banknote", e.integer("qubits") + " qubits", "tolerance " + e.integer("tolerance") + " errors"));
        rows.add(row("Genuine notes accepted", pct(r.genuineAcceptance()), null));
        rows.add(row("Counterfeits accepted", pct(r.counterfeitRate()), "analytic " + pct(r.analyticCounterfeit())));
        return result(e, rows, "A counterfeiter succeeds with probability " + pct(r.counterfeitRate()) + ".");
    }

    static RunRecord.ExperimentResult qec(Scenario.Experiment e, long seed) {
        String code = e.str("code");
        QecSimulator.PauliChannel ch = QecSimulator.PauliChannel.valueOf(e.str("channel").toUpperCase(Locale.ROOT));
        List<Integer> ds = new ArrayList<>();
        if (code.equals("steane") || code.equals("shor")) {
            ds.add(3);
        } else {
            for (double d : e.list("distances")) {
                int di = (int) Math.round(d);
                ds.add(di % 2 == 0 ? di + 1 : di);
            }
        }
        List<Double> ps = e.list("p");
        List<RunRecord.Series> series = new ArrayList<>();
        List<String[]> rows = new ArrayList<>();
        long trials = e.integer("shots");
        for (int d : ds) {
            CssCode c = switch (code) {
                case "repetition" -> CodeLibrary.repetition(d);
                case "steane" -> CodeLibrary.steane();
                case "shor" -> CodeLibrary.shor();
                default -> CodeLibrary.rotatedSurface(d);
            };
            double[] x = new double[ps.size()];
            double[] y = new double[ps.size()];
            for (int i = 0; i < ps.size(); i++) {
                QecSimulator.Result r = QecSimulator.run(c, ch, ps.get(i), trials, seed + 31L * d + i);
                x[i] = ps.get(i);
                y[i] = Math.max(r.logicalErrorRate(), 0.5 / trials);
            }
            series.add(new RunRecord.Series("d = " + d, x, y));
            rows.add(row(code + " d=" + d, "p_L(" + num(x[0]) + ") = " + num(y[0]),
                    "p_L(" + num(x[x.length - 1]) + ") = " + num(y[y.length - 1])));
        }
        String verdict = series.size() > 1 ? "Curves cross near the threshold; below it a larger distance lowers p_L."
                : "Logical error rate against physical error rate.";
        return new RunRecord.ExperimentResult(e.type(), e.name(), rows, series, "physical error rate p",
                "logical error rate p_L", true, verdict);
    }

    static RunRecord.ExperimentResult plan(Scenario.Experiment e, Map<String, QNode> nodes) {
        FaultTolerantPlanner.Workload w = new FaultTolerantPlanner.Workload((int) e.integer("logical_qubits"),
                (int) e.integer("depth"), e.integer("t_gates"), e.num("target_error"));
        String node = e.str("node");
        FaultTolerantPlanner.PhysicalProfile prof = node != null && nodes.containsKey(node)
                ? FaultTolerantPlanner.PhysicalProfile.of(nodes.get(node))
                : new FaultTolerantPlanner.PhysicalProfile(e.num("physical_error"), e.num("cycle_s"),
                (int) Math.min(Integer.MAX_VALUE, e.integer("qubits")));
        FaultTolerantPlanner.Plan p = new FaultTolerantPlanner().plan(w, prof);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Workload", w.logicalQubits() + " logical qubits, depth " + w.logicalDepth(),
                num(w.tCount()) + " T gates, target " + num(w.targetLogicalError())));
        rows.add(row("Device", node != null ? node : "physical error " + num(prof.physicalError()),
                num(prof.availableQubits()) + " qubits, cycle " + num(prof.cycleSeconds()) + " s"));
        if (p.feasible()) {
            rows.add(row("Code distance", Integer.toString(p.distance()), p.dataTiles() + " data + " + p.factoryTiles()
                    + " factory tiles"));
            rows.add(row("Physical qubits", num(p.physicalQubits()), p.distillationLevels() + " distillation level(s)"));
            rows.add(row("Run time", num(p.runtimeSeconds()) + " s", null));
            rows.add(row("Total logical error", num(p.totalLogicalError()), null));
        }
        return result(e, rows, p.feasible() ? "Feasible with distance " + p.distance() + "."
                : "Not feasible: " + p.reason() + ".");
    }

    static RunRecord.ExperimentResult twinChsh(Scenario.Experiment e, long seed) {
        String twin = e.str("twin");
        ChshExperiment.Result r = ChshExperiment.run(QPUTwinService.ensure(List.of(twin)), twin,
                (int) e.integer("shots"), 1.0, seed);
        List<String[]> rows = new ArrayList<>();
        rows.add(row("Twin", twin, e.integer("shots") + " shots per setting"));
        rows.add(row("CHSH S", String.format(Locale.ROOT, "%.3f ± %.3f", r.s(), r.standardError()),
                "bound 2, max 2.83"));
        return result(e, rows, r.s() - 3 * r.standardError() > 2
                ? "The twin violates the Bell inequality by more than 3 standard errors."
                : "No significant Bell violation on this twin.");
    }
}
