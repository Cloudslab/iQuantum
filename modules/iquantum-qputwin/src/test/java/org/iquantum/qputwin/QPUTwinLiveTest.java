package org.iquantum.qputwin;

import org.cloudbus.cloudsim.Log;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs against a real QPUTwin: the one at {@code QPUTWIN_URL} if it runs, otherwise the QPUTwin bundled with
 * iQuantum2, started for the tests. Skipped only when QPUTwin cannot be started (no uv, or
 * {@code QPUTWIN_AUTOSTART=false}).
 */
class QPUTwinLiveTest {

    private static QPUTwinClient client;

    @BeforeAll
    static void connect() {
        try {
            client = QPUTwinService.ensure();
        } catch (QPUTwinException e) {
            assumeTrue(false, "QPUTwin is not available: " + e.getMessage());
        }
        Log.setDisabled(true);
    }

    /** The twins whose worker is running (QPUTwin also lists the ones that are not). */
    private static List<QPUTwinDevice.Summary> running() {
        List<QPUTwinDevice.Summary> online = client.listBackends().stream().filter(QPUTwinDevice.Summary::online).toList();
        assertTrue(!online.isEmpty(), "no QPUTwin twin is running at " + client.baseUrl());
        return online;
    }

    @Test
    void everyRunningTwinDescribesItself() {
        assertTrue(client.isAvailable(), "QPUTwin is not reachable at " + client.baseUrl());
        assertEquals(7, client.listBackends().size(), "QPUTwin knows seven twins");
        for (QPUTwinDevice.Summary b : running()) {
            QPUTwinDevice d = client.device(b.id());
            assertEquals(b.numQubits(), d.numQubits());
            assertTrue(d.twoQubitError() > 0 && d.twoQubitError() < 0.05, b.id() + " " + d.twoQubitError());
            assertTrue(!d.edges().isEmpty());
        }
    }

    @Test
    void aBellStateIsMostlyCorrelatedOnEveryRunningTwin() {
        for (QPUTwinDevice.Summary b : running()) {
            QPUTwinResult r = client.run(QPUTwinJob.of(b.id(), CircuitSynthesizer.ghz(2)).shots(2000).seed(11));
            long total = r.counts().values().stream().mapToLong(Long::longValue).sum();
            assertEquals(2000, total);
            double correlated = r.probability("00") + r.probability("11");
            assertTrue(correlated > 0.9, b.id() + " correlated " + correlated);
            assertTrue(r.estimatedJobSeconds() > 0, b.id());
        }
    }

    @Test
    void anIQuantumSimulationRunsOnEveryRunningTwin() {
        List<QTask> submitted = new ArrayList<>();
        HybridSimulation.Result result = HybridSimulation.builder("all-twins").quiet(true)
                .minTimeBetweenEvents(1e-6)
                .quantum(q -> {
                    List<QNode> nodes = new ArrayList<>();
                    int id = 0;
                    for (QPUTwinDevice.Summary b : running()) {
                        nodes.add(QPUTwinQNodeFactory.create(id++, client.device(b.id()),
                                new QPUTwinExecutionScheduler(client, b.id(),
                                        QPUTwinExecutionScheduler.Options.defaults().compareWithIdeal(true))));
                    }
                    q.addDatacenter("QPUTwinCloud", nodes);
                    for (QNode node : nodes) {
                        QTask t = q.addQTask(4, 4, 1000, List.of("h", "cx", "measure"), HybridSimulation.line(4), node);
                        t.setAttribute(QPUTwinExecutionScheduler.QASM, CircuitSynthesizer.ghz(4));
                        submitted.add(t);
                    }
                })
                .run();
        assertEquals(running().size(), result.qtasks().size());
        assertTrue(result.allSucceeded());
        for (QTask t : submitted) {
            double fidelity = (Double) t.getAttribute(QPUTwinExecutionScheduler.FIDELITY);
            assertTrue(fidelity > 0.8 && fidelity <= 1.0, "QTask on QNode " + t.getQNodeId() + ": " + fidelity);
            assertTrue((Double) t.getAttribute(QPUTwinExecutionScheduler.HARDWARE_SECONDS) > 0);
        }
    }

    @Test
    void theRepetitionCodeProtectsAgainstTheTwinsNoise() {
        List<String> ids = running().stream().map(QPUTwinDevice.Summary::id).toList();
        assumeTrue(ids.contains("ionq_forte"), "needs the ionq_forte twin");
        RepetitionCodeExperiment.Result d3 = RepetitionCodeExperiment.run(client, "ionq_forte", 3, 5, 20, 8000, 5);
        RepetitionCodeExperiment.Result d5 = RepetitionCodeExperiment.run(client, "ionq_forte", 5, 5, 20, 8000, 5);
        assertTrue(d3.physicalErrorRate() > 0.02, "physical " + d3.physicalErrorRate());
        assertTrue(d3.protects(), d3.toString());
        assertTrue(d5.logicalErrorRate() < d3.logicalErrorRate(), d3.logicalErrorRate() + " vs " + d5.logicalErrorRate());
    }

    @Test
    void everyRunningTwinViolatesTheChshInequality() {
        for (QPUTwinDevice.Summary b : running()) {
            ChshExperiment.Result r = ChshExperiment.run(client, b.id(), 4000, 1, 21);
            assertTrue(r.violatesClassicalBound(), b.id() + " S = " + r.s());
            assertTrue(r.s() <= 2 * Math.sqrt(2) + 4 * r.standardError(), b.id() + " S = " + r.s());
        }
    }
}
