/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The scenario builder's data: general settings, failure settings and one table per list of the scenario file, with
 * conversions to and from scenario YAML. Cells are kept as text; empty cells are left out of the file (the loader
 * then uses its default) and the loader validates everything else.
 */
final class ScenarioModel {

    /**
     * A table column.
     *
     * @param key   the key in the scenario file
     * @param label the column title
     * @param kind  {@code text}, {@code int}, {@code num}, {@code bool} or allowed values separated by {@code |}
     * @param def   the value a new row starts with (empty: none)
     */
    record Column(String key, String label, String kind, String def) {
        List<String> choices() {
            return kind.contains("|") ? List.of(kind.split("\\|")) : List.of();
        }
    }

    /** A list of the scenario file edited as a table. */
    record Table(String id, String title, String help, List<Column> columns) { }

    static final Table DATACENTERS = new Table("classical.datacenters", "Datacenters",
            "Classical datacenters of identical hosts.", List.of(
            new Column("name", "Name", "text", "Cloud-DC"), new Column("hosts", "Hosts", "int", "2"),
            new Column("pes_per_host", "PEs per host", "int", "4"), new Column("mips_per_pe", "MIPS per PE", "int", "2000"),
            new Column("ram_mb", "RAM (MB)", "int", "16384")));
    static final Table VMS = new Table("classical.vms", "VMs", "Groups of identical VMs.", List.of(
            new Column("count", "Count", "int", "4"), new Column("mips", "MIPS", "int", "2000"),
            new Column("pes", "PEs", "int", "1"), new Column("ram_mb", "RAM (MB)", "int", "4096")));
    static final Table CLOUDLETS = new Table("classical.cloudlets", "Cloudlets", "Groups of identical cloudlets.",
            List.of(new Column("count", "Count", "int", "8"), new Column("length_mi", "Length (MI)", "int", "40000"),
                    new Column("pes", "PEs", "int", "1")));
    static final Table QNODES = new Table("quantum.nodes", "QNodes",
            "Calibrated IBM devices (device: ibm_oslo, …), QPUTwin digital twins (device: ionq_forte, …; QTasks run on "
                    + "the twin) or generic QPUs (qubits, quantum volume, CLOPS).", List.of(
            new Column("datacenter", "Datacenter", "text", "Quantum-DC"), new Column("name", "Name", "text", ""),
            new Column("kind", "Kind", "ibm|twin|generic", "ibm"), new Column("device", "Device", "text", "ibm_oslo"),
            new Column("qubits", "Qubits", "int", ""), new Column("quantum_volume", "QV", "int", ""),
            new Column("clops", "CLOPS", "num", "")));
    static final Table QTASKS = new Table("quantum.qtasks", "QTasks",
            "Circuit QTasks (qubits × layers × shots), OpenQASM circuits (a .qasm file or the program; run as written "
                    + "on twins) or logical, error-corrected workloads.", List.of(
            new Column("count", "Count", "int", "10"), new Column("kind", "Kind", "circuit|qasm|logical", "circuit"),
            new Column("qubits", "Qubits", "int", "5"), new Column("layers", "Layers", "int", "50"),
            new Column("shots", "Shots", "int", "1024"), new Column("qasm", "QASM file or program", "text", ""),
            new Column("logical_qubits", "Logical qubits", "int", ""), new Column("depth", "Logical depth", "int", ""),
            new Column("t_gates", "T gates", "int", ""), new Column("target_error", "Target error", "num", "")));
    static final Table OUTAGES = new Table("quantum.faults.outages", "Scheduled outages",
            "QNodes that fail at a given time, for a given duration.", List.of(
            new Column("node", "QNode", "text", ""), new Column("at_s", "At (s)", "num", "60"),
            new Column("for_s", "For (s)", "num", "30")));
    static final Table NET_NODES = new Table("network.nodes", "Nodes", "Network nodes with a quantum memory.",
            List.of(new Column("name", "Name", "text", ""), new Column("coherence_s", "Coherence T2 (s)", "num", "1.0")));
    static final Table NET_LINKS = new Table("network.links", "Fibre links", "Links between two nodes.", List.of(
            new Column("a", "From", "text", ""), new Column("b", "To", "text", ""), new Column("km", "Length (km)", "num", "30")));
    static final Table NET_REQUESTS = new Table("network.requests", "Entanglement requests",
            "Pairs to deliver between two nodes, routed over the links.", List.of(
            new Column("from", "From", "text", ""), new Column("to", "To", "text", ""),
            new Column("pairs", "Pairs", "int", "10"), new Column("min_fidelity", "Min fidelity", "num", "0.8"),
            new Column("cutoff_s", "Cutoff (s)", "num", ""), new Column("purification", "Purification rounds", "int", "")));
    static final Table QKD = new Table("qkd", "QKD links", "BB84 links that produce key on the clock, optionally "
            + "attacked.", List.of(
            new Column("name", "Name", "text", "Lab-to-QPU"), new Column("km", "Length (km)", "num", "25"),
            new Column("pulses_per_block", "Pulses per block", "int", "200000"),
            new Column("block_s", "Block (s)", "num", "0.2"), new Column("horizon_s", "Horizon (s)", "num", "10"),
            new Column("eavesdropper", "Eavesdropper", "none|intercept_resend|photon_number_splitting", "none"),
            new Column("fraction", "Attacked fraction", "num", ""), new Column("from_s", "Attack from (s)", "num", ""),
            new Column("until_s", "Attack until (s)", "num", "")));
    static final Table EXPERIMENTS = new Table("experiments", "Experiments",
            "Stand-alone experiments. Parameters as key=value pairs separated by commas, for example "
                    + "km=50, eavesdropper=photon_number_splitting (the Lab lists every parameter).", List.of(
            new Column("type", "Type", String.join("|",
                    org.iquantum.report.ScenarioLoader.experimentParameters().keySet()), "bb84"),
            new Column("name", "Name", "text", ""), new Column("parameters", "Parameters", "text", "")));

