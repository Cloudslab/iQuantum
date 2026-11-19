/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.iquantum.qputwin.QPUTwinService;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads a {@link Scenario} from YAML or JSON (JSON is valid YAML). Unknown keys are errors, so a typo never passes
 * silently; every error names the path of the offending entry.
 */
public final class ScenarioLoader {

    private ScenarioLoader() {
    }

    /**
     * @param file a {@code .yaml}, {@code .yml} or {@code .json} file
     * @return the scenario
     * @throws IOException              if the file cannot be read
     * @throws IllegalArgumentException if the scenario is invalid
     */
    public static Scenario load(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        return parse(Files.readString(file), dir);
    }

    /**
     * @param text YAML or JSON text
     * @return the scenario
     * @throws IllegalArgumentException if the scenario is invalid
     */
    public static Scenario parse(String text) {
        return parse(text, null);
    }

    /**
     * @param text YAML or JSON text
     * @param dir  the folder that relative paths in the scenario (QASM files) are resolved against, or null for the
     *             working directory
     * @return the scenario
     * @throws IllegalArgumentException if the scenario is invalid
     */
    public static Scenario parse(String text, Path dir) {
        baseDir.set(dir);
        try {
            return parseIn(text);
        } finally {
            baseDir.remove();
        }
    }

    private static final ThreadLocal<Path> baseDir = new ThreadLocal<>();

    private static Scenario parseIn(String text) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object root = new Yaml(new SafeConstructor(options)).load(text);
        if (!(root instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("a scenario must be a mapping of keys to values");
        }
        Node r = new Node("", m);
        r.allow("name", "description", "seed", "workflow", "classical", "quantum", "network", "qkd", "experiments");
        Scenario.Workflow workflow = switch (r.str("workflow", "independent").toLowerCase()) {
            case "independent" -> Scenario.Workflow.INDEPENDENT;
            case "pipeline" -> Scenario.Workflow.PIPELINE;
            default -> throw r.error("workflow", "must be 'independent' or 'pipeline'");
        };
        Scenario s = new Scenario(r.str("name", "Unnamed scenario"), r.str("description", ""), r.integer("seed", 42),
                workflow, classical(r.child("classical")), quantum(r.child("quantum")), network(r.child("network")),
                qkd(r.list("qkd")), experiments(r.list("experiments")));
        validate(s);
        return s;
    }

    private static Scenario.Classical classical(Node c) {
        if (c == null) {
            return null;
        }
        c.allow("datacenters", "vms", "cloudlets");
        List<Scenario.Datacenter> dcs = new ArrayList<>();
        for (Node d : c.list("datacenters")) {
            d.allow("name", "hosts", "pes_per_host", "mips_per_pe", "ram_mb");
            dcs.add(new Scenario.Datacenter(d.str("name", "Datacenter_" + dcs.size()), (int) d.positive("hosts", 1),
                    (int) d.positive("pes_per_host", 4), (int) d.positive("mips_per_pe", 1000),
                    (int) d.positive("ram_mb", 16_384)));
        }
        List<Scenario.VmGroup> vms = new ArrayList<>();
        for (Node v : c.list("vms")) {
            v.allow("count", "mips", "pes", "ram_mb");
            vms.add(new Scenario.VmGroup((int) v.positive("count", 1), (int) v.positive("mips", 1000),
                    (int) v.positive("pes", 1), (int) v.positive("ram_mb", 2048)));
        }
        List<Scenario.CloudletGroup> cls = new ArrayList<>();
        for (Node g : c.list("cloudlets")) {
            g.allow("count", "length_mi", "pes");
            cls.add(new Scenario.CloudletGroup((int) g.positive("count", 1), g.positive("length_mi", 10_000),
                    (int) g.positive("pes", 1)));
        }
        return new Scenario.Classical(dcs, vms, cls);
    }

