package org.iquantum.report;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportTest {

    static final Path SCENARIOS = Path.of("../../scenarios");

    @ParameterizedTest
    @ValueSource(strings = {"hybrid-pipeline", "qkd-secured-cloud", "repeater-mesh", "quantum-cloud", "full-stack"})
    void everyShippedScenarioParses(String name) throws Exception {
        Scenario s = ScenarioLoader.load(SCENARIOS.resolve(name + ".yaml"));
        assertTrue(!s.isEmpty());
    }

    @Test
    void jsonWorksAndMistakesAreNamedByPath() {
        Scenario s = ScenarioLoader.parse("""
                {"name": "json", "network": {"nodes": [{"name": "A"}, {"name": "B"}],
                 "links": [{"a": "A", "b": "B", "km": 10}], "requests": [{"from": "A", "to": "B", "pairs": 3}]}}""");
        assertEquals("json", s.name());
        IllegalArgumentException typo = assertThrows(IllegalArgumentException.class, () -> ScenarioLoader.parse("""
                name: x
                quantum:
                  datacenters:
                    - name: Q
                      nodes: [{name: N, qubit: 5}]
                """));
        assertTrue(typo.getMessage().contains("quantum.datacenters[0].nodes[0].qubit"), typo.getMessage());
        IllegalArgumentException bad = assertThrows(IllegalArgumentException.class,
                () -> ScenarioLoader.parse("network: {nodes: [{name: A}], links: [{a: A, b: Z, km: 1}]}"));
        assertTrue(bad.getMessage().contains("unknown node"), bad.getMessage());
        assertThrows(IllegalArgumentException.class, () -> ScenarioLoader.parse("workflow: sometimes\nqkd: [{}]"));
        assertThrows(IllegalArgumentException.class,
                () -> ScenarioLoader.parse("classical: {cloudlets: [{count: 1}]}"));
    }

    /** The time of the last pair of each request in the metropolitan mesh, run with the given seed. */
    private static List<Double> meshWithSeed(int seed) throws Exception {
        String text = Files.readString(SCENARIOS.resolve("repeater-mesh.yaml"))
                .replace("seed: 3", "seed: " + seed);
        RunRecord r = ScenarioRunner.run(ScenarioLoader.parse(text));
        return r.requests().stream().map(q -> q.delivered().stream().mapToDouble(RunRecord.Pair::time).max()
                .orElseThrow()).toList();
    }

    @Test
    void theScenarioSeedReachesTheNetwork() throws Exception {
        assertEquals(meshWithSeed(3), meshWithSeed(3), "same seed, same network run");
        assertNotEquals(meshWithSeed(3), meshWithSeed(4), "another seed, another network run");
    }

    @Test
    void simulateFindsQasmFilesNextToTheScenario(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("bell.qasm"), "OPENQASM 2.0;\ninclude \"qelib1.inc\";\nqreg q[2];\ncreg c[2];\n"
                + "h q[0];\ncx q[0],q[1];\nmeasure q -> c;\n");
        Path scenario = dir.resolve("bell.yaml");
        Files.writeString(scenario, """
                name: Bell from a file
                quantum:
                  datacenters:
                    - name: Lab
                      nodes: [{name: Oslo, ibm: ibm_oslo}]
                  qtasks:
                    - {count: 2, shots: 100, qasm: bell.qasm}
                """);
        Path out = dir.resolve("out");
        Simulate.main(new String[]{scenario.toString(), "--out", out.toString(), "--no-pdf"});   // run from another folder
        assertTrue(Files.readString(out.resolve("results.csv")).lines().count() > 2, "the two QTasks ran");
    }

    @Test
    void pipelineStagesFollowEachOtherOnTheClock() throws Exception {
        RunRecord r = ScenarioRunner.run(ScenarioLoader.load(SCENARIOS.resolve("hybrid-pipeline.yaml")));
        assertEquals(8, r.cloudlets().size());
        assertTrue(r.cloudlets().stream().allMatch(RunRecord.Job::success));
        assertEquals(20, r.requests().get(0).delivered().size());
        assertEquals(12, r.qtasks().size());
        double lastCloudlet = r.cloudlets().stream().mapToDouble(RunRecord.Job::finish).max().orElseThrow();
        double firstPair = r.requests().get(0).delivered().stream().mapToDouble(RunRecord.Pair::time).min().orElseThrow();
        double lastPair = r.requests().get(0).delivered().stream().mapToDouble(RunRecord.Pair::time).max().orElseThrow();
        double firstQTask = r.qtasks().stream().mapToDouble(RunRecord.Job::start).min().orElseThrow();
        assertTrue(firstPair >= lastCloudlet, firstPair + " < " + lastCloudlet);
        assertTrue(firstQTask >= lastPair, firstQTask + " < " + lastPair);
        assertTrue(r.vms().stream().allMatch(v -> v.host() >= 0), "every VM placed on a host");
        assertTrue(r.qnodes().stream().allMatch(n -> !n.couplings().isEmpty()), "coupling maps recorded");
    }

    @Test
    void placementSpansDatacentersAndIsReproducible() throws Exception {
        Scenario s = ScenarioLoader.load(SCENARIOS.resolve("quantum-cloud.yaml"));
        RunRecord a = ScenarioRunner.run(s);
        RunRecord b = ScenarioRunner.run(s);
        Set<Integer> used = a.qtasks().stream().map(RunRecord.Job::resource).collect(Collectors.toSet());
        assertEquals(4, used.size(), "all four devices of both sites run QTasks");
        assertEquals(a.qtasks().stream().map(RunRecord.Job::resource).toList(),
                b.qtasks().stream().map(RunRecord.Job::resource).toList(), "same seed, same placement");
        Scenario first = new Scenario(s.name(), s.description(), s.seed(), s.workflow(), null,
                new Scenario.Quantum(s.quantum().datacenters(), s.quantum().qtasks(),
                        Scenario.Placement.FIRST_DATACENTER), null, List.of());
        RunRecord f = ScenarioRunner.run(first);
        int firstDc = f.qdatacenters().get(0).id();
        Set<Integer> firstNodes = f.qnodes().stream().filter(n -> n.datacenterId() == firstDc)
                .map(RunRecord.QNodeRun::id).collect(Collectors.toSet());
        assertTrue(f.qtasks().stream().allMatch(j -> firstNodes.contains(j.resource())),
                "iQuantum's broker keeps every QTask in the first datacenter");
    }

    @Test
    void attackedQkdBlocksAbort() throws Exception {
        RunRecord r = ScenarioRunner.run(ScenarioLoader.load(SCENARIOS.resolve("qkd-secured-cloud.yaml")));
        RunRecord.QkdRun q = r.qkd().get(0);
        for (RunRecord.Block b : q.blocks()) {
            boolean attacked = b.time() > 3.0 + 1e-9 && b.time() <= 6.0 + 1e-9;
            if (attacked) {
                assertTrue(b.aborted(), "block at " + b.time() + " under attack must abort");
            }
        }
        assertTrue(q.blocks().stream().filter(b -> b.time() < 3.0).allMatch(b -> !b.aborted() && b.keyBits() > 0));
    }

    @Test
    void failuresAreRecoveredAndLogicalQTasksArePlanned() throws Exception {
        Scenario s = ScenarioLoader.parse("""
                name: faults
                seed: 3
                quantum:
                  datacenters:
                    - name: QDC
                      nodes:
                        - {name: A, qubits: 27, quantum_volume: 64, clops: 2000}
                        - {name: B, qubits: 27, quantum_volume: 64, clops: 2000}
                        - {name: FT, qubits: 100000, quantum_volume: 1048576, clops: 50000}
                  qtasks:
                    - {count: 6, qubits: 5, layers: 200, shots: 4000}
                    - {count: 1, shots: 100, logical: {qubits: 10, depth: 100, t_gates: 100, target_error: 0.01}}
                  faults:
                    model: none
                    recovery: checkpoint
                    retries: 3
                    selection: least_loaded
                    outages: [{node: A, at_s: 1, for_s: 50}]
                """);
        assertTrue(s.quantum().faultTolerant());
        RunRecord r = ScenarioRunner.run(s);
        assertEquals(7, r.qtasks().size());
        assertTrue(r.qtasks().stream().allMatch(RunRecord.Job::success));
        assertEquals(1, r.outages().size());
        assertEquals(1.0, r.outages().get(0).from(), 1e-9);
        // the QTask running on A at t = 1 s is interrupted and finishes elsewhere
        assertTrue(r.qtasks().stream().anyMatch(j -> j.failures() == 1 && j.attempts() == 2));
        RunRecord.Job logical = r.qtasks().stream().filter(j -> j.plan() != null).findFirst().orElseThrow();
        assertTrue(logical.plan().startsWith("d="), logical.plan());
        // interrupted QTasks finish on another QNode than A (id 0), which is down from 1 s to 51 s
        assertTrue(r.qtasks().stream().filter(j -> j.failures() > 0).allMatch(j -> j.resource() != 0));
    }

    @Test
    void experimentsRunWithoutAnEnvironmentAndBadParametersAreRejected() {
        Scenario s = ScenarioLoader.parse("""
                name: experiments only
                experiments:
                  - {type: bb84, km: 10, pulses: 200000}
                  - {type: e91, km: 5, pairs: 5000}
                  - {type: teleportation, fidelity: 0.95, trials: 500}
                  - {type: swapping, f1: 0.9, f2: 0.9, trials: 500}
                  - {type: authentication, prover: honest, sessions: 100}
                  - {type: puf, responder: genuine, sessions: 100}
                  - {type: money, qubits: 10, trials: 200}
                  - {type: qec, code: repetition, channel: bit_flip, distances: [3, 5], p: [0.05, 0.1], shots: 2000}
                  - {type: plan, logical_qubits: 10, depth: 100, t_gates: 1000, physical_error: 0.001}
                """);
        RunRecord r = ScenarioRunner.run(s);
        assertEquals(9, r.experiments().size());
        RunRecord.ExperimentResult bb84 = r.experiments().get(0);
        assertTrue(bb84.metrics().stream().anyMatch(m -> m[1].equals("SECURE")), "an unattacked 10 km BB84 run "
                + "yields a key the ground-truth audit accepts");
        RunRecord.ExperimentResult qec = r.experiments().get(7);
        assertEquals(2, qec.series().size());
        // against bit flips, below threshold, the larger repetition code is better
        assertTrue(qec.series().get(1).y()[0] < qec.series().get(0).y()[0]);
        IllegalArgumentException bad = assertThrows(IllegalArgumentException.class, () -> ScenarioLoader.parse("""
                experiments: [{type: bb84, eavesdropper: laser}]
                """));
        assertTrue(bad.getMessage().contains("experiments[0].eavesdropper"), bad.getMessage());
        IllegalArgumentException twin = assertThrows(IllegalArgumentException.class, () -> ScenarioLoader.parse("""
                quantum: {datacenters: [{name: Q, nodes: [{twin: no_such_qpu}]}]}
                """));
        assertTrue(twin.getMessage().contains("unknown QPUTwin twin"), twin.getMessage());
    }

    @Test
    void reportIsAValidVectorPdfWithEveryPage(@TempDir Path dir) throws Exception {
        String text = Files.readString(SCENARIOS.resolve("hybrid-pipeline.yaml"));
        RunRecord r = ScenarioRunner.run(ScenarioLoader.parse(text));
        ReportEngine.Output o = ReportEngine.write(r, Simulate.provenance("hybrid-pipeline.yaml", text), dir, true);
        try (PDDocument doc = PDDocument.load(o.pdf().toFile())) {
            assertEquals(o.figures().size(), doc.getNumberOfPages());
            assertEquals(5, doc.getNumberOfPages());
            String all = new PDFTextStripper().getText(doc);
            for (String page : List.of("Environment architecture", "Timeline of every job", "Utilisation and throughput",
                    "Entanglement distribution", "Fibre link budget", "Qubit coupling maps", "PROVENANCE")) {
                assertTrue(all.contains(page), "missing: " + page);
            }
            assertEquals("iQuantum2 report engine", doc.getDocumentInformation().getCreator());
        }
        for (Path svg : o.figures()) {
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(Files.readString(svg).getBytes(StandardCharsets.UTF_8)));
        }
        List<String> csv = Files.readAllLines(o.csv());
        assertEquals(1 + 8 + 12 + 20, csv.size());
        assertTrue(Files.readString(o.json()).contains("\"delivered\": 20"));
    }
}