    static final List<Table> TABLES = List.of(DATACENTERS, VMS, CLOUDLETS, QNODES, QTASKS, OUTAGES, NET_NODES,
            NET_LINKS, NET_REQUESTS, QKD, EXPERIMENTS);

    // general
    String name = "New scenario";
    String description = "";
    String seed = "42";
    String workflow = "independent";
    String placement = "all_datacenters";
    // failures
    boolean faults;
    final Map<String, String> fault = new LinkedHashMap<>();
    /** Rows of every table, by table id: column key to cell text. */
    final Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();

    ScenarioModel() {
        for (Table t : TABLES) {
            rows.put(t.id(), new ArrayList<>());
        }
        fault.put("model", "exponential");
        fault.put("mtbf_s", "3600");
        fault.put("mttr_s", "300");
        fault.put("weibull_shape", "1.5");
        fault.put("horizon_s", "10000000");
        fault.put("recovery", "checkpoint");
        fault.put("retries", "3");
        fault.put("selection", "least_loaded");
    }

    List<Map<String, String>> rows(Table t) {
        return rows.get(t.id());
    }

    static Map<String, String> newRow(Table t) {
        Map<String, String> r = new LinkedHashMap<>();
        for (Column c : t.columns()) {
            r.put(c.key(), c.def());
        }
        return r;
    }