    private static Scenario.Quantum quantum(Node q) {
        if (q == null) {
            return null;
        }
        q.allow("datacenters", "qtasks", "placement", "faults");
        Scenario.Placement placement = switch (q.str("placement", "all_datacenters").toLowerCase()) {
            case "all_datacenters" -> Scenario.Placement.ALL_DATACENTERS;
            case "first_datacenter" -> Scenario.Placement.FIRST_DATACENTER;
            default -> throw q.error("placement", "must be 'all_datacenters' or 'first_datacenter'");
        };
        List<Scenario.QDatacenter> dcs = new ArrayList<>();
        for (Node d : q.list("datacenters")) {
            d.allow("name", "nodes");
            List<Scenario.QNodeSpec> nodes = new ArrayList<>();
            for (Node n : d.list("nodes")) {
                n.allow("name", "ibm", "twin", "qubits", "quantum_volume", "clops");
                String ibm = n.str("ibm", null);
                String twin = n.str("twin", null);
                if (ibm != null && twin != null) {
                    throw n.error("twin", "a node is either 'ibm' or 'twin', not both");
                }
                if (twin != null) {
                    twin = twin.toLowerCase(Locale.ROOT);
                    if (!QPUTwinService.TWINS.contains(twin)) {
                        throw n.error("twin", "unknown QPUTwin twin '" + twin + "' (known: "
                                + String.join(", ", QPUTwinService.TWINS) + ")");
                    }
                }
                boolean device = ibm != null || twin != null;
                String fallback = ibm != null ? ibm : twin != null ? twin : "QPU_" + nodes.size();
                nodes.add(new Scenario.QNodeSpec(n.str("name", fallback), ibm, twin,
                        device ? 0 : (int) n.positive("qubits", 27), device ? 0 : (int) n.positive(
                        "quantum_volume", 32), device ? 0 : n.positiveDouble("clops", 2000)));
            }
            dcs.add(new Scenario.QDatacenter(d.str("name", "QDatacenter_" + dcs.size()), nodes));
        }
        List<Scenario.QTaskGroup> tasks = new ArrayList<>();
        for (Node t : q.list("qtasks")) {
            t.allow("count", "qubits", "layers", "shots", "qasm", "logical");
            String qasm = qasm(t);
            int defaultQubits = qasm == null ? 5 : qasmQubits(qasm);
            Scenario.Logical logical = null;
            Node l = t.child("logical");
            if (l != null) {
                l.allow("qubits", "depth", "t_gates", "target_error");
                logical = new Scenario.Logical((int) l.positive("qubits", 2), (int) l.positive("depth", 100),
                        l.integer("t_gates", 0), l.unit("target_error", 1e-3));
                if (logical.tGates() < 0) {
                    throw l.error("t_gates", "must not be negative");
                }
                if (qasm != null) {
                    throw t.error("logical", "a QTask group is either 'qasm' or 'logical'");
                }
            }
            tasks.add(new Scenario.QTaskGroup((int) t.positive("count", 1), (int) t.positive("qubits", defaultQubits),
                    (int) t.positive("layers", 50), (int) t.positive("shots", 1024), qasm, logical));
        }
        return new Scenario.Quantum(dcs, tasks, placement, faults(q.child("faults")));
    }

    private static String qasm(Node t) {
        String v = t.str("qasm", null);
        if (v == null) {
            return null;
        }
        if (!v.contains("\n") && !v.contains(";") && v.strip().toLowerCase(Locale.ROOT).endsWith(".qasm")) {
            Path base = baseDir.get();
            Path file = base == null ? Path.of(v.strip()) : base.resolve(v.strip());
            try {
                v = Files.readString(file);
            } catch (IOException e) {
                throw t.error("qasm", "cannot read " + file + " (" + e.getMessage() + ")");
            }
        }
        if (!v.contains("OPENQASM")) {
            throw t.error("qasm", "must be an OpenQASM program or the path of a .qasm file");
        }
        return v;
    }

