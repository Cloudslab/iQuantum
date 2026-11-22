/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.iquantum.report.svg.Axis;
import org.iquantum.report.svg.Svg;
import org.iquantum.report.svg.Theme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The pages of a report, as SVG documents on A4 landscape (842 x 595 pt). */
public final class ReportPages {

    public static final double W = 842;
    public static final double H = 595;
    static final double L = 36;
    static final double R = W - 36;
    static final double TOP = 100;
    static final double BOTTOM = 548;
    static final String[] SERIES = {Theme.CLASSICAL, Theme.QUANTUM, Theme.NETWORK, Theme.QKD, Theme.ORANGE,
            Theme.SKY, Theme.INK};

    private ReportPages() {
    }

    /** Provenance shown on the cover and in footers. */
    public record Provenance(String source, String sha256, String generatedUtc, String version, String java) { }

    // ----------------------------------------------------------------------------------------------- frame
    static Svg frame(String title, String subtitle, RunRecord r, Provenance p, int page, int pages) {
        Svg s = new Svg(W, H, title);
        s.rect(0, 0, W, H, 0, Theme.PAPER, null, 0);
        s.eyebrow(L, 34, "iQuantum2 · simulation report · " + r.scenario().name(), Theme.SOFT);
        s.text(L, 57, title, 17, Theme.INK, "start", 600);
        if (subtitle != null && !subtitle.isEmpty()) {
            s.text(L, 73, subtitle, 8.5, Theme.MUTED, "start", 400);
        }
        s.line(L, 84, R, 84, Theme.RULE, 0.8, null);
        s.line(L, H - 30, R, H - 30, Theme.RULE, 0.8, null);
        s.text(L, H - 17, r.scenario().name(), 7, Theme.SOFT, "start", 400);
        s.text(W / 2, H - 17, "iQuantum2 " + p.version() + " · " + p.generatedUtc() + " · scenario sha256 "
                + p.sha256().substring(0, 12), 7, Theme.SOFT, "middle", 400);
        s.text(R, H - 17, page + " / " + pages, 7, Theme.SOFT, "end", 400);
        return s;
    }

    // ----------------------------------------------------------------------------------------------- cover
    static Svg cover(RunRecord r, Provenance p, int page, int pages) {
        Scenario sc = r.scenario();
        Svg s = frame(sc.name(), "Scenario run on one discrete-event clock (CloudSim 7) by iQuantum2", r, p, page,
                pages);
        double y = TOP + 4;
        for (String line : wrap(sc.description().isBlank() ? "No description given in the scenario file."
                : sc.description(), 120)) {
            s.text(L, y, line, 9.5, Theme.INK, "start", 400);
            y += 14;
        }
        // KPI tiles
        y += 10;
        long okC = r.cloudlets().stream().filter(RunRecord.Job::success).count();
        long okQ = r.qtasks().stream().filter(RunRecord.Job::success).count();
        int pairs = r.requests().stream().mapToInt(q -> q.delivered().size()).sum();
        int wanted = r.requests().stream().mapToInt(RunRecord.RequestRun::pairsRequested).sum();
        long key = r.qkd().stream().mapToLong(RunRecord.QkdRun::producedBits).sum();
        String[][] kpis = {
                {"time", "Makespan", fmtTime(r.makespan()), "simulated, wall " + r.wallMillis() + " ms"},
                {"bare-metal-server", "Cloudlets", okC + " / " + r.cloudlets().size(), "finished successfully"},
                {"quantum-qpu", "QTasks", okQ + " / " + r.qtasks().size(), "finished successfully"},
                {"network-3", "Entangled pairs", pairs + " / " + wanted, "delivered / requested"},
                {"password", "Secret key", fmtBits(key), "produced by QKD links"}};
        String[] colors = {Theme.INK, Theme.CLASSICAL, Theme.QUANTUM, Theme.NETWORK, Theme.QKD};
        double tw = (R - L - 4 * 12) / 5;
        for (int i = 0; i < kpis.length; i++) {
            double x = L + i * (tw + 12);
            s.rect(x, y, tw, 74, 8, Theme.PANEL, Theme.RULE, 0.8);
            s.iconTile(kpis[i][0], x + 12, y + 12, 24, colors[i]);
            s.text(x + 44, y + 23, kpis[i][1], 8, Theme.MUTED, "start", 400);
            s.text(x + 12, y + 56, kpis[i][2], 17, Theme.INK, "start", 600);
            s.text(x + 12, y + 67, kpis[i][3], 6.5, Theme.SOFT, "start", 400);
        }
        y += 100;
        // environment and provenance tables
        double colW = (R - L - 24) / 2;
        List<String[]> env = new ArrayList<>();
        env.add(new String[]{"Workflow", sc.workflow() == Scenario.Workflow.PIPELINE
                ? "pipeline: classical → network → quantum" : "independent: every job starts at t = 0"});
        env.add(new String[]{"Classical cloud", r.datacenters().size() + " datacenters, "
                + r.datacenters().stream().mapToInt(RunRecord.Dc::hosts).sum() + " hosts, " + r.vms().size()
                + " VMs, " + r.cloudlets().size() + " cloudlets"});
        env.add(new String[]{"Quantum cloud", r.qdatacenters().size() + " datacenters, " + r.qnodes().size()
                + " QNodes (" + r.qnodes().stream().mapToInt(RunRecord.QNodeRun::qubits).sum() + " qubits), "
                + r.qtasks().size() + " QTasks"});
        Scenario.Network n = sc.network();
        env.add(new String[]{"Quantum network", n == null ? "none" : n.nodes().size() + " nodes, " + n.links().size()
                + " fibre links, " + n.requests().size() + " requests"});
        env.add(new String[]{"QKD links", r.qkd().isEmpty() ? "none" : r.qkd().size() + " BB84 link(s), "
                + r.qkd().stream().filter(q -> q.attack() != null).count() + " attacked"});
        table(s, L, y, colW, "Environment", env);
        List<String[]> prov = List.of(
                new String[]{"Scenario file", p.source()},
                new String[]{"SHA-256", p.sha256().substring(0, 32) + "…"},
                new String[]{"Seed", String.valueOf(sc.seed())},
                new String[]{"Generated", p.generatedUtc()},
                new String[]{"Toolkit", "iQuantum2 " + p.version() + " on " + p.java()});
        table(s, L + colW + 24, y, colW, "Provenance (reproduce with: bin/iquantum2 simulate <file>)", prov);
        y += 8 + 19 * 5 + 26;
        List<String[]> stages = new ArrayList<>();
        for (String[] st : stages(r)) {
            stages.add(new String[]{st[0], fmtTime(Double.parseDouble(st[1])) + "  →  "
                    + fmtTime(Double.parseDouble(st[2]))});
        }
        if (!stages.isEmpty()) {
            table(s, L, y, colW, "When each side was busy (first start → last finish)", stages);
        }
        List<String[]> contents = new ArrayList<>();
        contents.add(new String[]{"Architecture", "the environment as built: datacenters, hosts and VMs, QNodes "
                + "with coupling maps, the network with request routes, QKD links, link budget"});
        contents.add(new String[]{"Timeline", "every cloudlet, QTask, delivered pair and key block on the clock"});
        if (!r.cloudlets().isEmpty() || !r.qtasks().isEmpty()) {
            contents.add(new String[]{"Utilisation", "busy fraction per resource and jobs completed over time"});
        }
        if (!r.requests().isEmpty()) {
            contents.add(new String[]{"Entanglement", "pairs delivered and their fidelity per request"});
        }
        if (!r.qkd().isEmpty()) {
            contents.add(new String[]{"QKD", "secret key per block and QBER, with any attack window"});
        }
        if (ExtraPages.hasReliability(r)) {
            contents.add(new String[]{"Reliability", "QNode outages and availability, recovery of every QTask, "
                    + "digital-twin results, surface-code plans"});
        }
        if (!r.experiments().isEmpty()) {
            contents.add(new String[]{"Experiments", r.experiments().size() + " stand-alone protocol, security and "
                    + "error-correction experiment(s)"});
        }
        table(s, L + colW + 24, y, colW, "Contents", contents);
        return s;
    }

    static void table(Svg s, double x, double y, double w, String title, List<String[]> rows) {
        s.eyebrow(x, y, title, Theme.MUTED);
        double yy = y + 8;
        for (String[] row : rows) {
            s.line(x, yy, x + w, yy, Theme.RULE, 0.6, null);
            s.text(x, yy + 13, row[0], 8, Theme.MUTED, "start", 400);
            s.text(x + 110, yy + 13, clip(row[1], (int) ((w - 110) / 4.4)), 8, Theme.INK, "start", 400);
            yy += 19;
        }
        s.line(x, yy, x + w, yy, Theme.RULE, 0.6, null);
    }