    // ----------------------------------------------------------------------------------------- to YAML
    String toYaml() {
        StringBuilder b = new StringBuilder();
        b.append("name: ").append(scalar(name)).append('\n');
        if (!description.isBlank()) {
            b.append("description: ").append(scalar(description)).append('\n');
        }
        b.append("seed: ").append(value(seed, "int")).append('\n');
        b.append("workflow: ").append(workflow).append('\n');
        if (any(DATACENTERS, VMS, CLOUDLETS)) {
            b.append("\nclassical:\n");
            list(b, "datacenters", DATACENTERS);
            list(b, "vms", VMS);
            list(b, "cloudlets", CLOUDLETS);
        }
        if (any(NET_NODES, NET_LINKS, NET_REQUESTS)) {
            b.append("\nnetwork:\n");
            list(b, "nodes", NET_NODES);
            list(b, "links", NET_LINKS);
            list(b, "requests", NET_REQUESTS);
        }
        if (any(QNODES, QTASKS) || faults) {
            quantumYaml(b);
        }
        if (!rows(QKD).isEmpty()) {
            b.append("\nqkd:\n");
            for (Map<String, String> r : rows(QKD)) {
                Map<String, Object> l = new LinkedHashMap<>();
                for (String k : List.of("name", "km", "pulses_per_block", "block_s", "horizon_s")) {
                    put(l, k, r.get(k), column(QKD, k).kind());
                }
                String eve = r.getOrDefault("eavesdropper", "none");
                if (!blank(eve) && !eve.equals("none")) {
                    Map<String, Object> e = new LinkedHashMap<>();
                    e.put("strategy", eve);
                    put(e, "fraction", r.get("fraction"), "num");
                    put(e, "from_s", r.get("from_s"), "num");
                    put(e, "until_s", r.get("until_s"), "num");
                    l.put("eavesdropper", e);
                }
                b.append("  - ").append(flow(l)).append('\n');
            }
        }
        if (!rows(EXPERIMENTS).isEmpty()) {
            b.append("\nexperiments:\n");
            for (Map<String, String> r : rows(EXPERIMENTS)) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("type", blank(r.get("type")) ? "bb84" : r.get("type").trim());
                put(e, "name", r.get("name"), "text");
                e.putAll(parameters(r.get("parameters")));
                b.append("  - ").append(flow(e)).append('\n');
            }
        }
        return b.toString();
    }

    private void quantumYaml(StringBuilder b) {
        b.append("\nquantum:\n");
        if (!placement.equals("all_datacenters")) {
            b.append("  placement: ").append(placement).append('\n');
        }
        Map<String, List<Map<String, Object>>> dcs = new LinkedHashMap<>();
        for (Map<String, String> r : rows(QNODES)) {
            String dc = blank(r.get("datacenter")) ? "Quantum-DC" : r.get("datacenter").trim();
            Map<String, Object> node = new LinkedHashMap<>();
            put(node, "name", r.get("name"), "text");
            String kind = r.getOrDefault("kind", "generic");
            if (kind.equals("ibm") || kind.equals("twin")) {
                put(node, kind, r.get("device"), "text");
            } else {
                put(node, "qubits", r.get("qubits"), "int");
                put(node, "quantum_volume", r.get("quantum_volume"), "int");
                put(node, "clops", r.get("clops"), "num");
            }
            dcs.computeIfAbsent(dc, k -> new ArrayList<>()).add(node);
        }
        if (!dcs.isEmpty()) {
            b.append("  datacenters:\n");
            dcs.forEach((dc, nodes) -> {
                b.append("    - name: ").append(scalar(dc)).append('\n');
                b.append("      nodes:\n");
                for (Map<String, Object> n : nodes) {
                    b.append("        - ").append(flow(n)).append('\n');
                }
            });
        }
        if (!rows(QTASKS).isEmpty()) {
            b.append("  qtasks:\n");
            for (Map<String, String> r : rows(QTASKS)) {
                Map<String, Object> t = new LinkedHashMap<>();
                put(t, "count", r.get("count"), "int");
                String kind = r.getOrDefault("kind", "circuit");
                if (kind.equals("logical")) {
                    put(t, "shots", r.get("shots"), "int");
                    Map<String, Object> l = new LinkedHashMap<>();
                    put(l, "qubits", r.get("logical_qubits"), "int");
                    put(l, "depth", r.get("depth"), "int");
                    put(l, "t_gates", r.get("t_gates"), "int");
                    put(l, "target_error", r.get("target_error"), "num");
                    t.put("logical", l);
                } else {
                    put(t, "qubits", r.get("qubits"), "int");
                    put(t, "layers", r.get("layers"), "int");
                    put(t, "shots", r.get("shots"), "int");
                    if (kind.equals("qasm")) {
                        put(t, "qasm", r.get("qasm"), "text");
                    }
                }
                b.append("    - ").append(flow(t)).append('\n');
            }
        }
        if (faults) {
            b.append("  faults:\n");
            fault.forEach((k, v) -> {
                if (!blank(v)) {
                    b.append("    ").append(k).append(": ").append(value(v, kindOfFault(k))).append('\n');
                }
            });
            if (!rows(OUTAGES).isEmpty()) {
                b.append("    outages:\n");
                for (Map<String, String> r : rows(OUTAGES)) {
                    b.append("      - ").append(flow(typed(OUTAGES, r))).append('\n');
                }
            }
        }
    }

    private static String kindOfFault(String k) {
        return switch (k) {
            case "retries" -> "int";
            case "model", "recovery", "selection" -> "text";
            default -> "num";
        };
    }

    private boolean any(Table... ts) {
        for (Table t : ts) {
            if (!rows(t).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static Column column(Table t, String key) {
        return t.columns().stream().filter(c -> c.key().equals(key)).findFirst().orElseThrow();
    }

    private void list(StringBuilder b, String key, Table t) {
        if (rows(t).isEmpty()) {
            return;
        }
        b.append("  ").append(key).append(":\n");
        for (Map<String, String> r : rows(t)) {
            b.append("    - ").append(flow(typed(t, r))).append('\n');
        }
    }

    private static Map<String, Object> typed(Table t, Map<String, String> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Column c : t.columns()) {
            put(m, c.key(), r.get(c.key()), c.kind());
        }
        return m;
    }

    private static void put(Map<String, Object> m, String key, String cell, String kind) {
        if (blank(cell)) {
            return;
        }
        // text is kept as written (an OpenQASM program keeps its line breaks); numbers are trimmed
        m.put(key, typedValue(kind.equals("text") ? cell : cell.trim(), kind));
    }

    private static Object typedValue(String v, String kind) {
        try {
            return switch (kind) {
                case "int" -> v.matches("-?\\d+") ? (Object) Long.parseLong(v) : (Object) Double.parseDouble(v);
                case "num" -> Double.parseDouble(v);
                case "bool" -> Boolean.parseBoolean(v);
                default -> v;
            };
        } catch (NumberFormatException e) {
            return v;               // the loader reports it with its path
        }
    }

    private static String value(String v, String kind) {
        Object o = typedValue(v.trim(), kind);
        return o instanceof String s ? scalar(s) : numberText(o);
    }

    private static String numberText(Object o) {
        if (o instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString(d.longValue());
        }
        return String.valueOf(o);
    }

    /** key=value pairs separated by commas (commas inside [...] belong to a list). */
    static Map<String, Object> parameters(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (blank(text)) {
            return out;
        }
        List<String> parts = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch == '[') {
                depth++;
            } else if (ch == ']') {
                depth--;
            }
            if ((ch == ',' || ch == ';') && depth == 0) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        parts.add(cur.toString());
        Yaml y = yaml();
        for (String p : parts) {
            int eq = p.indexOf('=');
            if (eq <= 0) {
                if (!p.isBlank()) {
                    out.put(p.trim(), null);
                }
                continue;
            }
            String k = p.substring(0, eq).trim();
            String v = p.substring(eq + 1).trim();
            Object o;
            try {
                o = y.load(v);
            } catch (RuntimeException e) {
                o = v;
            }
            out.put(k, o);
        }
        return out;
    }

    private static String flow(Map<String, Object> m) {
        DumperOptions o = new DumperOptions();
        o.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        o.setWidth(Integer.MAX_VALUE);
        o.setSplitLines(false);
        return new Yaml(o).dump(m).strip();
    }

    private static String scalar(String s) {
        DumperOptions o = new DumperOptions();
        o.setWidth(Integer.MAX_VALUE);
        o.setSplitLines(false);
        return new Yaml(o).dump(s).strip();
    }

    private static Yaml yaml() {
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }

    static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    // ----------------------------------------------------------------------------------------- from YAML
    /**
     * @param text scenario YAML or JSON
     * @return the builder's view of it
     * @throws IllegalArgumentException if the text is not a mapping
     */
    static ScenarioModel fromYaml(String text) {
        Object root = yaml().load(text);
        if (!(root instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("a scenario must be a mapping of keys to values");
        }
        ScenarioModel s = new ScenarioModel();
        s.name = str(m.get("name"), "New scenario");
        s.description = str(m.get("description"), "").strip();
        s.seed = str(m.get("seed"), "42");
        s.workflow = str(m.get("workflow"), "independent").toLowerCase(Locale.ROOT);
        Map<String, Object> c = map(m.get("classical"));
        rowsFrom(s, DATACENTERS, c.get("datacenters"));
        rowsFrom(s, VMS, c.get("vms"));
        rowsFrom(s, CLOUDLETS, c.get("cloudlets"));
        Map<String, Object> n = map(m.get("network"));
        rowsFrom(s, NET_NODES, n.get("nodes"));
        rowsFrom(s, NET_LINKS, n.get("links"));
        rowsFrom(s, NET_REQUESTS, n.get("requests"));
        Map<String, Object> q = map(m.get("quantum"));
        s.placement = str(q.get("placement"), "all_datacenters");
        for (Object d : list(q.get("datacenters"))) {
            Map<String, Object> dc = map(d);
            for (Object o : list(dc.get("nodes"))) {
                Map<String, Object> node = map(o);
                Map<String, String> r = emptyRow(QNODES);
                r.put("datacenter", str(dc.get("name"), ""));
                r.put("name", str(node.get("name"), ""));
                if (node.containsKey("ibm")) {
                    r.put("kind", "ibm");
                    r.put("device", str(node.get("ibm"), ""));
                } else if (node.containsKey("twin")) {
                    r.put("kind", "twin");
                    r.put("device", str(node.get("twin"), ""));
                } else {
                    r.put("kind", "generic");
                    r.put("qubits", str(node.get("qubits"), ""));
                    r.put("quantum_volume", str(node.get("quantum_volume"), ""));
                    r.put("clops", str(node.get("clops"), ""));
                }
                s.rows(QNODES).add(r);
            }
        }
        for (Object o : list(q.get("qtasks"))) {
            Map<String, Object> t = map(o);
            Map<String, String> r = emptyRow(QTASKS);
            r.put("count", str(t.get("count"), ""));
            r.put("shots", str(t.get("shots"), ""));
            if (t.containsKey("logical")) {
                Map<String, Object> l = map(t.get("logical"));
                r.put("kind", "logical");
                r.put("logical_qubits", str(l.get("qubits"), ""));
                r.put("depth", str(l.get("depth"), ""));
                r.put("t_gates", str(l.get("t_gates"), ""));
                r.put("target_error", str(l.get("target_error"), ""));
            } else {
                r.put("kind", t.containsKey("qasm") ? "qasm" : "circuit");
                r.put("qubits", str(t.get("qubits"), ""));
                r.put("layers", str(t.get("layers"), ""));
                r.put("qasm", str(t.get("qasm"), ""));
            }
            s.rows(QTASKS).add(r);
        }
        if (q.containsKey("faults")) {
            Map<String, Object> f = map(q.get("faults"));
            s.faults = true;
            for (String k : new ArrayList<>(s.fault.keySet())) {
                if (f.containsKey(k)) {
                    s.fault.put(k, str(f.get(k), ""));
                }
            }
            rowsFrom(s, OUTAGES, f.get("outages"));
        }
        for (Object o : list(m.get("qkd"))) {
            Map<String, Object> l = map(o);
            Map<String, String> r = emptyRow(QKD);
            for (String k : List.of("name", "km", "pulses_per_block", "block_s", "horizon_s")) {
                r.put(k, str(l.get(k), ""));
            }
            Map<String, Object> e = map(l.get("eavesdropper"));
            r.put("eavesdropper", e.isEmpty() ? "none" : str(e.get("strategy"), "intercept_resend"));
            r.put("fraction", str(e.get("fraction"), ""));
            r.put("from_s", str(e.get("from_s"), ""));
            r.put("until_s", str(e.get("until_s"), ""));
            s.rows(QKD).add(r);
        }
        for (Object o : list(m.get("experiments"))) {
            Map<String, Object> e = new LinkedHashMap<>(map(o));
            Map<String, String> r = new LinkedHashMap<>();
            r.put("type", str(e.remove("type"), "bb84"));
            r.put("name", str(e.remove("name"), ""));
            List<String> ps = new ArrayList<>();
            e.forEach((k, v) -> ps.add(k + "=" + str(v, "")));
            r.put("parameters", String.join(", ", ps));
            s.rows(EXPERIMENTS).add(r);
        }
        return s;
    }

    private static Map<String, String> emptyRow(Table t) {
        Map<String, String> r = new LinkedHashMap<>();
        for (Column c : t.columns()) {
            r.put(c.key(), "");
        }
        return r;
    }

    private static void rowsFrom(ScenarioModel s, Table t, Object list) {
        for (Object o : list(list)) {
            Map<String, Object> m = map(o);
            Map<String, String> r = new LinkedHashMap<>();
            for (Column c : t.columns()) {
                r.put(c.key(), str(m.get(c.key()), ""));
            }
            s.rows(t).add(r);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static String str(Object o, String def) {
        if (o == null) {
            return def;
        }
        if (o instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString(d.longValue());
        }
        return String.valueOf(o);
    }
}