    private static int qasmQubits(String qasm) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:qreg\\s+\\w+|qubit)\\s*\\[(\\d+)\\]")
                .matcher(qasm);
        int n = 0;
        while (m.find()) {
            n += Integer.parseInt(m.group(1));
        }
        return Math.max(1, n);
    }

    private static Scenario.Faults faults(Node f) {
        if (f == null) {
            return null;
        }
        f.allow("model", "mtbf_s", "mttr_s", "weibull_shape", "horizon_s", "outages", "recovery", "retries",
                "selection");
        String model = f.choice("model", "exponential", "exponential", "weibull", "none");
        List<Scenario.Outage> outages = new ArrayList<>();
        for (Node o : f.list("outages")) {
            o.allow("node", "at_s", "for_s");
            String node = o.str("node", null);
            if (node == null) {
                throw o.error("node", "names the QNode that fails");
            }
            outages.add(new Scenario.Outage(node, o.nonNegative("at_s", 0), o.positiveDouble("for_s", 60)));
        }
        return new Scenario.Faults(model, f.positiveDouble("mtbf_s", 3600), f.positiveDouble("mttr_s", 300),
                f.positiveDouble("weibull_shape", 1.5), f.positiveDouble("horizon_s", 1e7), outages,
                f.choice("recovery", "checkpoint", "none", "retry", "checkpoint"), (int) f.integer("retries", 3),
                f.choice("selection", "least_loaded", "first_fit", "least_loaded", "lowest_error", "fastest"));
    }

    /** Parameters of every experiment type: key, kind (num, pos, unit, int, bool, list, text or a|b|c), default. */
    private static final Map<String, Object[][]> EXPERIMENTS = Map.ofEntries(
            Map.entry("bb84", new Object[][]{{"km", "num", 25.0}, {"pulses", "int", 1_000_000L}, {"mu", "pos", 0.5},
                    {"decoy", "bool", true}, {"eavesdropper", "none|intercept_resend|photon_number_splitting", "none"},
                    {"fraction", "unit", 1.0}}),
            Map.entry("e91", new Object[][]{{"km", "num", 10.0}, {"pairs", "int", 20_000L},
                    {"eavesdropper", "none|intercept_resend", "none"}, {"fraction", "unit", 1.0}}),
            Map.entry("teleportation", new Object[][]{{"fidelity", "unit", 0.9}, {"trials", "int", 2000L}}),
            Map.entry("superdense", new Object[][]{{"fidelity", "unit", 0.9}, {"km", "num", 10.0},
                    {"trials", "int", 2000L}}),
            Map.entry("swapping", new Object[][]{{"f1", "unit", 0.95}, {"f2", "unit", 0.95}, {"trials", "int", 2000L}}),
            Map.entry("authentication", new Object[][]{{"rounds", "int", 64L}, {"threshold", "unit", 0.15},
                    {"km", "num", 10.0}, {"prover", "honest|impersonator|partial_knowledge", "impersonator"},
                    {"known_fraction", "unit", 0.5}, {"sessions", "int", 500L}}),
            Map.entry("puf", new Object[][]{{"challenges", "int", 64L}, {"noise", "unit", 0.02}, {"rounds", "int", 64L},
                    {"threshold", "unit", 0.15}, {"responder", "genuine|measure_resend|optimal_cloning", "measure_resend"},
                    {"sessions", "int", 500L}}),
            Map.entry("money", new Object[][]{{"qubits", "int", 20L}, {"noise", "unit", 0.01}, {"tolerance", "int", 1L},
                    {"trials", "int", 2000L}}),
            Map.entry("qec", new Object[][]{{"code", "surface|repetition|steane|shor", "surface"},
                    {"distances", "list", List.of(3.0, 5.0, 7.0)},
                    {"p", "list", List.of(0.01, 0.03, 0.05, 0.07, 0.09, 0.11)},
                    {"channel", "depolarizing|bit_flip|phase_flip", "depolarizing"}, {"shots", "int", 20_000L}}),
            Map.entry("plan", new Object[][]{{"logical_qubits", "int", 100L}, {"depth", "int", 1000L},
                    {"t_gates", "int", 1_000_000L}, {"target_error", "unit", 1e-3}, {"node", "text", null},
                    {"physical_error", "unit", 1e-3}, {"cycle_s", "pos", 1e-6}, {"qubits", "int", 1_000_000L}}),
            Map.entry("twin_chsh", new Object[][]{{"twin", "text", "ionq_forte"}, {"shots", "int", 2000L}}));

    /**
     * A parameter of an experiment type.
     *
     * @param key          the key in the scenario file
     * @param kind         {@code num} (non-negative), {@code pos} (positive), {@code unit} (0 to 1), {@code int}
     *                     (positive whole number), {@code bool}, {@code list} (positive numbers), {@code text}, or the
     *                     allowed values separated by {@code |}
     * @param defaultValue the value used when the key is left out (null: none)
     */
    public record Param(String key, String kind, Object defaultValue) {

        /** @return the allowed values of a choice, or an empty list */
        public List<String> choices() {
            return kind.contains("|") ? List.of(kind.split("\\|")) : List.of();
        }
    }

    /** @return every experiment type and its parameters, sorted by type */
    public static Map<String, List<Param>> experimentParameters() {
        Map<String, List<Param>> out = new java.util.TreeMap<>();
        EXPERIMENTS.forEach((type, spec) -> {
            List<Param> ps = new ArrayList<>();
            for (Object[] k : spec) {
                ps.add(new Param((String) k[0], (String) k[1], k[2]));
            }
            out.put(type, List.copyOf(ps));
        });
        return out;
    }

    private static List<Scenario.Experiment> experiments(List<Node> list) {
        List<Scenario.Experiment> out = new ArrayList<>();
        for (Node e : list) {
            String type = e.str("type", null);
            if (type == null || !EXPERIMENTS.containsKey(type.toLowerCase(Locale.ROOT))) {
                throw e.error("type", "must be one of " + String.join(", ", new java.util.TreeSet<>(EXPERIMENTS.keySet())));
            }
            type = type.toLowerCase(Locale.ROOT);
            Object[][] spec = EXPERIMENTS.get(type);
            List<String> keys = new ArrayList<>(List.of("type", "name"));
            for (Object[] k : spec) {
                keys.add((String) k[0]);
            }
            e.allow(keys.toArray(String[]::new));
            Map<String, Object> params = new LinkedHashMap<>();
            for (Object[] k : spec) {
                String key = (String) k[0];
                String kind = (String) k[1];
                Object def = k[2];
                Object v = switch (kind) {
                    case "num" -> e.nonNegative(key, ((Number) def).doubleValue());
                    case "pos" -> e.positiveDouble(key, ((Number) def).doubleValue());
                    case "unit" -> e.unit(key, ((Number) def).doubleValue());
                    case "int" -> e.positive(key, ((Number) def).longValue());
                    case "bool" -> e.bool(key, (Boolean) def);
                    case "list" -> e.doubles(key, castList(def));
                    case "text" -> e.str(key, (String) def);
                    default -> e.choice(key, (String) def, kind.split("\\|"));
                };
                params.put(key, v);
            }
            if (type.equals("twin_chsh") && !QPUTwinService.TWINS.contains(String.valueOf(params.get("twin")))) {
                throw e.error("twin", "unknown QPUTwin twin '" + params.get("twin") + "'");
            }
            out.add(new Scenario.Experiment(type, e.str("name", type + " " + (out.size() + 1)), params));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Double> castList(Object o) {
        return (List<Double>) o;
    }

    private static Scenario.Network network(Node n) {
        if (n == null) {
            return null;
        }
        n.allow("nodes", "links", "requests");
        List<Scenario.NetNode> nodes = new ArrayList<>();
        for (Node v : n.list("nodes")) {
            v.allow("name", "coherence_s");
            nodes.add(new Scenario.NetNode(v.str("name", null), v.positiveDouble("coherence_s", 1.0)));
        }
        List<Scenario.Link> links = new ArrayList<>();
        for (Node l : n.list("links")) {
            l.allow("a", "b", "km");
            links.add(new Scenario.Link(l.str("a", null), l.str("b", null), l.nonNegative("km", 10)));
        }
        List<Scenario.Request> reqs = new ArrayList<>();
        for (Node q : n.list("requests")) {
            q.allow("from", "to", "pairs", "min_fidelity", "cutoff_s", "purification");
            reqs.add(new Scenario.Request(q.str("from", null), q.str("to", null), (int) q.positive("pairs", 10),
                    q.unit("min_fidelity", 0.5), q.nonNegative("cutoff_s", 0), (int) q.integer("purification", 0)));
        }
        return new Scenario.Network(nodes, links, reqs);
    }

    private static List<Scenario.QkdLink> qkd(List<Node> links) {
        List<Scenario.QkdLink> out = new ArrayList<>();
        for (Node l : links) {
            l.allow("name", "km", "pulses_per_block", "block_s", "horizon_s", "eavesdropper");
            Node e = l.child("eavesdropper");
            Scenario.Attack attack = null;
            if (e != null) {
                e.allow("strategy", "fraction", "from_s", "until_s");
                String st = e.str("strategy", "intercept_resend").toLowerCase();
                if (!st.equals("intercept_resend") && !st.equals("photon_number_splitting")) {
                    throw e.error("strategy", "must be 'intercept_resend' or 'photon_number_splitting'");
                }
                attack = new Scenario.Attack(st, e.unit("fraction", 1.0), e.nonNegative("from_s", 0),
                        e.has("until_s") ? e.nonNegative("until_s", 0) : Double.POSITIVE_INFINITY);
            }
            out.add(new Scenario.QkdLink(l.str("name", "QKD_" + out.size()), l.nonNegative("km", 25),
                    l.positive("pulses_per_block", 200_000), l.positiveDouble("block_s", 0.2),
                    l.positiveDouble("horizon_s", 10), attack));
        }
        return out;
    }

    private static void validate(Scenario s) {
        if (s.isEmpty()) {
            throw new IllegalArgumentException("the scenario describes nothing: add classical, quantum, network, qkd "
                    + "or experiments");
        }
        if (s.classical() != null && !s.classical().cloudlets().isEmpty()) {
            if (s.classical().datacenters().isEmpty() || s.classical().vms().isEmpty()) {
                throw new IllegalArgumentException("classical: cloudlets need at least one datacenter and one VM");
            }
        }
        if (s.quantum() != null && !s.quantum().qtasks().isEmpty()) {
            boolean anyNode = s.quantum().datacenters().stream().anyMatch(d -> !d.nodes().isEmpty());
            if (!anyNode) {
                throw new IllegalArgumentException("quantum: QTasks need at least one datacenter with a node");
            }
        }
        if (s.quantum() != null) {
            Set<String> qnames = new java.util.HashSet<>();
            for (Scenario.QDatacenter d : s.quantum().datacenters()) {
                for (Scenario.QNodeSpec n : d.nodes()) {
                    if (!qnames.add(n.name())) {
                        throw new IllegalArgumentException("quantum: QNode names must be unique (" + n.name() + ")");
                    }
                }
            }
            if (s.quantum().faults() != null) {
                for (Scenario.Outage o : s.quantum().faults().outages()) {
                    if (!qnames.contains(o.node())) {
                        throw new IllegalArgumentException("quantum.faults.outages: unknown QNode '" + o.node() + "'");
                    }
                }
            }
            for (Scenario.Experiment e : s.experiments()) {
                if (e.type().equals("plan") && e.str("node") != null && !qnames.contains(e.str("node"))) {
                    throw new IllegalArgumentException("experiments: '" + e.name() + "' plans on unknown QNode '"
                            + e.str("node") + "'");
                }
            }
        }
        if (s.network() != null) {
            Set<String> names = new java.util.HashSet<>();
            for (Scenario.NetNode n : s.network().nodes()) {
                if (n.name() == null || !names.add(n.name())) {
                    throw new IllegalArgumentException("network.nodes: every node needs a unique name ("
                            + n.name() + ")");
                }
            }
            for (Scenario.Link l : s.network().links()) {
                if (!names.contains(l.a()) || !names.contains(l.b())) {
                    throw new IllegalArgumentException("network.links: unknown node in " + l.a() + " - " + l.b());
                }
            }
            for (Scenario.Request r : s.network().requests()) {
                if (!names.contains(r.from()) || !names.contains(r.to())) {
                    throw new IllegalArgumentException("network.requests: unknown node in " + r.from() + " -> "
                            + r.to());
                }
            }
        }
    }

    /** A mapping in the document, with its path for error messages. */
    private static final class Node {
        private final String path;
        private final Map<?, ?> map;

        Node(String path, Map<?, ?> map) {
            this.path = path;
            this.map = map;
        }

        void allow(String... keys) {
            Set<String> ok = Set.of(keys);
            for (Object k : map.keySet()) {
                if (!ok.contains(String.valueOf(k))) {
                    throw new IllegalArgumentException(at(String.valueOf(k)) + ": unknown key (allowed: "
                            + String.join(", ", keys) + ")");
                }
            }
        }

        boolean has(String key) {
            return map.containsKey(key);
        }

        String at(String key) {
            return path.isEmpty() ? key : path + "." + key;
        }

        IllegalArgumentException error(String key, String msg) {
            return new IllegalArgumentException(at(key) + ": " + msg);
        }

        String str(String key, String def) {
            Object v = map.get(key);
            return v == null ? def : String.valueOf(v);
        }

        double num(String key, double def) {
            Object v = map.get(key);
            if (v == null) {
                return def;
            }
            if (v instanceof Number n) {
                return n.doubleValue();
            }
            try {
                return Double.parseDouble(String.valueOf(v));
            } catch (NumberFormatException e) {
                throw error(key, "must be a number, not '" + v + "'");
            }
        }

        long integer(String key, long def) {
            double d = num(key, def);
            if (d != Math.rint(d)) {
                throw error(key, "must be a whole number");
            }
            return (long) d;
        }

        long positive(String key, long def) {
            long v = integer(key, def);
            if (v <= 0) {
                throw error(key, "must be positive");
            }
            return v;
        }

        double positiveDouble(String key, double def) {
            double v = num(key, def);
            if (!(v > 0)) {
                throw error(key, "must be positive");
            }
            return v;
        }

        double nonNegative(String key, double def) {
            double v = num(key, def);
            if (v < 0) {
                throw error(key, "must not be negative");
            }
            return v;
        }

        double unit(String key, double def) {
            double v = num(key, def);
            if (v < 0 || v > 1) {
                throw error(key, "must be between 0 and 1");
            }
            return v;
        }

        boolean bool(String key, boolean def) {
            Object v = map.get(key);
            if (v == null) {
                return def;
            }
            if (v instanceof Boolean b) {
                return b;
            }
            throw error(key, "must be true or false");
        }

        String choice(String key, String def, String... allowed) {
            String v = str(key, def);
            if (v == null) {
                return null;
            }
            v = v.toLowerCase(Locale.ROOT);
            if (!List.of(allowed).contains(v)) {
                throw error(key, "must be one of " + String.join(", ", allowed));
            }
            return v;
        }

        List<Double> doubles(String key, List<Double> def) {
            Object v = map.get(key);
            if (v == null) {
                return def;
            }
            List<?> l = v instanceof List<?> x ? x : List.of(v);
            List<Double> out = new ArrayList<>();
            for (Object o : l) {
                if (!(o instanceof Number n) || !(n.doubleValue() > 0)) {
                    throw error(key, "must be a list of positive numbers");
                }
                out.add(n.doubleValue());
            }
            if (out.isEmpty()) {
                throw error(key, "must not be empty");
            }
            return out;
        }

        Node child(String key) {
            Object v = map.get(key);
            if (v == null) {
                return null;
            }
            if (!(v instanceof Map<?, ?> m)) {
                throw error(key, "must be a mapping");
            }
            return new Node(at(key), m);
        }

        List<Node> list(String key) {
            Object v = map.get(key);
            if (v == null) {
                return List.of();
            }
            if (!(v instanceof List<?> l)) {
                throw error(key, "must be a list");
            }
            List<Node> out = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                Object e = l.get(i);
                if (!(e instanceof Map<?, ?> m)) {
                    throw error(key + "[" + i + "]", "must be a mapping");
                }
                out.add(new Node(at(key) + "[" + i + "]", m));
            }
            return out;
        }
    }

    /** @return an ordered map view of a scenario, for reports */
    static Map<String, Object> describe(Scenario s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", s.name());
        m.put("seed", s.seed());
        m.put("workflow", s.workflow().name().toLowerCase());
        return m;
    }
}
