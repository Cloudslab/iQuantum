package org.iquantum.qnet;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuantumNetworkTest {

    @BeforeAll
    static void quiet() {
        Log.setDisabled(true);
    }

    @AfterAll
    static void loud() {
        Log.setDisabled(false);
    }

    /** Runs one network on its own and returns its requests once the simulation is over. */
    private static List<EntanglementRequest> run(QuantumNetwork net, long seed, EntanglementRequest... requests) {
        CloudSim.init(1, Calendar.getInstance(), false);
        QuantumNetworkEntity entity = new QuantumNetworkEntity("QNet", net, seed);
        for (EntanglementRequest r : requests) {
            entity.submit(r);
        }
        CloudSim.startSimulation();
        CloudSim.stopSimulation();
        assertTrue(entity.isIdle());
        return entity.getRequests();
    }

    // ------------------------------------------------------------------ physics

    @Test
    void wernerStatesBehaveAsExpected() {
        assertEquals(0.9, EntanglementPhysics.fidelity(EntanglementPhysics.werner(0.9)), 1e-12);
        assertEquals(1.0, EntanglementPhysics.swap(1.0, 1.0, 1.0), 1e-12);
        // F1·F2 + (1-F1)(1-F2)/3 for perfect swaps
        assertEquals(0.9 * 0.9 + 0.1 * 0.1 / 3, EntanglementPhysics.swap(0.9, 0.9, 1.0), 1e-12);
        assertTrue(EntanglementPhysics.swap(0.9, 0.9, 0.95) < EntanglementPhysics.swap(0.9, 0.9, 1.0));
        assertTrue(EntanglementPhysics.purify(0.8, 0.8) > 0.8);
        double ps = EntanglementPhysics.purificationSuccess(0.8, 0.8);
        assertTrue(ps > 0.5 && ps < 1);
        assertEquals(0.9, EntanglementPhysics.decohere(0.9, 0, 1, 1), 1e-12);
        assertTrue(EntanglementPhysics.decohere(0.9, 0.5, 1, 1) < 0.9);
        assertEquals(0.25, EntanglementPhysics.decohere(0.9, 1e6, 1, 1), 1e-9);
        assertEquals(1.0, EntanglementPhysics.teleportationFidelity(1.0), 1e-12);
        assertEquals(1.0, EntanglementPhysics.secretKeyFraction(1.0), 1e-12);
        assertEquals(0.0, EntanglementPhysics.secretKeyFraction(0.8), 1e-12);   // QBER above 11%
        assertEquals(0.1 * 0.81, EntanglementPhysics.linkSuccessProbability(50, 0.2, 0.9), 1e-12);
        assertEquals(2.5e-4, EntanglementPhysics.attemptTime(50, 1e6), 1e-15);
    }

    // ------------------------------------------------------------------ topology and routing

    @Test
    void routingFollowsTheChosenMetric() {
        QuantumNetwork net = new QuantumNetwork();
        for (String n : List.of("A", "B", "C", "D", "E")) {
            net.addNode(QuantumNetwork.Node.of(n, 1.0));
        }
        net.addChannel(QuantumNetwork.Channel.fibre("A", "D", 120));      // one long hop
        net.addChannel(QuantumNetwork.Channel.fibre("A", "B", 20));
        net.addChannel(QuantumNetwork.Channel.fibre("B", "C", 20));
        net.addChannel(QuantumNetwork.Channel.fibre("C", "D", 20));
        assertEquals(List.of("A", "D"), net.route("A", "D", QuantumNetwork.Metric.HOPS));
        assertEquals(List.of("A", "B", "C", "D"), net.route("A", "D", QuantumNetwork.Metric.DISTANCE));
        assertEquals(List.of("A", "B", "C", "D"), net.route("A", "D", QuantumNetwork.Metric.GENERATION_TIME));
        assertEquals(List.of("A", "D"), net.route("A", "D", QuantumNetwork.Metric.FIDELITY));
        assertThrows(IllegalArgumentException.class, () -> net.route("A", "E", QuantumNetwork.Metric.HOPS));
        assertThrows(IllegalArgumentException.class, () -> net.addChannel(QuantumNetwork.Channel.fibre("A", "B", 1)));
        assertThrows(IllegalArgumentException.class, () -> net.addNode(QuantumNetwork.Node.of("A", 1.0)));
    }

    // ------------------------------------------------------------------ protocol

    @Test
    void aDirectLinkDeliversFreshPairsAtTheExpectedRate() {
        QuantumNetwork net = QuantumNetwork.repeaterChain(50, 0, 1.0);
        EntanglementRequest r = EntanglementRequest.between("A", "B").pairs(400).build();
        run(net, 3, r);
        assertTrue(r.isCompleted());
        assertEquals(400, r.getDelivered().size());
        assertEquals(0.98, r.getMeanFidelity(), 1e-12);      // consumed the instant it is heralded
        double expected = 1.0 / net.channels().get(0).expectedGenerationTime();
        assertEquals(expected, r.getRate(), expected * 0.15);
        assertEquals(0, r.getSwaps());
        assertTrue(r.getLinkAttempts() >= 400);
    }

    @Test
    void repeatersBeatDirectTransmissionOverLongDistances() {
        EntanglementRequest direct = EntanglementRequest.between("A", "B").pairs(10).build();
        run(QuantumNetwork.repeaterChain(200, 0, 1.0), 5, direct);
        EntanglementRequest relayed = EntanglementRequest.between("A", "B").pairs(10).build();
        run(QuantumNetwork.repeaterChain(200, 3, 1.0), 5, relayed);
        assertTrue(direct.isCompleted() && relayed.isCompleted());
        assertTrue(relayed.getRate() > 50 * direct.getRate(),
                "relayed " + relayed.getRate() + " vs direct " + direct.getRate());
        assertEquals(List.of("A", "R1", "R2", "R3", "B"), relayed.getRoute());
        assertTrue(relayed.getSwaps() >= 30);
        assertTrue(relayed.getMeanFidelity() < direct.getMeanFidelity());      // swaps and storage cost fidelity
        assertTrue(relayed.getMeanFidelity() > 0.9);
    }

    @Test
    void shortLivedMemoriesNeedACutoff() {
        QuantumNetwork poor = QuantumNetwork.repeaterChain(100, 1, 0.002);
        EntanglementRequest noCutoff = EntanglementRequest.between("A", "B").pairs(50).minFidelity(0.0).build();
        run(poor, 9, noCutoff);
        EntanglementRequest withCutoff = EntanglementRequest.between("A", "B").pairs(50).minFidelity(0.0)
                .cutoff(0.0005).build();
        run(QuantumNetwork.repeaterChain(100, 1, 0.002), 9, withCutoff);
        assertTrue(withCutoff.getCutoffDiscards() > 0);
        assertTrue(withCutoff.getMeanFidelity() > noCutoff.getMeanFidelity(),
                withCutoff.getMeanFidelity() + " vs " + noCutoff.getMeanFidelity());
        assertTrue(withCutoff.getDuration() > noCutoff.getDuration());       // fidelity costs rate
    }

    @Test
    void theFidelityThresholdDiscardsBadPairs() {
        // 20 ms memories: a pair stays above 0.9 only if the two links herald within about half a millisecond
        EntanglementRequest strict = EntanglementRequest.between("A", "B").pairs(20).minFidelity(0.9).build();
        run(QuantumNetwork.repeaterChain(100, 1, 0.02), 13, strict);
        assertTrue(strict.isCompleted());
        assertTrue(strict.getThresholdDiscards() > 0);
        assertTrue(strict.getDelivered().stream().allMatch(p -> p.fidelity() >= 0.9));
    }

    @Test
    void anUnreachableFidelityFailsInsteadOfRunningForever() {
        // 2 ms memories: the swap's classical signalling alone pushes every pair below 0.9
        EntanglementRequest impossible = EntanglementRequest.between("A", "B").pairs(1).minFidelity(0.9)
                .maxConsecutiveDiscards(200).build();
        run(QuantumNetwork.repeaterChain(100, 1, 0.002), 13, impossible);
        assertEquals(EntanglementRequest.Status.FAILED, impossible.getStatus());
        assertEquals(200, impossible.getThresholdDiscards());
        assertTrue(impossible.getDelivered().isEmpty());
    }

    @Test
    void purificationRaisesTheFidelity() {
        QuantumNetwork net = new QuantumNetwork();
        net.addNode(QuantumNetwork.Node.of("A", 10.0)).addNode(QuantumNetwork.Node.of("B", 10.0));
        net.addChannel(new QuantumNetwork.Channel("A", "B", 20, 0.2, 1e6, 0.85, 0.9));
        EntanglementRequest raw = EntanglementRequest.between("A", "B").pairs(100).build();
        run(net, 17, raw);
        EntanglementRequest purified = EntanglementRequest.between("A", "B").pairs(100).purification(2).build();
        run(net, 17, purified);
        assertEquals(0.85, raw.getMeanFidelity(), 1e-6);
        assertTrue(purified.getMeanFidelity() > 0.9, "purified " + purified.getMeanFidelity());
        assertTrue(purified.getPurifications() >= 300);         // at least 3 rounds per delivered pair
        assertTrue(purified.getLinksGenerated() > 3 * raw.getLinksGenerated());
        assertTrue(purified.getSecretKeyRate() > 0);
    }

    @Test
    void requestsMissingTheirDeadlineFail() {
        EntanglementRequest late = EntanglementRequest.between("A", "B").pairs(1_000).deadline(0.01).build();
        run(QuantumNetwork.repeaterChain(300, 0, 1.0), 1, late);
        assertEquals(EntanglementRequest.Status.FAILED, late.getStatus());
        assertEquals(0.01, late.getCompletedAt(), 1e-9);
        assertTrue(late.getDelivered().size() < 1_000);
    }

    @Test
    void requestsSharingAChannelQueueForIt() {
        EntanglementRequest alone = EntanglementRequest.between("A", "B").pairs(100).build();
        run(QuantumNetwork.repeaterChain(50, 0, 1.0), 21, alone);
        EntanglementRequest first = EntanglementRequest.between("A", "B").pairs(100).build();
        EntanglementRequest second = EntanglementRequest.between("B", "A").pairs(100).build();
        run(QuantumNetwork.repeaterChain(50, 0, 1.0), 21, first, second);
        assertTrue(first.isCompleted() && second.isCompleted());
        double together = Math.max(first.getCompletedAt(), second.getCompletedAt());
        assertTrue(together > 1.5 * alone.getCompletedAt(), together + " vs " + alone.getCompletedAt());
    }

    @Test
    void anUnreachableDestinationFailsTheRequest() {
        QuantumNetwork net = new QuantumNetwork();
        net.addNode(QuantumNetwork.Node.of("A", 1)).addNode(QuantumNetwork.Node.of("B", 1));
        EntanglementRequest r = EntanglementRequest.between("A", "B").build();
        run(net, 1, r);
        assertEquals(EntanglementRequest.Status.FAILED, r.getStatus());
    }

    // ------------------------------------------------------------------ hybrid integration

    @Test
    void aNetworkOnlyHybridSimulation() {
        HybridSimulation.Result result = HybridSimulation.builder("qnet").quiet(true)
                .network(n -> {
                    n.addNode("Alice", 1.0).addNode("Repeater", 1.0).addNode("Bob", 1.0);
                    n.connect("Alice", "Repeater", 40).connect("Repeater", "Bob", 40);
                    n.request("Alice", "Bob", 25);
                })
                .run();
        assertEquals(HybridSimulation.Mode.NETWORK, result.mode());
        assertEquals(1, result.entanglementRequests().size());
        assertTrue(result.allSucceeded());
        assertEquals(25, result.entanglementRequests().get(0).getDelivered().size());
    }

    /** Duration of one 40 + 40 km request for 25 pairs with the given network seed (null: the default seed). */
    private static double networkDuration(Long seed) {
        HybridSimulation.Result result = HybridSimulation.builder("qnet-seed").quiet(true)
                .network(n -> {
                    if (seed != null) {
                        n.seed(seed);
                    }
                    n.addNode("Alice", 1.0).addNode("Repeater", 1.0).addNode("Bob", 1.0);
                    n.connect("Alice", "Repeater", 40).connect("Repeater", "Bob", 40);
                    n.request("Alice", "Bob", 25);
                })
                .run();
        assertTrue(result.allSucceeded());
        return result.entanglementRequests().get(0).getDuration();
    }

    @Test
    void theNetworkSeedChangesTheRunAndRepeatsIt() {
        assertEquals(networkDuration(null), networkDuration(1L), 0.0);      // the default seed is 1
        assertEquals(networkDuration(7L), networkDuration(7L), 0.0);        // the same seed repeats the run
        assertTrue(networkDuration(7L) != networkDuration(8L));             // another seed gives another run
    }

    @Test
    void deliveredEntanglementCanTriggerQuantumWork() {
        List<Double> started = new ArrayList<>();
        HybridSimulation.Result result = HybridSimulation.builder("distributed").quiet(true)
                .quantum(q -> q.addDatacenter("QDC-Bob", q.newNode(7, 32, 2000)))
                .network(n -> {
                    n.addNode("Alice", 1.0).addNode("Bob", 1.0);
                    n.connect("Alice", "Bob", 30);
                    n.request("Alice", "Bob", 10);
                })
                .onEntanglementFinished((req, session) -> {
                    started.add(session.now());
                    // the teleported qubits are processed on Bob's QPU once all pairs arrived
                    session.quantum().addQTask(3, 20, 1000);
                })
                .run();
        assertEquals(HybridSimulation.Mode.HYBRID, result.mode());
        assertEquals(1, started.size());
        assertEquals(1, result.qtasks().size());
        assertEquals(QTask.SUCCESS, result.qtasks().get(0).getQTaskStatus());
        assertTrue(result.qtasks().get(0).getExecStartTime() >= started.get(0));
        assertTrue(result.allSucceeded());
        assertFalse(result.entanglementRequests().isEmpty());
    }
}
