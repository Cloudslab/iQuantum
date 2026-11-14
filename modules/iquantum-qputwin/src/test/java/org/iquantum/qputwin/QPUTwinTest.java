package org.iquantum.qputwin;

import com.google.gson.JsonObject;
import org.cloudbus.cloudsim.Log;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopologyExtended;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qec.CodeLibrary;
import org.iquantum.qec.CssCode;
import org.iquantum.qec.Decoder;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QPUTwinTest {

    private static FakeQPUTwin fake;
    private static QPUTwinClient client;

    @BeforeAll
    static void start() throws Exception {
        fake = new FakeQPUTwin();
        client = new QPUTwinClient(fake.url());
        Log.setDisabled(true);
    }

    @AfterAll
    static void stop() {
        fake.close();
        Log.setDisabled(false);
    }

    // ------------------------------------------------------------------ client

    @Test
    void theClientReadsHealthAndBackends() {
        assertTrue(client.isAvailable());
        List<QPUTwinDevice.Summary> backends = client.listBackends();
        assertEquals(2, backends.size());
        assertEquals("ibm_heron", backends.get(0).id());
        assertTrue(backends.get(0).online());
        assertEquals(156, backends.get(0).numQubits());
    }

    @Test
    void anUnreachableServiceIsReportedNotThrownByIsAvailable() {
        QPUTwinClient nowhere = new QPUTwinClient("http://127.0.0.1:1", null, "test", Duration.ofSeconds(2));
        assertFalse(nowhere.isAvailable());
        QPUTwinException e = assertThrows(QPUTwinException.class, nowhere::listBackends);
        assertEquals("ConnectionError", e.getType());
        assertEquals(0, e.getHttpStatus());
    }

    @Test
    void deviceProfilesAreParsed() {
        QPUTwinDevice ionq = client.device("ionq_forte");
        assertEquals(36, ionq.numQubits());
        assertEquals("all_to_all", ionq.connectivity());
        assertEquals(36 * 35 / 2, ionq.edges().size());
        assertEquals(List.of("ms", "zz"), ionq.twoQubitGates());
        assertEquals(0.004, ionq.twoQubitError(), 1e-9);
        assertEquals(1e7, ionq.t1Us(), 1e-3);
        assertEquals(0.005, ionq.readoutError(), 1e-9);

        QPUTwinDevice heron = client.device("ibm_heron");
        assertEquals(156, heron.numQubits());
        assertEquals("graph", heron.connectivity());
        assertEquals(175, heron.edges().size());
        assertEquals(68.0, heron.twoQubitDurationNs(), 1e-9);
        assertEquals(250.0, heron.shotOverheadUs(), 1e-9);
        assertTrue(heron.oneQubitError() < 1e-3);

        QPUTwinException e = assertThrows(QPUTwinException.class, () -> client.device("nope"));
        assertEquals("UnknownBackendError", e.getType());
        assertEquals(404, e.getHttpStatus());
    }

    @Test
    void jobsCarryTheirOptionsAndReturnCountsAndTiming() {
        String bell = CircuitSynthesizer.ghz(2);
        QPUTwinResult r = client.run(QPUTwinJob.of("ibm_heron", bell).shots(256).seed(7).noise(2.0));
        assertEquals(256, r.shots());
        assertEquals(0.5, r.probability("00"), 1e-9);
        assertEquals(0.064596992, r.estimatedJobSeconds(), 1e-12);
        assertEquals(2.332, r.circuitDurationMicros(), 1e-9);
        assertEquals(1, r.nativeTwoQubitGates());
        assertEquals(1.0, r.hellingerFidelity(r), 1e-12);
        assertTrue(r.mostFrequent().equals("00") || r.mostFrequent().equals("11"));

        JsonObject sent = fake.jobsReceived.get(fake.jobsReceived.size() - 1);
        assertEquals(7, sent.get("seed").getAsLong());
        JsonObject options = sent.getAsJsonObject("options");
        assertEquals("native", options.get("compilation").getAsString());
        assertEquals(2.0, options.getAsJsonObject("noise").get("scale").getAsDouble());
        assertEquals("sabre", options.getAsJsonObject("routing").get("method").getAsString());

        client.run(QPUTwinJob.of("ibm_heron", bell).ideal().routing(false));
        JsonObject idealOptions = fake.jobsReceived.get(fake.jobsReceived.size() - 1).getAsJsonObject("options");
        assertFalse(idealOptions.has("noise"));
        assertFalse(idealOptions.has("routing"));
    }

    @Test
    void rejectedJobsRaiseTheQPUTwinErrorType() {
        String bad = "OPENQASM 2.0;\ninclude \"qelib1.inc\";\nqreg q[3];\ncx q[0],q[2];\n";
        QPUTwinException e = assertThrows(QPUTwinException.class,
                () -> client.run(QPUTwinJob.of("ibm_heron", bad).routing(false)));
        assertEquals("TopologicalCompilationError", e.getType());
        assertEquals(422, e.getHttpStatus());
    }

    @Test
    void asynchronousJobsArePolled() {
        String id = client.submit(QPUTwinJob.of("ionq_forte", CircuitSynthesizer.ghz(2)));
        assertEquals("async-1", id);
        QPUTwinResult r = client.await(id, Duration.ofSeconds(5));
        assertEquals("async-1", r.jobId());
    }

    @Test
    void anApiKeyIsSentAsABearerToken() {
        new QPUTwinClient(fake.url(), "secret-key", "test", Duration.ofSeconds(5)).health();
        assertEquals("Bearer secret-key", fake.authHeaders.get(fake.authHeaders.size() - 1));
        client.health();
        assertNull(fake.authHeaders.get(fake.authHeaders.size() - 1));
    }

    // ------------------------------------------------------------------ QNodes

    @Test
    void twinsBecomeCalibratedQNodes() {
        QPUTwinDevice heron = client.device("ibm_heron");
        QNode node = QPUTwinQNodeFactory.create(3, heron,
                new QPUTwinExecutionScheduler(client, "ibm_heron", QPUTwinExecutionScheduler.Options.defaults()));
        assertEquals(3, node.getId());
        assertEquals(156, node.getNumQubits());
        assertTrue(node.getGateSets().containsAll(List.of("cz", "sx", "rz", "cx", "h", "measure", "CX")));
        assertTrue(node.getQuantumVolume() >= 2 && node.getQuantumVolume() <= 1 << 30);
        assertTrue(node.getCLOPS() > 1);
        QubitTopologyExtended topo = (QubitTopologyExtended) node.getQubitTopology();
        assertEquals(350, topo.getEdges().size());                // 175 couplers, both directions
        assertEquals(68.0, topo.getEdgeProperties(0).get(1).getGateTime(), 1e-9);
        assertEquals(heron.twoQubitError(), topo.getEdgeProperties(0).get(1).getCnotErrorRate(), 1e-12);
        assertEquals(292.436, topo.getQubitProperties(0).getT1Us(), 1e-9);

        // the fault-tolerance planner can read a twin's calibration
        FaultTolerantPlanner.PhysicalProfile profile = FaultTolerantPlanner.PhysicalProfile.of(node);
        assertEquals(heron.twoQubitError(), profile.physicalError(), 1e-12);
        assertTrue(profile.cycleSeconds() > 2e-6 && profile.cycleSeconds() < 3e-6);
    }

    // ------------------------------------------------------------------ simulation

    @Test
    void qtasksRunOnTwinsInsideAnIQuantumSimulation() {
        QPUTwinExecutionScheduler.Options options = QPUTwinExecutionScheduler.Options.defaults()
                .compareWithIdeal(true).synthesisLimits(8, 16).seed(100);
        HybridSimulation.Result result = HybridSimulation.builder("twins").quiet(true)
                .minTimeBetweenEvents(1e-6)
                .quantum(q -> {
                    QNode heron = QPUTwinQNodeFactory.create(0, client.device("ibm_heron"),
                            new QPUTwinExecutionScheduler(client, "ibm_heron", options));
                    QNode forte = QPUTwinQNodeFactory.create(1, client.device("ionq_forte"),
                            new QPUTwinExecutionScheduler(client, "ionq_forte", options));
                    q.addDatacenter("QPUTwin", heron, forte);
                    QTask bell = q.addQTask(2, 2, 1000, List.of("h", "cx", "measure"), HybridSimulation.line(2), heron);
                    bell.setAttribute(QPUTwinExecutionScheduler.QASM, CircuitSynthesizer.ghz(2));
                    q.addQTask(4, 40, 500, List.of("rz", "sx", "cx"), HybridSimulation.line(4), forte);
                    q.addQTask(20, 10, 500, List.of("rz", "sx", "cx"), HybridSimulation.line(20), forte);
                })
                .run();
        List<QTask> tasks = result.qtasks();
        assertEquals(3, tasks.size());
        assertTrue(result.allSucceeded());
        QTask bell = tasks.stream().filter(t -> t.getNumQubits() == 2).findFirst().orElseThrow();
        assertEquals(0.064596992, (Double) bell.getAttribute(QPUTwinExecutionScheduler.HARDWARE_SECONDS), 1e-12);
        assertEquals(0.064596992, bell.getFinishTime() - bell.getExecStartTime(), 1e-5);
        assertNotNull(bell.getAttribute(QPUTwinExecutionScheduler.RESULT));
        assertEquals(1.0, (Double) bell.getAttribute(QPUTwinExecutionScheduler.FIDELITY), 1e-12);
        @SuppressWarnings("unchecked")
        Map<String, Long> counts = (Map<String, Long>) bell.getAttribute(QPUTwinExecutionScheduler.COUNTS);
        assertEquals(1000, counts.values().stream().mapToLong(Long::longValue).sum());

        QTask abstractTask = tasks.stream().filter(t -> t.getNumQubits() == 4).findFirst().orElseThrow();
        assertNotNull(abstractTask.getAttribute(QPUTwinExecutionScheduler.RESULT));
        // 40 layers truncated to 16: the circuit part of the time is scaled by 2.5, the overhead is kept
        double fixtureCircuit = 2.332e-6 * 500;
        double fixtureOverhead = 0.064596992 - fixtureCircuit;
        assertEquals(fixtureCircuit * 2.5 + fixtureOverhead,
                (Double) abstractTask.getAttribute(QPUTwinExecutionScheduler.HARDWARE_SECONDS), 1e-9);
        assertTrue(fake.jobsReceived.stream().anyMatch(j -> j.get("qasm").getAsString().contains("qreg q[4]")));

        QTask wide = tasks.stream().filter(t -> t.getNumQubits() == 20).findFirst().orElseThrow();
        assertNotNull(wide.getAttribute(QPUTwinExecutionScheduler.SKIPPED));
        assertEquals(10.0 * 500 / QPUTwinQNodeFactory.estimateClops(client.device("ionq_forte")),
                (Double) wide.getAttribute("duration.s"), 1e-9);
    }

    @Test
    void aTwinErrorFallsBackToClopsTiming() {
        QPUTwinExecutionScheduler.Options options = QPUTwinExecutionScheduler.Options.defaults();
        HybridSimulation.Result result = HybridSimulation.builder("fallback").quiet(true)
                .quantum(q -> {
                    QNode node = QPUTwinQNodeFactory.create(0, client.device("ibm_heron"),
                            new QPUTwinExecutionScheduler(client, "missing_twin", options));
                    q.addDatacenter("QPUTwin", node);
                    q.addQTask(2, 5, 100, List.of("cx"), HybridSimulation.line(2), node);
                })
                .run();
        QTask t = result.qtasks().get(0);
        assertEquals(QTask.SUCCESS, t.getQTaskStatus());
        assertTrue(((String) t.getAttribute(QPUTwinExecutionScheduler.ERROR)).contains("UnknownBackendError"));
    }

    // ------------------------------------------------------------------ circuits and decoding

    @Test
    void synthesizedCircuitsAreReproducible() {
        String a = CircuitSynthesizer.layered(5, 4, 42);
        assertEquals(a, CircuitSynthesizer.layered(5, 4, 42));
        assertFalse(a.equals(CircuitSynthesizer.layered(5, 4, 43)));
        assertEquals(20, a.split("sx q").length - 1);
        assertEquals(8, a.split("cx q").length - 1);               // 2 + 2 + 2 + 2 brickwork CNOTs
        assertTrue(a.endsWith("measure q -> c;\n"));
        assertEquals(4, CircuitSynthesizer.ghz(5).split("cx q").length - 1);
        assertThrows(IllegalArgumentException.class, () -> CircuitSynthesizer.ghz(1));
    }

    @Test
    void repetitionReadoutsAreDecodedByMajority() {
        CssCode code = CodeLibrary.repetition(3);
        Decoder decoder = Decoder.forXErrors(code);
        assertFalse(RepetitionCodeExperiment.decodesToZero("111", code, decoder));
        assertFalse(RepetitionCodeExperiment.decodesToZero("011", code, decoder));
        assertFalse(RepetitionCodeExperiment.decodesToZero("101", code, decoder));
        assertTrue(RepetitionCodeExperiment.decodesToZero("100", code, decoder));
        assertTrue(RepetitionCodeExperiment.decodesToZero("000", code, decoder));
        String circuit = RepetitionCodeExperiment.encodedCircuit(3, 2);
        assertEquals(3 + 3 * 2 * 2, circuit.split("x q").length - 1);
        assertEquals(5, circuit.split("barrier").length - 1);
    }

    @Test
    void chshCorrelationsAndValueAreComputedFromCounts() {
        assertEquals(1.0, ChshExperiment.correlation(Map.of("00", 60L, "11", 40L)), 1e-12);
        assertEquals(-1.0, ChshExperiment.correlation(Map.of("01", 70L, "10", 30L)), 1e-12);
        assertEquals(0.0, ChshExperiment.correlation(Map.of("00", 25L, "01", 25L, "10", 25L, "11", 25L)), 1e-12);
        double r = Math.sqrt(0.5);
        assertEquals(2 * Math.sqrt(2), ChshExperiment.chsh(new double[]{r, r, r, -r}), 1e-12);
        String c = ChshExperiment.circuit(Math.PI / 2, -Math.PI / 4);
        assertTrue(c.contains("cx q[0],q[1];") && c.contains("ry(-1.5707963268) q[0];")
                && c.contains("ry(0.7853981634) q[1];"), c);
        // the stand-in server answers every circuit with the same Bell counts (E = 1 each): S = 2
        ChshExperiment.Result fake = ChshExperiment.run(client, "ibm_heron", 1000, 1, 1);
        assertEquals(2.0, fake.s(), 1e-12);
        assertFalse(fake.violatesClassicalBound());
    }
}