    // ----------------------------------------------------------------------------------------------- architecture
    static Svg architecture(RunRecord r, Provenance p, int page, int pages) {
        Scenario sc = r.scenario();
        Svg s = frame("Environment architecture", "Built from the scenario file and the placements, routes and "
                + "devices of this run", r, p, page, pages);
        boolean pipe = sc.workflow() == Scenario.Workflow.PIPELINE;
        s.rect(L, TOP - 6, R - L, 26, 7, Theme.tint(Theme.INK, 0.06), Theme.RULE, 0.8);
        s.icon("time", L + 10, TOP, 13, Theme.INK);
        s.text(L + 29, TOP + 11, "One discrete-event clock (CloudSim 7) · simulated " + fmtTime(r.makespan()) + " · "
                + (pipe ? "pipeline: classical → network → quantum, each stage starts when the previous one ends"
                : "independent workflow: every job is submitted at t = 0"), 8.3, Theme.INK, "start", 600);
        List<String> cols = columns(r);
        double top = TOP + 30;
        double gap = 22;
        double cw = (R - L - gap * (cols.size() - 1)) / Math.max(1, cols.size());
        double need = zonesHeight(r, cols, cw);
        double band = technicalPanels(r).isEmpty() || splitArchitecture(r) ? 0 : 132;
        double zh = Math.min(need, BOTTOM - 22 - band - top - (band > 0 ? 12 : 0));
        for (int i = 0; i < cols.size(); i++) {
            double x = L + i * (cw + gap);
            switch (cols.get(i)) {
                case "classical" -> classicalZone(s, r, x, top, cw, zh);
                case "network" -> networkZone(s, r, x, top, cw, zh);
                default -> quantumZone(s, r, x, top, cw, zh);
            }
            if (i + 1 < cols.size()) {
                double ax = x + cw + 3;
                String c = pipe ? Theme.ACCENT : Theme.SOFT;
                s.path("M" + Svg.f(ax) + "," + Svg.f(top + 20) + " L" + Svg.f(ax + gap - 8) + "," + Svg.f(top + 20),
                        "none", c, 1.4, pipe ? null : "3,2");
                s.path("M" + Svg.f(ax + gap - 12) + "," + Svg.f(top + 16) + " L" + Svg.f(ax + gap - 6) + ","
                        + Svg.f(top + 20) + " L" + Svg.f(ax + gap - 12) + "," + Svg.f(top + 24) + " Z", c, null, 0, null);
                if (pipe) {
                    s.text(ax + gap / 2 - 1, top + 34, String.valueOf(i + 2), 6.5, Theme.ACCENT, "middle", 600);
                }
            }
        }
        if (band > 0) {
            drawTechnicalBand(s, r, top + zh + 12, BOTTOM - 22);
        }
        legend(s, BOTTOM - 6, new String[][]{{"c", Theme.CLASSICAL, "Classical cloud"},
                {"c", Theme.NETWORK, "Quantum network"}, {"c", Theme.QKD, "QKD link"},
                {"c", Theme.QUANTUM, "Quantum cloud"}, {"l", Theme.ACCENT, "Request route / attack"},
                {"l", pipe ? Theme.ACCENT : Theme.SOFT, pipe ? "Pipeline stage order" : "Independent sides"}});
        return s;
    }

    static List<String> columns(RunRecord r) {
        List<String> cols = new ArrayList<>();
        if (!r.datacenters().isEmpty()) {
            cols.add("classical");
        }
        if (r.scenario().network() != null || !r.qkd().isEmpty()) {
            cols.add("network");
        }
        if (!r.qdatacenters().isEmpty()) {
            cols.add("quantum");
        }
        return cols;
    }

    static double zonesHeight(RunRecord r, List<String> cols, double cw) {
        double need = 150;
        for (String c : cols) {
            need = Math.max(need, switch (c) {
                case "classical" -> classicalHeight(r, cw);
                case "network" -> networkHeight(r, cw);
                default -> quantumHeight(r);
            });
        }
        return need;
    }

    /**
     * @return whether the zones need the whole page, so the technical band (link budget, coupling maps, capacity)
     * goes on a page of its own
     */
    static boolean splitArchitecture(RunRecord r) {
        if (technicalPanels(r).isEmpty()) {
            return false;
        }
        List<String> cols = columns(r);
        double cw = (R - L - 22 * (cols.size() - 1)) / Math.max(1, cols.size());
        double top = TOP + 30;
        return zonesHeight(r, cols, cw) > BOTTOM - 22 - 132 - top - 12;
    }

    /** The technical band of the architecture page, on a page of its own when the zones need the whole page. */
    static Svg architectureDetails(RunRecord r, Provenance p, int page, int pages) {
        Svg s = frame("Environment architecture: technical details", "Fibre link budget, qubit coupling maps and "
                + "datacenter capacity of the environment on the previous page", r, p, page, pages);
        double bandBottom = TOP + 200;
        drawTechnicalBand(s, r, TOP, bandBottom);
        if (!r.qnodes().isEmpty()) {
            double y = bandBottom + 26;
            s.eyebrow(L, y, "QNode inventory", Theme.MUTED);
            String[] head = {"QNode", "Datacenter", "Kind", "Device", "Qubits", "Couplers", "QV", "CLOPS", "QTasks",
                    "Outages"};
            double[] cx = {0, 92, 184, 262, 360, 410, 468, 540, 610, 668};
            y += 14;
            for (int i = 0; i < head.length; i++) {
                s.text(L + cx[i], y, head[i], 7, Theme.MUTED, "start", 600);
            }
            Map<Integer, String> dcName = new HashMap<>();
            r.qdatacenters().forEach(d -> dcName.put(d.id(), d.name()));
            int shown = 0;
            for (RunRecord.QNodeRun n : r.qnodes()) {
                if (y > BOTTOM - 34) {
                    s.text(L, y + 12, (r.qnodes().size() - shown) + " more QNodes in results.csv", 6.8, Theme.SOFT,
                            "start", 400);
                    break;
                }
                s.line(L, y + 4, R, y + 4, Theme.RULE, 0.5, null);
                y += 15;
                long jobs = r.qtasks().stream().filter(j -> j.resource() == n.id()).count();
                long outs = r.outages().stream().filter(o -> o.qnodeId() == n.id()).count();
                String kind = n.twin() ? "QPUTwin twin" : n.calibrated() ? "calibrated" : "generic";
                String[] v = {clip(n.name(), 16), clip(dcName.getOrDefault(n.datacenterId(), "–"), 16), kind,
                        n.backend() == null ? "–" : n.backend(), Integer.toString(n.qubits()),
                        Integer.toString(n.couplings().size()), Integer.toString(n.quantumVolume()),
                        Axis.label(n.clops() >= 100 ? Math.round(n.clops()) : n.clops()), Long.toString(jobs),
                        Long.toString(outs)};
                for (int i = 0; i < v.length; i++) {
                    s.text(L + cx[i], y, v[i], 7, i == 9 && outs > 0 ? Theme.ACCENT : Theme.INK, "start", 400);
                }
                shown++;
            }
        }
        legend(s, BOTTOM - 6, new String[][]{{"c", Theme.CLASSICAL, "Classical cloud"},
                {"c", Theme.NETWORK, "Quantum network"}, {"c", Theme.QKD, "QKD link"},
                {"c", Theme.QUANTUM, "Quantum cloud"}});
        return s;
    }

    static double classicalHeight(RunRecord r, double w) {
        double h = 46;
        for (RunRecord.Dc dc : r.datacenters()) {
            h += dcCardHeight(r, dc, w) + 8;
        }
        return h;
    }

    static int perRow(double w) {
        return w > 300 ? 3 : 2;
    }

    static double hostHeight(RunRecord r, RunRecord.Dc dc) {
        int maxVms = 1;
        for (int h = 0; h < dc.hosts(); h++) {
            final int hh = h;
            maxVms = (int) Math.max(maxVms, r.vms().stream().filter(v -> v.datacenterId() == dc.id() && v.host() == hh)
                    .count());
        }
        return 22 + Math.min(maxVms, 5) * 11;
    }

    static double dcCardHeight(RunRecord r, RunRecord.Dc dc, double w) {
        int shown = Math.min(dc.hosts(), 6);
        int rows = (shown + perRow(w) - 1) / perRow(w);
        return 32 + rows * (hostHeight(r, dc) + 6);
    }

    static double quantumHeight(RunRecord r) {
        return 46 + r.qdatacenters().size() * 38 + r.qnodes().size() * 36;
    }

    static double networkHeight(RunRecord r, double w) {
        Scenario.Network n = r.scenario().network();
        double h = 46;
        if (n != null && !n.nodes().isEmpty()) {
            h += 170 + 12 * r.requests().size();
        }
        return h + 62 * r.qkd().size();
    }

    static void zoneHeader(Svg s, double x, double y, double w, double h, String color, String icon, String title,
                           String sub) {
        s.rect(x, y, w, h, 10, Theme.tint(color, 0.045), Theme.tint(color, 0.45), 1);
        s.iconTile(icon, x + 10, y + 8, 22, color);
        s.text(x + 40, y + 19, title, 10, Theme.INK, "start", 600);
        s.text(x + 40, y + 29, sub, 6.8, Theme.MUTED, "start", 400);
    }

