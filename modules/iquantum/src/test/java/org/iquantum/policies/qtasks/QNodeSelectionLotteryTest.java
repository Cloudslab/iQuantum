package org.iquantum.policies.qtasks;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QNodeSelectionLotteryTest {

    private static QNode node(int id, int qv, double clops) {
        List<int[]> edges = new ArrayList<>();
        edges.add(new int[]{0, 1});
        edges.add(new int[]{1, 0});
        return new QNode(id, 8, qv, clops, new ArrayList<>(Arrays.asList("CX", "X")), new QubitTopology(2, edges),
                new QTaskSchedulerSpaceShared());
    }

    /** The quadratic ticket computation of iQuantum, kept verbatim (state and quirks included) as the reference. */
    private static final class Reference {
        double minQv = Double.MAX_VALUE;
        double maxQv = Double.MIN_VALUE;
        double minClops = Double.MAX_VALUE;
        double maxClops = Double.MIN_VALUE;

        int[] tickets(List<QNode> list) {
            int[] out = new int[list.size()];
            for (int i = 0; i < list.size(); i++) {
                out[i] = ticketsFor(list.get(i), list);
            }
            return out;
        }

        int ticketsFor(QNode qNode, List<QNode> list) {
            int identical = 0;
            if (list.size() == 1) {
                return 1;
            }
            for (QNode node : list) {
                minQv = Math.min(minQv, node.getQuantumVolume());
                maxQv = Math.max(maxQv, node.getQuantumVolume());
                minClops = Math.min(minClops, node.getCLOPS());
                maxClops = Math.max(maxClops, node.getCLOPS());
                if (node.getQuantumVolume() == qNode.getQuantumVolume() && node.getCLOPS() == qNode.getCLOPS()) {
                    identical++;
                }
            }
            if (identical > 1) {
                return identical;
            }
            double nq = (qNode.getQuantumVolume() - minQv) / (maxQv - minQv);
            double nc = (qNode.getCLOPS() - minClops) / (maxClops - minClops);
            return (int) Math.round((0.5 * nq + 0.5 * nc) * 99 + 1);
        }
    }

    @Test
    void legacyTicketsAreIdenticalToTheOriginalQuadraticAlgorithm() {
        Random rng = new Random(1);
        for (int round = 0; round < 200; round++) {
            QNodeSelectionLottery lottery = new QNodeSelectionLottery(0.5, 0.5, 7, true);
            Reference reference = new Reference();
            for (int call = 0; call < 5; call++) {           // successive calls share the running bounds
                int n = 1 + rng.nextInt(30);
                List<QNode> list = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    // few distinct values, so identical twins are common
                    list.add(node(i, 1 << (3 + rng.nextInt(5)), 1000.0 * (1 + rng.nextInt(6))));
                }
                int[] expected = reference.tickets(list);
                assertArrayEquals(expected, lottery.tickets(list), "round " + round + " call " + call);
            }
        }
    }

    /** Same quantum volume, different CLOPS: iQuantum gave both 0 tickets and always chose the first. */
    @Test
    void candidatesWithEqualQuantumVolumeAreStillDrawn() {
        List<QNode> list = List.of(node(0, 32, 2600), node(1, 32, 2700));
        QNodeSelectionLottery lottery = new QNodeSelectionLottery(0.5, 0.5, 3, false);
        int[] tickets = lottery.tickets(list);
        assertTrue(tickets[0] > 0 && tickets[1] > tickets[0], Arrays.toString(tickets));
        assertArrayEquals(new int[]{0, 0}, new QNodeSelectionLottery(0.5, 0.5, 3, true).tickets(list),
                "the original divides by zero here");
        int second = 0;
        for (int i = 0; i < 2_000; i++) {
            second += lottery.selectQNode(list).getId();
        }
        assertTrue(second > 1_000, "the higher-CLOPS QNode must win most draws: " + second);
    }

    /** Identical twins next to a different QNode: iQuantum gave the twins 2 tickets each against up to 100. */
    @Test
    void twinsHoldTheTicketsTheirAttributesEarn() {
        // mid-range twins: half-way in quantum volume and in CLOPS, so the formula gives them about 51 tickets
        List<QNode> list = List.of(node(0, 48, 3800), node(1, 48, 3800), node(2, 32, 2600), node(3, 64, 5000));
        int[] fixed = new QNodeSelectionLottery(0.5, 0.5, 3, false).tickets(list);
        assertArrayEquals(new int[]{51, 51, 1, 100}, fixed);
        int[] legacy = new QNodeSelectionLottery(0.5, 0.5, 3, true).tickets(list);
        assertArrayEquals(new int[]{2, 2, 1, 100}, legacy);
    }

    @Test
    void selectionFollowsTheTicketsAndASeedMakesItReproducible() {
        List<QNode> list = List.of(node(0, 8, 1000), node(1, 128, 5000), node(2, 32, 2000));
        QNodeSelectionLottery a = new QNodeSelectionLottery(0.5, 0.5, 42);
        QNodeSelectionLottery b = new QNodeSelectionLottery(0.5, 0.5, 42);
        int[] tickets = new QNodeSelectionLottery(0.5, 0.5, 1).tickets(list);
        int total = Arrays.stream(tickets).sum();
        int[] wins = new int[3];
        int draws = 60_000;
        for (int i = 0; i < draws; i++) {
            QNode pa = a.selectQNode(list);
            assertEquals(pa, b.selectQNode(list));
            wins[pa.getId()]++;
        }
        for (int k = 0; k < 3; k++) {
            double expected = (double) tickets[k] / total;
            double se = Math.sqrt(expected * (1 - expected) / draws);
            assertTrue(Math.abs((double) wins[k] / draws - expected) < 5 * se, "node " + k);
        }
        assertNull(a.selectQNode(List.of()));
    }
}