    static void classicalZone(Svg s, RunRecord r, double x, double y, double w, double h) {
        zoneHeader(s, x, y, w, h, Theme.CLASSICAL, "cloud", "Classical cloud",
                r.datacenters().size() + " datacenter(s) · " + r.vms().size() + " VMs · " + r.cloudlets().size()
                        + " cloudlets");
        Map<Integer, Integer> jobsPerVm = new HashMap<>();
        for (RunRecord.Job j : r.cloudlets()) {
            jobsPerVm.merge(j.resource(), 1, Integer::sum);
        }
        double cy = y + 42;
        double avail = y + h - 6;
        for (RunRecord.Dc dc : r.datacenters()) {
            double cardH = dcCardHeight(r, dc, w);
            if (cy + cardH > avail) {
                s.text(x + 12, cy + 10, "… more datacenters in results.csv", 7, Theme.SOFT, "start", 400);
                break;
            }
            int shown = Math.min(dc.hosts(), 6);
            int per = perRow(w);
            double hostW = (w - 28 - (per - 1) * 6) / per;
            double hostH = hostHeight(r, dc);
            s.rect(x + 8, cy, w - 16, cardH, 7, Theme.PAPER, Theme.tint(Theme.CLASSICAL, 0.4), 0.8);
            s.icon("data-center", x + 16, cy + 8, 14, Theme.CLASSICAL);
            s.text(x + 35, cy + 15, dc.name(), 8.5, Theme.INK, "start", 600);
            s.text(x + 35, cy + 24, dc.hosts() + " hosts × " + dc.pesPerHost() + " PEs × " + dc.mipsPerPe()
                    + " MIPS · space-shared VMs", 6.3, Theme.MUTED, "start", 400);
            for (int hIdx = 0; hIdx < shown; hIdx++) {
                double hx = x + 14 + (hIdx % per) * (hostW + 6);
                double hy = cy + 32 + (hIdx / per) * (hostH + 6);
                s.rect(hx, hy, hostW, hostH, 5, Theme.tint(Theme.CLASSICAL, 0.07), Theme.tint(Theme.CLASSICAL, 0.3),
                        0.6);
                s.icon("bare-metal-server", hx + 5, hy + 5, 11, Theme.CLASSICAL);
                s.text(hx + 19, hy + 13, "Host " + hIdx, 6.8, Theme.INK, "start", 600);
                s.text(hx + hostW - 5, hy + 13, dc.pesPerHost() + " PE", 5.8, Theme.SOFT, "end", 400);
                int k = 0;
                for (RunRecord.VmRun vm : r.vms()) {
                    if (vm.datacenterId() != dc.id() || vm.host() != hIdx) {
                        continue;
                    }
                    if (k == 5) {
                        s.text(hx + 6, hy + 19 + k * 11 + 6, "…", 6, Theme.SOFT, "start", 400);
                        break;
                    }
                    double vy = hy + 19 + k * 11;
                    s.rect(hx + 5, vy, hostW - 10, 9.5, 2.5, Theme.PAPER, Theme.tint(Theme.CLASSICAL, 0.7), 0.6);
                    s.icon("virtual-machine", hx + 7, vy + 1.5, 6.5, Theme.CLASSICAL);
                    s.text(hx + 16, vy + 7, "VM" + vm.id() + " · " + vm.mips() + " MIPS", 5.6, Theme.INK, "start", 400);
                    s.text(hx + hostW - 8, vy + 7, jobsPerVm.getOrDefault(vm.id(), 0) + " cloudlets", 5.4,
                            Theme.MUTED, "end", 400);
                    k++;
                }
            }
            if (dc.hosts() > shown) {
                s.text(x + w - 14, cy + 15, "+" + (dc.hosts() - shown) + " hosts", 6.5, Theme.SOFT, "end", 400);
            }
            cy += cardH + 8;
        }
        long unplaced = r.vms().stream().filter(v -> v.host() < 0).count();
        if (unplaced > 0 && cy + 12 < avail) {
            s.text(x + 12, cy + 8, unplaced + " VM(s) ran no cloudlet", 6.5, Theme.SOFT, "start", 400);
        }
    }

    static void quantumZone(Svg s, RunRecord r, double x, double y, double w, double h) {
        zoneHeader(s, x, y, w, h, Theme.QUANTUM, "quantum-computer", "Quantum cloud",
                r.qdatacenters().size() + " datacenter(s) · " + r.qnodes().size() + " QNodes · " + r.qtasks().size()
                        + " QTasks");
        Map<Integer, Integer> jobs = new HashMap<>();
        for (RunRecord.Job j : r.qtasks()) {
            jobs.merge(j.resource(), 1, Integer::sum);
        }
        Map<Integer, Integer> outages = new HashMap<>();
        for (RunRecord.Outage o : r.outages()) {
            outages.merge(o.qnodeId(), 1, Integer::sum);
        }
        Scenario.Quantum sq = r.scenario().quantum();
        String placement = "lottery placement weighted by QV and CLOPS";
        if (sq != null && sq.faultTolerant()) {
            Scenario.Faults f = sq.faults();
            placement = f == null ? "FT broker · surface-code plans"
                    : "FT broker · " + f.selection().replace('_', ' ') + " · " + f.recovery()
                    + (f.model().equals("none") ? "" : " · MTBF " + fmtTime(f.mtbfSeconds()) + ", MTTR "
                    + fmtTime(f.mttrSeconds()));
        }
        double cy = y + 42;
        double avail = y + h - 6;
        // QNode tiles shrink (from 44 down to 30 pt) so that every QNode fits when the zone allows it
        double tileH = Math.max(30, Math.min(44, (h - 48 - r.qdatacenters().size() * 40.0)
                / Math.max(1, r.qnodes().size())));
        double inner = tileH - 6;
        for (RunRecord.QDc dc : r.qdatacenters()) {
            List<RunRecord.QNodeRun> nodes = r.qnodes().stream().filter(n -> n.datacenterId() == dc.id()).toList();
            int shown = (int) Math.max(0, Math.min(nodes.size(), Math.floor((avail - cy - 32) / tileH)));
            if (shown == 0) {
                s.text(x + 12, cy + 10, "… more datacenters in results.csv", 7, Theme.SOFT, "start", 400);
                break;
            }
            double cardH = 32 + shown * tileH;
            s.rect(x + 8, cy, w - 16, cardH, 7, Theme.PAPER, Theme.tint(Theme.QUANTUM, 0.4), 0.8);
            s.icon("chip", x + 16, cy + 8, 14, Theme.QUANTUM);
            s.text(x + 35, cy + 15, dc.name(), 8.5, Theme.INK, "start", 600);
            s.text(x + 35, cy + 24, clip(nodes.size() + " QNode(s) · " + placement, (int) ((w - 50) / 3.3)), 6.3,
                    Theme.MUTED, "start", 400);
            for (int i = 0; i < shown; i++) {
                RunRecord.QNodeRun n = nodes.get(i);
                double ny = cy + 32 + i * tileH;
                double k = inner / 38;
                s.rect(x + 14, ny, w - 28, inner, 5, Theme.tint(Theme.QUANTUM, 0.07), Theme.tint(Theme.QUANTUM, 0.3), 0.6);
                s.iconTile(n.twin() ? "cloud-satellite" : "quantum-qpu", x + 19, ny + 6 * k, 26 * k, Theme.QUANTUM);
                double tx = x + 25 + 26 * k;
                s.text(tx, ny + 14 * k, n.name(), 8, Theme.INK, "start", 600);
                s.text(tx, ny + 24 * k, n.qubits() + " qubits · QV " + n.quantumVolume() + " · "
                        + Axis.label(n.clops() >= 100 ? Math.round(n.clops()) : n.clops()) + " CLOPS", 6.4,
                        Theme.MUTED, "start", 400);
                String kind = n.twin() ? "QPUTwin twin " + n.backend() : n.calibrated() ? "calibrated device"
                        : "generic QPU";
                int down = outages.getOrDefault(n.id(), 0);
                s.text(tx, ny + 33 * k, kind + " · " + jobs.getOrDefault(n.id(), 0) + " QTasks run"
                        + (down > 0 ? " · " + down + " outage" + (down > 1 ? "s" : "") : ""), 6, down > 0
                        ? Theme.ACCENT : Theme.SOFT, "start", 400);
                couplingMap(s, n, x + w - 72, ny + 4 * k, 52, 30 * k, Theme.QUANTUM, 1.4);
            }
            if (nodes.size() > shown) {
                s.text(x + w - 14, cy + 15, "+" + (nodes.size() - shown) + " QNodes", 6.5, Theme.SOFT, "end", 400);
            }
            cy += cardH + 8;
        }
    }

    /** Draws a QNode's coupling map with a deterministic force layout. */
    static void couplingMap(Svg s, RunRecord.QNodeRun n, double x, double y, double w, double h, String color,
                            double radius) {
        int q = Math.min(n.qubits(), 40);
        if (q == 0) {
            return;
        }
        double[][] pos = forceLayout(q, n.couplings(), w, h);
        for (int[] e : n.couplings()) {
            if (e[0] < q && e[1] < q) {
                s.line(x + pos[e[0]][0], y + pos[e[0]][1], x + pos[e[1]][0], y + pos[e[1]][1],
                        Theme.tint(color, 0.55), 0.7, null);
            }
        }
        for (int i = 0; i < q; i++) {
            s.circle(x + pos[i][0], y + pos[i][1], radius, Theme.PAPER, color, 0.7);
        }
    }

    static double[][] forceLayout(int n, List<int[]> edges, double w, double h) {
        double[][] p = new double[n][2];
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            p[i][0] = 0.5 + 0.4 * Math.cos(t);
            p[i][1] = 0.5 + 0.4 * Math.sin(t);
        }
        double k = Math.sqrt(1.0 / n);
        double temp = 0.1;
        for (int it = 0; it < 300; it++) {
            double[][] d = new double[n][2];
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    double dx = p[i][0] - p[j][0];
                    double dy = p[i][1] - p[j][1];
                    double dist = Math.max(1e-4, Math.hypot(dx, dy));
                    double f = k * k / dist;
                    d[i][0] += dx / dist * f;
                    d[i][1] += dy / dist * f;
                    d[j][0] -= dx / dist * f;
                    d[j][1] -= dy / dist * f;
                }
            }
            for (int[] e : edges) {
                if (e[0] >= n || e[1] >= n) {
                    continue;
                }
                double dx = p[e[0]][0] - p[e[1]][0];
                double dy = p[e[0]][1] - p[e[1]][1];
                double dist = Math.max(1e-4, Math.hypot(dx, dy));
                double f = dist * dist / k;
                d[e[0]][0] -= dx / dist * f;
                d[e[0]][1] -= dy / dist * f;
                d[e[1]][0] += dx / dist * f;
                d[e[1]][1] += dy / dist * f;
            }
            for (int i = 0; i < n; i++) {
                double len = Math.max(1e-9, Math.hypot(d[i][0], d[i][1]));
                p[i][0] += d[i][0] / len * Math.min(len, temp);
                p[i][1] += d[i][1] / len * Math.min(len, temp);
            }
            temp *= 0.985;
        }
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] v : p) {
            minX = Math.min(minX, v[0]);
            maxX = Math.max(maxX, v[0]);
            minY = Math.min(minY, v[1]);
            maxY = Math.max(maxY, v[1]);
        }
        double sx = (w - 4) / Math.max(1e-9, maxX - minX);
        double sy = (h - 4) / Math.max(1e-9, maxY - minY);
        double sc = Math.min(sx, sy);
        double ox = (w - (maxX - minX) * sc) / 2;
        double oy = (h - (maxY - minY) * sc) / 2;
        for (double[] v : p) {
            v[0] = ox + (v[0] - minX) * sc;
            v[1] = oy + (v[1] - minY) * sc;
        }
        return p;
    }

    static void networkZone(Svg s, RunRecord r, double x, double y, double w, double h) {
        Scenario.Network n = r.scenario().network();
        zoneHeader(s, x, y, w, h, Theme.NETWORK, "network-3", "Quantum network" + (r.qkd().isEmpty() ? "" : " & QKD"),
                (n == null ? 0 : n.nodes().size()) + " nodes · " + (n == null ? 0 : n.links().size()) + " fibre links · "
                        + r.requests().size() + " requests · " + r.qkd().size() + " QKD link(s)");
        double qy = y + 42;
        if (n != null && !n.nodes().isEmpty()) {
            double gh = 150;
            Map<String, double[]> pos = layout(n, x + 34, y + 62, w - 68, gh - 40);
            for (Scenario.Link l : n.links()) {
                double[] a = pos.get(l.a());
                double[] b = pos.get(l.b());
                s.line(a[0], a[1], b[0], b[1], Theme.tint(Theme.NETWORK, 0.35), 2.4, null);
            }
            // each request along its route, offset so overlapping routes stay visible
            int m = r.requests().size();
            for (int k = 0; k < m; k++) {
                RunRecord.RequestRun q = r.requests().get(k);
                String c = ROUTE_COLORS[k % ROUTE_COLORS.length];
                double off = (k - (m - 1) / 2.0) * 4.2;
                StringBuilder d = new StringBuilder();
                List<String> route = q.route().isEmpty() ? List.of(q.from(), q.to()) : q.route();
                for (int i = 0; i + 1 < route.size(); i++) {
                    double[] a = pos.get(route.get(i));
                    double[] b = pos.get(route.get(i + 1));
                    if (a == null || b == null) {
                        continue;
                    }
                    double dx = b[0] - a[0];
                    double dy = b[1] - a[1];
                    double len = Math.max(1e-9, Math.hypot(dx, dy));
                    double nx = -dy / len * off;
                    double ny = dx / len * off;
                    d.append(i == 0 ? "M" : " L").append(Svg.f(a[0] + nx)).append(',').append(Svg.f(a[1] + ny));
                    d.append(" L").append(Svg.f(b[0] + nx)).append(',').append(Svg.f(b[1] + ny));
                }
                s.path(d.toString(), "none", c, 1.8, null);
            }
            for (Scenario.Link l : n.links()) {
                double[] a = pos.get(l.a());
                double[] b = pos.get(l.b());
                double mx = (a[0] + b[0]) / 2;
                double my = (a[1] + b[1]) / 2;
                String lbl = Axis.label(l.km()) + " km";
                double lw = Theme.textWidth(lbl, 6, false) + 6;
                s.rect(mx - lw / 2, my - 5, lw, 10, 2.5, Theme.PAPER, Theme.tint(Theme.NETWORK, 0.5), 0.5);
                s.text(mx, my + 2.2, lbl, 6, Theme.MUTED, "middle", 400);
            }
            for (Scenario.NetNode v : n.nodes()) {
                double[] c = pos.get(v.name());
                s.circle(c[0], c[1], 11, Theme.PAPER, Theme.NETWORK, 1.4);
                s.icon("router", c[0] - 7, c[1] - 7, 14, Theme.NETWORK);
                s.text(c[0], c[1] + 21, v.name(), 7, Theme.INK, "middle", 600);
                s.text(c[0], c[1] + 29, "T₂ " + Axis.label(v.coherenceSeconds()) + " s", 5.8, Theme.SOFT, "middle", 400);
            }
            double ly = y + 42 + gh + 8;
            for (int k = 0; k < m; k++) {
                RunRecord.RequestRun q = r.requests().get(k);
                s.line(x + 14, ly - 2.5, x + 28, ly - 2.5, ROUTE_COLORS[k % ROUTE_COLORS.length], 1.6, null);
                s.text(x + 32, ly, q.from() + " → " + q.to() + " · " + q.delivered().size() + "/" + q.pairsRequested()
                        + " pairs · mean F " + (q.delivered().isEmpty() ? "–"
                        : String.format(Locale.ROOT, "%.3f", q.meanFidelity())) + " (min " + String.format(Locale.ROOT,
                        "%.2f", q.minFidelity()) + ")", 6.3, Theme.INK, "start", 400);
                ly += 12;
            }
            qy = ly + 2;
        }
        for (RunRecord.QkdRun q : r.qkd()) {
            if (qy + 56 > y + h - 4) {
                s.text(x + 12, qy + 8, "… more QKD links in results.csv", 7, Theme.SOFT, "start", 400);
                break;
            }
            s.rect(x + 8, qy, w - 16, 56, 7, Theme.PAPER, Theme.tint(Theme.QKD, 0.5), 0.8);
            double ax = x + 18;
            double bx = x + w - 40;
            double ly = qy + 29;
            s.iconTile("laptop", ax, ly - 11, 22, Theme.QKD);
            s.iconTile("laptop", bx, ly - 11, 22, Theme.QKD);
            s.text(ax + 11, ly + 18, "Alice", 6, Theme.MUTED, "middle", 400);
            s.text(bx + 11, ly + 18, "Bob", 6, Theme.MUTED, "middle", 400);
            s.line(ax + 24, ly, bx - 2, ly, Theme.QKD, 1.6, null);
            int photons = (int) Math.max(3, (bx - ax - 60) / 24);
            for (int i = 0; i < photons; i++) {
                double px = ax + 36 + i * ((bx - ax - 56) / photons);
                s.path("M" + Svg.f(px - 4) + "," + Svg.f(ly) + " q2,-3 4,0 q2,3 4,0", "none", Theme.QKD, 0.8, null);
            }
            s.text(x + 16, qy + 13, q.name() + " · BB84 + decoy states · " + Axis.label(q.km()) + " km · "
                    + fmtBits(q.producedBits()) + " of key", 7, Theme.INK, "start", 600);
            if (q.attack() != null) {
                double ex = (ax + bx) / 2;
                s.line(ex, ly + 2, ex, ly + 6, Theme.ACCENT, 0.8, "2,1.5");
                s.rect(ex - 9, ly + 6, 18, 14, 3, Theme.tint(Theme.ACCENT, 0.12), Theme.ACCENT, 0.7);
                s.icon("view", ex - 6, ly + 7, 12, Theme.ACCENT);
                String win = Double.isFinite(q.attack().until())
                        ? Axis.label(q.attack().from()) + "–" + Axis.label(q.attack().until()) + " s"
                        : "from " + Axis.label(q.attack().from()) + " s";
                s.text(ex + 13, ly + 15.5, (q.attack().strategy().startsWith("photon") ? "photon-number splitting"
                        : "intercept-resend") + " · " + win, 6, Theme.ACCENT, "start", 400);
            } else {
                s.icon("password", (ax + bx) / 2 - 6, ly - 19, 12, Theme.QKD);
            }
            qy += 62;
        }
    }

    static final String[] ROUTE_COLORS = {Theme.ACCENT, "#7b3294", Theme.CLASSICAL, Theme.ORANGE, "#1b7837", Theme.INK};

    // ----------------------------------------------------------------------------------------------- technical band
    static List<String> technicalPanels(RunRecord r) {
        List<String> out = new ArrayList<>();
        if ((r.scenario().network() != null && !r.scenario().network().links().isEmpty()) || !r.qkd().isEmpty()) {
            out.add("budget");
        }
        if (!r.qnodes().isEmpty()) {
            out.add("coupling");
        }
        if (!r.datacenters().isEmpty()) {
            out.add("capacity");
        }
        return out;
    }

    static void drawTechnicalBand(Svg s, RunRecord r, double y0, double y1) {
        List<String> panels = technicalPanels(r);
        double gap = 14;
        double pw = (R - L - gap * (panels.size() - 1)) / panels.size();
        for (int i = 0; i < panels.size(); i++) {
            double x = L + i * (pw + gap);
            s.rect(x, y0, pw, y1 - y0, 8, Theme.PANEL, Theme.RULE, 0.8);
            switch (panels.get(i)) {
                case "budget" -> linkBudget(s, r, x, y0, pw, y1 - y0);
                case "coupling" -> couplingPanel(s, r, x, y0, pw, y1 - y0);
                default -> capacityPanel(s, r, x, y0, pw, y1 - y0);
            }
        }
    }

    static void linkBudget(Svg s, RunRecord r, double x, double y, double w, double h) {
        s.icon("wave-direction", x + 10, y + 8, 12, Theme.NETWORK);
        s.text(x + 27, y + 17, "Fibre link budget", 8, Theme.INK, "start", 600);
        s.text(x + w - 10, y + 17, "α = 0.2 dB/km · η_d = 0.9 · 1 MHz", 5.8, Theme.SOFT, "end", 400);
        String[] head = {"Link", "L (km)", "η = 10^(−αL/10)", "p / attempt", "E[T_gen]"};
        double[] cx = {x + 10, x + w * 0.36, x + w * 0.49, x + w * 0.70, x + w * 0.86};
        for (int i = 0; i < head.length; i++) {
            s.text(cx[i], y + 32, head[i], 6, Theme.MUTED, "start", 600);
        }
        List<String[]> rows = new ArrayList<>();
        if (r.scenario().network() != null) {
            for (Scenario.Link l : r.scenario().network().links()) {
                double eta = Math.pow(10, -0.2 * l.km() / 10);
                double pSucc = org.iquantum.qnet.EntanglementPhysics.linkSuccessProbability(l.km(), 0.2, 0.9);
                double t = org.iquantum.qnet.EntanglementPhysics.attemptTime(l.km(), 1e6) / pSucc;
                rows.add(new String[]{l.a() + " – " + l.b(), Axis.label(l.km()), sci(eta), sci(pSucc), fmtTime(t)});
            }
        }
        for (RunRecord.QkdRun q : r.qkd()) {
            double eta = Math.pow(10, -0.2 * q.km() / 10);
            rows.add(new String[]{q.name() + " (QKD)", Axis.label(q.km()), sci(eta),
                    sci(1 - Math.exp(-eta * 0.9 * 0.5)), "gain Q_μ"});
        }
        int fit = (int) Math.floor((h - 42) / 10.5);
        for (int k = 0; k < Math.min(fit, rows.size()); k++) {
            double yy = y + 44 + k * 10.5;
            for (int i = 0; i < head.length; i++) {
                s.text(cx[i], yy, clip(rows.get(k)[i], i == 0 ? 22 : 12), 6.2, Theme.INK, "start", 400);
            }
        }
        if (rows.size() > fit) {
            s.text(x + 10, y + h - 6, "+" + (rows.size() - fit) + " more links", 6, Theme.SOFT, "start", 400);
        }
    }

    static void couplingPanel(Svg s, RunRecord r, double x, double y, double w, double h) {
        s.icon("circuit-composer", x + 10, y + 8, 12, Theme.QUANTUM);
        s.text(x + 27, y + 17, "Qubit coupling maps", 8, Theme.INK, "start", 600);
        int n = (int) Math.min(r.qnodes().size(), Math.max(1, Math.floor((w - 16) / 78)));
        double cw = (w - 16) / n;
        for (int i = 0; i < n; i++) {
            RunRecord.QNodeRun q = r.qnodes().get(i);
            double cx = x + 8 + i * cw;
            couplingMap(s, q, cx + 6, y + 26, cw - 12, h - 52, Theme.QUANTUM, 2.1);
            s.text(cx + cw / 2, y + h - 16, q.name(), 6.6, Theme.INK, "middle", 600);
            s.text(cx + cw / 2, y + h - 7, q.qubits() + " q · " + q.couplings().size() + " couplers"
                    + (q.calibrated() ? " (device data)" : " (line, generic)"), 5.8, Theme.MUTED, "middle", 400);
        }
    }

    static void capacityPanel(Svg s, RunRecord r, double x, double y, double w, double h) {
        s.icon("dashboard", x + 10, y + 8, 12, Theme.CLASSICAL);
        s.text(x + 27, y + 17, "Datacenter capacity", 8, Theme.INK, "start", 600);
        String[] head = {"Datacenter", "Hosts", "PEs", "Total MIPS", "VMs"};
        double[] cx = {x + 10, x + w * 0.42, x + w * 0.56, x + w * 0.70, x + w * 0.88};
        for (int i = 0; i < head.length; i++) {
            s.text(cx[i], y + 32, head[i], 6, Theme.MUTED, "start", 600);
        }
        int k = 0;
        for (RunRecord.Dc dc : r.datacenters()) {
            if (44 + k * 10.5 > h - 8) {
                break;
            }
            long vms = r.vms().stream().filter(v -> v.datacenterId() == dc.id()).count();
            String[] row = {dc.name(), String.valueOf(dc.hosts()), String.valueOf(dc.hosts() * dc.pesPerHost()),
                    Axis.label((double) dc.hosts() * dc.pesPerHost() * dc.mipsPerPe()), String.valueOf(vms)};
            for (int i = 0; i < head.length; i++) {
                s.text(cx[i], y + 44 + k * 10.5, clip(row[i], i == 0 ? 20 : 10), 6.2, Theme.INK, "start", 400);
            }
            k++;
        }
    }

    static String sci(double v) {
        if (v >= 0.01) {
            return String.format(Locale.ROOT, "%.3f", v);
        }
        return String.format(Locale.ROOT, "%.2e", v);
    }

    /** Positions network nodes: a chain on a line, anything else on a circle. */
    static Map<String, double[]> layout(Scenario.Network n, double x, double y, double w, double h) {
        Map<String, double[]> pos = new LinkedHashMap<>();
        Map<String, List<String>> adj = new LinkedHashMap<>();
        for (Scenario.NetNode v : n.nodes()) {
            adj.put(v.name(), new ArrayList<>());
        }
        for (Scenario.Link l : n.links()) {
            adj.get(l.a()).add(l.b());
            adj.get(l.b()).add(l.a());
        }
        boolean chain = adj.values().stream().allMatch(a -> a.size() <= 2)
                && adj.values().stream().filter(a -> a.size() == 1).count() == 2 && n.links().size() == n.nodes().size() - 1;
        if (chain) {
            String start = adj.entrySet().stream().filter(e -> e.getValue().size() == 1).findFirst().orElseThrow().getKey();
            List<String> order = new ArrayList<>();
            String prev = null;
            String cur = start;
            while (cur != null) {
                order.add(cur);
                String next = null;
                for (String nb : adj.get(cur)) {
                    if (!nb.equals(prev)) {
                        next = nb;
                    }
                }
                prev = cur;
                cur = next;
            }
            for (int i = 0; i < order.size(); i++) {
                double px = order.size() == 1 ? x + w / 2 : x + i * w / (order.size() - 1);
                pos.put(order.get(i), new double[]{px, y + h / 2});
            }
        } else {
            int m = n.nodes().size();
            for (int i = 0; i < m; i++) {
                double t = -Math.PI / 2 + 2 * Math.PI * i / m;
                pos.put(n.nodes().get(i).name(), new double[]{x + w / 2 + w / 2 * Math.cos(t),
                        y + h / 2 + h / 2 * Math.sin(t)});
            }
        }
        return pos;
    }

    static void legend(Svg s, double y, String[][] items) {
        double x = L;
        for (String[] it : items) {
            switch (it[0]) {
                case "c" -> s.rect(x, y - 7, 12, 8, 2, Theme.tint(it[1], 0.2), it[1], 0.8);
                case "d" -> s.line(x, y - 3, x + 16, y - 3, it[1], 1, "4,2.5");
                default -> s.line(x, y - 3, x + 16, y - 3, it[1], 1.4, null);
            }
            double tx = x + (it[0].equals("c") ? 16 : 20);
            s.text(tx, y, it[2], 7, Theme.MUTED, "start", 400);
            x = tx + Theme.textWidth(it[2], 7, false) + 18;
        }
    }

    // ----------------------------------------------------------------------------------------------- timeline
    record Row(String label, String group, String color, List<double[]> spans, List<Double> ticks, String tickColor) { }

    static List<Row> rows(RunRecord r) {
        List<Row> rows = new ArrayList<>();
        Map<Integer, String> dcName = new HashMap<>();
        r.datacenters().forEach(d -> dcName.put(d.id(), d.name()));
        for (RunRecord.VmRun vm : r.vms()) {
            List<double[]> spans = new ArrayList<>();
            for (RunRecord.Job j : r.cloudlets()) {
                if (j.resource() == vm.id()) {
                    spans.add(new double[]{j.start(), j.finish(), j.success() ? 1 : 0});
                }
            }
            rows.add(new Row("VM" + vm.id() + (vm.host() >= 0 ? " · host " + vm.host() : ""),
                    dcName.getOrDefault(vm.datacenterId(), "Classical"), Theme.CLASSICAL, spans, List.of(), null));
        }
        Map<Integer, String> qdcName = new HashMap<>();
        r.qdatacenters().forEach(d -> qdcName.put(d.id(), d.name()));
        for (RunRecord.QNodeRun n : r.qnodes()) {
            List<double[]> spans = new ArrayList<>();
            for (RunRecord.Outage o : r.outages()) {
                if (o.qnodeId() == n.id()) {
                    spans.add(new double[]{o.from(), Double.isNaN(o.to()) ? r.makespan() : Math.min(o.to(),
                            Math.max(r.makespan(), o.from())), -1});
                }
            }
            for (RunRecord.Job j : r.qtasks()) {
                if (j.resource() == n.id()) {
                    spans.add(new double[]{j.start(), j.finish(), j.success() ? 1 : 0});
                }
            }
            rows.add(new Row(n.name(), qdcName.getOrDefault(n.datacenterId(), "Quantum"), Theme.QUANTUM, spans,
                    List.of(), null));
        }
        for (RunRecord.RequestRun q : r.requests()) {
            rows.add(new Row(q.from() + " → " + q.to(), "Entanglement", Theme.NETWORK, List.of(),
                    q.delivered().stream().map(RunRecord.Pair::time).toList(), Theme.NETWORK));
        }
        for (RunRecord.QkdRun q : r.qkd()) {
            List<double[]> spans = new ArrayList<>();
            for (RunRecord.Block b : q.blocks()) {
                spans.add(new double[]{Math.max(0, b.time() - r.scenario().qkd().stream().filter(l -> l.name()
                        .equals(q.name())).findFirst().map(Scenario.QkdLink::blockSeconds).orElse(0.0)), b.time(),
                        b.aborted() ? 0 : 1});
            }
            rows.add(new Row(q.name(), "QKD", Theme.QKD, spans, List.of(), null));
        }
        return rows;
    }

    static Svg timeline(RunRecord r, Provenance p, int page, int pages) {
        Svg s = frame("Timeline of every job", "Cloudlets per VM, QTasks per QNode, delivered pairs per request and "
                + "QKD blocks per link (grey: failed or aborted" + (r.outages().isEmpty() ? ")"
                : "; red dashed: QNode down)"), r, p, page, pages);
        List<Row> rows = rows(r);
        int max = 34;
        int hidden = Math.max(0, rows.size() - max);
        if (hidden > 0) {
            rows = rows.subList(0, max);
        }
        double x0 = L + 150;
        double y0 = TOP;
        double y1 = BOTTOM - 24;
        double rowH = Math.min(26, (y1 - y0 - 8) / Math.max(1, rows.size()));
        Axis ax = new Axis(0, Math.max(r.makespan(), 1e-9), x0, R, 8);
        // stage bands: when each side was busy
        double bandBottom = y0 + rowH * rows.size();
        for (String[] st : stages(r)) {
            double a = ax.map(Double.parseDouble(st[1]));
            double b2 = Math.max(a + 1, ax.map(Double.parseDouble(st[2])));
            s.rect(a, y0 - 12, b2 - a, bandBottom - y0 + 12, 0, Theme.tint(st[3], 0.06), null, 0);
            s.rect(a, y0 - 12, b2 - a, 9, 0, Theme.tint(st[3], 0.25), null, 0);
            if (b2 - a > Theme.textWidth(st[0], 5.8, true) + 6) {
                s.text(a + 3, y0 - 5.5, st[0], 5.8, st[3], "start", 600);
            }
        }
        // grid
        for (double t : ax.ticks) {
            double px = ax.map(t);
            s.line(px, y0, px, y0 + rowH * rows.size(), Theme.RULE, 0.5, null);
            s.text(px, y0 + rowH * rows.size() + 11, Axis.label(t), 6.8, Theme.MUTED, "middle", 400);
        }
        s.text((x0 + R) / 2, y0 + rowH * rows.size() + 23, "simulated time (s)", 7.5, Theme.INK, "middle", 400);
        String group = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            double ry = y0 + i * rowH;
            if (i % 2 == 0) {
                s.rect(L, ry, R - L, rowH, 0, Theme.tint(Theme.INK, 0.025), null, 0);
            }
            if (!row.group().equals(group)) {
                group = row.group();
                s.line(L, ry, R, ry, Theme.tint(row.color(), 0.5), 0.8, null);
                s.text(L + 2, ry + rowH * 0.5 + 2.5, group, 6.3, row.color(), "start", 600);
            }
            s.text(x0 - 6, ry + rowH * 0.5 + 2.5, clip(row.label(), 26), 6.6, Theme.INK, "end", 400);
            for (double[] sp : row.spans()) {
                double a = ax.map(sp[0]);
                double b = Math.max(ax.map(sp[1]), a + 0.8);
                if (sp[2] < 0) {        // QNode outage
                    s.dashedRect(a, ry + 1, Math.max(1, Math.min(b, R) - a), rowH - 2, 0,
                            Theme.tint(Theme.ACCENT, 0.16), Theme.ACCENT, "2,1.5");
                    continue;
                }
                String c = sp[2] > 0 ? row.color() : Theme.FAIL;
                s.rect(a, ry + rowH * 0.2, b - a, rowH * 0.6, Math.min(2, rowH * 0.15), Theme.tint(c, 0.75), c, 0.4);
            }
            for (double t : row.ticks()) {
                double px = ax.map(t);
                s.line(px, ry + rowH * 0.18, px, ry + rowH * 0.82, row.tickColor(), 0.8, null);
            }
        }
        if (hidden > 0) {
            s.text(L, y0 + rowH * rows.size() + 34, hidden + " more resources not shown (see results.csv)", 6.8,
                    Theme.SOFT, "start", 400);
        }
        double ty = y0 + rowH * rows.size() + 48;
        if (BOTTOM - ty > 60) {
            resourceStats(s, r, ty, BOTTOM - 4);
        }
        return s;
    }

    /** Per-resource job statistics under the timeline. */
    static void resourceStats(Svg s, RunRecord r, double y, double y1) {
        s.eyebrow(L, y, "Per-resource statistics", Theme.MUTED);
        String[] head = {"Resource", "Kind", "Jobs", "Succeeded", "First start", "Last finish", "Mean duration",
                "Busy / makespan"};
        double[] cx = {L, L + 140, L + 210, L + 270, L + 350, L + 450, L + 550, L + 660};
        for (int i = 0; i < head.length; i++) {
            s.text(cx[i], y + 13, head[i], 6.8, Theme.MUTED, "start", 600);
        }
        s.line(L, y + 17, R, y + 17, Theme.RULE, 0.6, null);
        List<String[]> rows = new ArrayList<>();
        double span = Math.max(r.makespan(), 1e-12);
        for (RunRecord.VmRun vm : r.vms()) {
            rows.add(stat("VM" + vm.id(), "VM", r.cloudlets().stream().filter(j -> j.resource() == vm.id()).toList(), span));
        }
        for (RunRecord.QNodeRun q : r.qnodes()) {
            rows.add(stat(q.name(), "QNode", r.qtasks().stream().filter(j -> j.resource() == q.id()).toList(), span));
        }
        int fit = (int) Math.floor((y1 - y - 24) / 11);
        for (int k = 0; k < Math.min(fit, rows.size()); k++) {
            double yy = y + 28 + k * 11;
            for (int i = 0; i < head.length; i++) {
                s.text(cx[i], yy, rows.get(k)[i], 6.6, Theme.INK, "start", 400);
            }
        }
        if (rows.size() > fit) {
            s.text(L, y1, "+" + (rows.size() - fit) + " more in results.csv", 6.4, Theme.SOFT, "start", 400);
        }
    }

    static String[] stat(String name, String kind, List<RunRecord.Job> jobs, double span) {
        if (jobs.isEmpty()) {
            return new String[]{name, kind, "0", "–", "–", "–", "–", "0%"};
        }
        double busy = jobs.stream().mapToDouble(RunRecord.Job::duration).sum();
        return new String[]{name, kind, String.valueOf(jobs.size()),
                String.valueOf(jobs.stream().filter(RunRecord.Job::success).count()),
                fmtTime(jobs.stream().mapToDouble(RunRecord.Job::start).min().orElse(0)),
                fmtTime(jobs.stream().mapToDouble(RunRecord.Job::finish).max().orElse(0)),
                fmtTime(busy / jobs.size()), String.format(Locale.ROOT, "%.0f%%", 100 * busy / span)};
    }

    /** @return {label, first start, last finish, colour} of every side that ran something */
    static List<String[]> stages(RunRecord r) {
        List<String[]> out = new ArrayList<>();
        if (!r.cloudlets().isEmpty()) {
            out.add(new String[]{"classical", String.valueOf(r.cloudlets().stream().mapToDouble(RunRecord.Job::start)
                    .min().orElse(0)), String.valueOf(r.cloudlets().stream().mapToDouble(RunRecord.Job::finish).max()
                    .orElse(0)), Theme.CLASSICAL});
        }
        List<Double> pairs = r.requests().stream().flatMap(q -> q.delivered().stream()).map(RunRecord.Pair::time).toList();
        if (!pairs.isEmpty()) {
            double start = r.scenario().workflow() == Scenario.Workflow.PIPELINE && !r.cloudlets().isEmpty()
                    ? r.cloudlets().stream().mapToDouble(RunRecord.Job::finish).max().orElse(0) : 0;
            out.add(new String[]{"network", String.valueOf(start), String.valueOf(pairs.stream().mapToDouble(d -> d)
                    .max().orElse(0)), Theme.NETWORK});
        }
        if (!r.qtasks().isEmpty()) {
            out.add(new String[]{"quantum", String.valueOf(r.qtasks().stream().mapToDouble(RunRecord.Job::start).min()
                    .orElse(0)), String.valueOf(r.qtasks().stream().mapToDouble(RunRecord.Job::finish).max()
                    .orElse(0)), Theme.QUANTUM});
        }
        for (RunRecord.QkdRun q : r.qkd()) {
            if (!q.blocks().isEmpty()) {
                out.add(new String[]{"QKD " + q.name(), "0", String.valueOf(q.blocks().get(q.blocks().size() - 1)
                        .time()), Theme.QKD});
            }
        }
        return out;
    }

    // ----------------------------------------------------------------------------------------------- utilisation
    static Svg utilisation(RunRecord r, Provenance p, int page, int pages) {
        Svg s = frame("Utilisation and throughput", "Busy fraction of every resource over the makespan, and jobs "
                + "completed over time", r, p, page, pages);
        double span = Math.max(r.makespan(), 1e-9);
        List<String[]> res = new ArrayList<>();
        List<Double> util = new ArrayList<>();
        List<String> colors = new ArrayList<>();
        for (RunRecord.VmRun vm : r.vms()) {
            double busy = r.cloudlets().stream().filter(j -> j.resource() == vm.id()).mapToDouble(RunRecord.Job::duration).sum();
            long n = r.cloudlets().stream().filter(j -> j.resource() == vm.id()).count();
            res.add(new String[]{"VM" + vm.id(), "VM", String.valueOf(n), fmtTime(busy)});
            util.add(busy / span);
            colors.add(Theme.CLASSICAL);
        }
        for (RunRecord.QNodeRun q : r.qnodes()) {
            double busy = r.qtasks().stream().filter(j -> j.resource() == q.id()).mapToDouble(RunRecord.Job::duration).sum();
            long n = r.qtasks().stream().filter(j -> j.resource() == q.id()).count();
            res.add(new String[]{q.name(), "QNode", String.valueOf(n), fmtTime(busy)});
            util.add(busy / span);
            colors.add(Theme.QUANTUM);
        }
        // left: utilisation bars
        double lx = L + 92;
        double lw = 300;
        int shown = Math.min(res.size(), 24);
        double bh = Math.min(14, (BOTTOM - TOP - 40) / Math.max(1, shown));
        double umax = Math.max(1, util.stream().mapToDouble(Double::doubleValue).max().orElse(1));
        Axis ua = new Axis(0, umax, lx, lx + lw, 5);
        s.eyebrow(L, TOP + 2, "Busy time / makespan", Theme.MUTED);
        double by = TOP + 12;
        for (double t : ua.ticks) {
            s.line(ua.map(t), by, ua.map(t), by + shown * bh, Theme.RULE, 0.5, null);
            s.text(ua.map(t), by + shown * bh + 10, String.format(Locale.ROOT, "%.0f%%", t * 100), 6.5, Theme.MUTED,
                    "middle", 400);
        }
        for (int i = 0; i < shown; i++) {
            double yy = by + i * bh;
            s.text(lx - 6, yy + bh * 0.62, clip(res.get(i)[0], 18), 6.6, Theme.INK, "end", 400);
            s.rect(lx, yy + bh * 0.18, Math.max(0.5, ua.map(util.get(i)) - lx), bh * 0.64, 1.5,
                    Theme.tint(colors.get(i), 0.75), colors.get(i), 0.5);
            s.text(ua.map(util.get(i)) + 4, yy + bh * 0.62, String.format(Locale.ROOT, "%.0f%%", util.get(i) * 100),
                    6.2, Theme.MUTED, "start", 400);
        }
        if (res.size() > shown) {
            s.text(L, by + shown * bh + 22, (res.size() - shown) + " more resources in results.csv", 6.5, Theme.SOFT,
                    "start", 400);
        }
        // right: cumulative completions
        double rx = L + 450;
        double rw = R - rx - 10;
        double ry0 = TOP + 12;
        double ry1 = TOP + 250;
        s.eyebrow(rx, TOP + 2, "Jobs completed over time", Theme.MUTED);
        List<double[]> cl = cumulative(r.cloudlets().stream().map(RunRecord.Job::finish).toList());
        List<double[]> qt = cumulative(r.qtasks().stream().map(RunRecord.Job::finish).toList());
        List<double[]> pr = cumulative(r.requests().stream().flatMap(q -> q.delivered().stream())
                .map(RunRecord.Pair::time).toList());
        double ymax = Math.max(1, Math.max(cl.isEmpty() ? 0 : cl.get(cl.size() - 1)[1],
                Math.max(qt.isEmpty() ? 0 : qt.get(qt.size() - 1)[1], pr.isEmpty() ? 0 : pr.get(pr.size() - 1)[1])));
        Axis xa = new Axis(0, span, rx, rx + rw, 6);
        Axis ya = new Axis(0, ymax, ry1, ry0, 5);
        axes(s, xa, ya, "simulated time (s)", "completed");
        step(s, cl, xa, ya, Theme.CLASSICAL, null);
        step(s, qt, xa, ya, Theme.QUANTUM, null);
        step(s, pr, xa, ya, Theme.NETWORK, "3,2");
        double lgx = rx + 6;
        for (String[] it : new String[][]{{Theme.CLASSICAL, "cloudlets"}, {Theme.QUANTUM, "QTasks"},
                {Theme.NETWORK, "entangled pairs"}}) {
            s.line(lgx, ry0 + 6, lgx + 14, ry0 + 6, it[0], 1.4, null);
            s.text(lgx + 18, ry0 + 8.5, it[1], 6.8, Theme.MUTED, "start", 400);
            lgx += 70;
        }
        // table of resources
        double ty = ry1 + 44;
        s.eyebrow(rx, ty - 6, "Resources", Theme.MUTED);
        String[] head = {"Resource", "Type", "Jobs", "Busy"};
        double[] cx = {rx, rx + 120, rx + 180, rx + 230};
        for (int i = 0; i < head.length; i++) {
            s.text(cx[i], ty + 6, head[i], 6.8, Theme.MUTED, "start", 600);
        }
        int lines = (int) Math.min(res.size(), Math.floor((BOTTOM - ty - 14) / 11));
        for (int k = 0; k < lines; k++) {
            double yy = ty + 18 + k * 11;
            for (int i = 0; i < head.length; i++) {
                s.text(cx[i], yy, clip(res.get(k)[i], 22), 6.6, Theme.INK, "start", 400);
            }
        }
        return s;
    }

    static List<double[]> cumulative(List<Double> times) {
        List<Double> t = new ArrayList<>(times);
        t.sort(Double::compare);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < t.size(); i++) {
            out.add(new double[]{t.get(i), i + 1});
        }
        return out;
    }

    static void axes(Svg s, Axis xa, Axis ya, String xl, String yl) {
        for (double t : ya.ticks) {
            s.line(xa.p0, ya.map(t), xa.p1, ya.map(t), Theme.RULE, 0.5, null);
            s.text(xa.p0 - 5, ya.map(t) + 2.3, Axis.label(t), 6.5, Theme.MUTED, "end", 400);
        }
        for (double t : xa.ticks) {
            s.line(xa.map(t), ya.p0, xa.map(t), ya.p0 + 3, Theme.MUTED, 0.6, null);
            s.text(xa.map(t), ya.p0 + 11, Axis.label(t), 6.5, Theme.MUTED, "middle", 400);
        }
        s.line(xa.p0, ya.p0, xa.p1, ya.p0, Theme.MUTED, 0.8, null);
        s.text((xa.p0 + xa.p1) / 2, ya.p0 + 23, xl, 7.2, Theme.INK, "middle", 400);
        s.raw("<text x=\"" + Svg.f(xa.p0 - 28) + "\" y=\"" + Svg.f((ya.p0 + ya.p1) / 2) + "\" font-size=\"7.2\" fill=\""
                + Theme.INK + "\" text-anchor=\"middle\" transform=\"rotate(-90 " + Svg.f(xa.p0 - 28) + " "
                + Svg.f((ya.p0 + ya.p1) / 2) + ")\">" + Svg.esc(yl) + "</text>");
    }

    static void step(Svg s, List<double[]> pts, Axis xa, Axis ya, String color, String dash) {
        if (pts.isEmpty()) {
            return;
        }
        StringBuilder d = new StringBuilder("M" + Svg.f(xa.map(0)) + "," + Svg.f(ya.map(0)));
        double prev = 0;
        for (double[] p : pts) {
            d.append(" L").append(Svg.f(xa.map(p[0]))).append(',').append(Svg.f(ya.map(prev)));
            d.append(" L").append(Svg.f(xa.map(p[0]))).append(',').append(Svg.f(ya.map(p[1])));
            prev = p[1];
        }
        s.path(d.toString(), "none", color, 1.4, dash);
    }

    // ----------------------------------------------------------------------------------------------- network
    static Svg network(RunRecord r, Provenance p, int page, int pages) {
        Svg s = frame("Entanglement distribution", "Pairs delivered over time and the fidelity of every delivered "
                + "pair (dashed: each request's minimum fidelity)", r, p, page, pages);
        double span = Math.max(r.makespan(), 1e-9);
        double cw = (R - L - 60) / 2;
        Axis xa = new Axis(0, span, L + 34, L + 34 + cw - 34, 6);
        int maxPairs = r.requests().stream().mapToInt(q -> Math.max(q.pairsRequested(), q.delivered().size())).max()
                .orElse(1);
        Axis ya = new Axis(0, maxPairs, TOP + 230, TOP + 14, 5);
        s.eyebrow(L, TOP + 2, "Pairs delivered", Theme.MUTED);
        axes(s, xa, ya, "simulated time (s)", "pairs");
        Axis xb = new Axis(0, span, L + cw + 94, R, 6);
        double fmin = r.requests().stream().flatMap(q -> q.delivered().stream()).mapToDouble(RunRecord.Pair::fidelity)
                .min().orElse(0.5);
        fmin = Math.min(fmin, r.requests().stream().mapToDouble(RunRecord.RequestRun::minFidelity).min().orElse(0.5));
        Axis yb = new Axis(Math.max(0.25, fmin - 0.02), 1.0, TOP + 230, TOP + 14, 5);
        s.eyebrow(L + cw + 60, TOP + 2, "Fidelity of delivered pairs", Theme.MUTED);
        axes(s, xb, yb, "simulated time (s)", "fidelity");
        for (int i = 0; i < r.requests().size(); i++) {
            RunRecord.RequestRun q = r.requests().get(i);
            String c = SERIES[i % SERIES.length];
            step(s, cumulative(q.delivered().stream().map(RunRecord.Pair::time).toList()), xa, ya, c, null);
            for (RunRecord.Pair pr : q.delivered()) {
                s.circle(xb.map(pr.time()), yb.map(pr.fidelity()), 1.8, Theme.tint(c, 0.6), c, 0.5);
            }
            if (q.minFidelity() >= yb.lo) {
                s.line(xb.p0, yb.map(q.minFidelity()), xb.p1, yb.map(q.minFidelity()), c, 0.7, "4,3");
            }
        }
        // table
        double ty = TOP + 272;
        s.eyebrow(L, ty - 6, "Requests", Theme.MUTED);
        String[] head = {"", "Request", "Route", "Delivered", "Rate (pairs/s)", "Mean F", "Min F", "Status"};
        double[] cx = {L, L + 14, L + 130, L + 400, L + 470, L + 550, L + 610, L + 670};
        for (int i = 0; i < head.length; i++) {
            s.text(cx[i], ty + 6, head[i], 6.8, Theme.MUTED, "start", 600);
        }
        int lines = (int) Math.min(r.requests().size(), Math.floor((BOTTOM - ty - 14) / 12));
        for (int k = 0; k < lines; k++) {
            RunRecord.RequestRun q = r.requests().get(k);
            double yy = ty + 19 + k * 12;
            double last = q.delivered().isEmpty() ? 0 : q.delivered().get(q.delivered().size() - 1).time();
            s.rect(cx[0], yy - 6, 8, 6, 1, SERIES[k % SERIES.length], null, 0);
            s.text(cx[1], yy, q.from() + " → " + q.to(), 6.6, Theme.INK, "start", 400);
            s.text(cx[2], yy, clip(String.join(" – ", q.route()), 60), 6.6, Theme.INK, "start", 400);
            s.text(cx[3], yy, q.delivered().size() + " / " + q.pairsRequested(), 6.6, Theme.INK, "start", 400);
            s.text(cx[4], yy, last > 0 ? Axis.label(q.delivered().size() / last) : "–", 6.6, Theme.INK, "start", 400);
            s.text(cx[5], yy, q.delivered().isEmpty() ? "–" : String.format(Locale.ROOT, "%.4f", q.meanFidelity()), 6.6,
                    Theme.INK, "start", 400);
            s.text(cx[6], yy, String.format(Locale.ROOT, "%.2f", q.minFidelity()), 6.6, Theme.INK, "start", 400);
            s.text(cx[7], yy, q.status().toLowerCase(Locale.ROOT), 6.6, Theme.INK, "start", 400);
        }
        return s;
    }

    // ----------------------------------------------------------------------------------------------- QKD
    static Svg qkd(RunRecord r, Provenance p, int page, int pages) {
        Svg s = frame("Quantum key distribution", "Secret key per BB84 block (bars, left) and QBER (points, right; "
                + "dashed: 11 % abort threshold); shaded: eavesdropper active", r, p, page, pages);
        int n = r.qkd().size();
        double ph = (BOTTOM - TOP - 10) / Math.max(1, n) - 18;
        for (int i = 0; i < n; i++) {
            RunRecord.QkdRun q = r.qkd().get(i);
            double top = TOP + 10 + i * (ph + 18);
            double bottom = top + ph - 22;
            double end = q.blocks().isEmpty() ? 1 : q.blocks().get(q.blocks().size() - 1).time();
            Axis xa = new Axis(0, end, L + 40, R - 40, 8);
            int kmax = q.blocks().stream().mapToInt(RunRecord.Block::keyBits).max().orElse(1);
            Axis ya = new Axis(0, Math.max(1, kmax), bottom, top + 12, 4);
            Axis qa = new Axis(0, 0.3, bottom, top + 12, 3);
            s.eyebrow(L, top + 4, q.name() + " · " + Axis.label(q.km()) + " km · " + fmtBits(q.producedBits()), Theme.QKD);
            if (q.attack() != null) {
                double a = xa.map(Math.min(end, q.attack().from()));
                double b = xa.map(Math.min(end, Double.isFinite(q.attack().until()) ? q.attack().until() : end));
                s.rect(a, top + 12, Math.max(0, b - a), bottom - top - 12, 0, Theme.tint(Theme.ACCENT, 0.08), null, 0);
                s.text((a + b) / 2, top + 20, "eavesdropper", 6.5, Theme.ACCENT, "middle", 400);
            }
            axes(s, xa, ya, "simulated time (s)", "key bits");
            double bw = Math.max(0.6, (xa.p1 - xa.p0) / Math.max(1, q.blocks().size()) * 0.7);
            StringBuilder qb = new StringBuilder();
            for (RunRecord.Block b : q.blocks()) {
                double px = xa.map(b.time());
                if (b.aborted()) {
                    s.line(px - 1.5, bottom - 1.5, px + 1.5, bottom + 1.5, Theme.FAIL, 0.6, null);
                    s.line(px - 1.5, bottom + 1.5, px + 1.5, bottom - 1.5, Theme.FAIL, 0.6, null);
                } else {
                    s.rect(px - bw / 2, ya.map(b.keyBits()), bw, bottom - ya.map(b.keyBits()), 0,
                            Theme.tint(Theme.QKD, 0.7), null, 0);
                }
                if (!Double.isNaN(b.qber())) {
                    qb.append("<circle cx=\"").append(Svg.f(px)).append("\" cy=\"")
                            .append(Svg.f(qa.map(Math.min(0.3, b.qber())))).append("\" r=\"1.3\" fill=\"")
                            .append(Theme.INK).append("\"/>");
                }
            }
            s.raw(qb.toString());
            s.line(xa.p0, qa.map(0.11), xa.p1, qa.map(0.11), Theme.INK, 0.6, "4,3");
            for (double t : qa.ticks) {
                s.text(xa.p1 + 5, qa.map(t) + 2.3, String.format(Locale.ROOT, "%.0f%%", t * 100), 6.5, Theme.MUTED,
                        "start", 400);
            }
        }
        return s;
    }

    // ----------------------------------------------------------------------------------------------- helpers
    static String fmtTime(double s) {
        if (s >= 3600) {
            return String.format(Locale.ROOT, "%.2f h", s / 3600);
        }
        if (s >= 1) {
            return String.format(Locale.ROOT, "%.3g s", s);
        }
        if (s >= 1e-3) {
            return String.format(Locale.ROOT, "%.3g ms", s * 1e3);
        }
        return String.format(Locale.ROOT, "%.3g µs", s * 1e6);
    }

    static String fmtBits(long b) {
        if (b >= 1_000_000) {
            return String.format(Locale.ROOT, "%.2f Mbit", b / 1e6);
        }
        if (b >= 1_000) {
            return String.format(Locale.ROOT, "%.1f kbit", b / 1e3);
        }
        return b + " bit";
    }

    static String clip(String s, int n) {
        return s.length() <= n ? s : s.substring(0, Math.max(1, n - 1)) + "…";
    }

    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (line.length() + word.length() + 1 > width && line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        return out;
    }
}
