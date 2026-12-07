package org.iquantum.policies.qtasks;

import org.iquantum.backends.quantum.QNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Lottery selection of a QNode: every candidate holds tickets that grow with its normalised quantum volume and
 * CLOPS (1 to 100 tickets), candidates with identical quantum volume and CLOPS hold as many tickets as there are
 * such twins, and a uniformly drawn ticket picks the winner.
 * <p>
 * The tickets of all candidates are computed in one pass over the list (the earlier implementation rescanned the
 * whole list for every candidate, quadratic in the number of QNodes), with the same ticket values: the
 * normalisation bounds are running minima and maxima over every list this instance has seen. Without a seed the
 * draw is unseeded, as before; a seed makes placement reproducible.
 * <p>
 * Two of iQuantum's ticket rules are corrected. (1) When all candidates share one attribute value (for example the
 * same quantum volume) that attribute now gives everyone full weight; iQuantum divided by zero there, so every
 * candidate got 0 tickets and the first QNode received every QTask. (2) A QNode with an identical twin now holds the
 * tickets its attributes earn; iQuantum gave it only as many tickets as it has twins, so twins were almost never
 * chosen. The original rules stay available ({@code -Diquantum.legacyLottery=true} or the {@code legacy} constructor
 * argument) to reproduce iQuantum's results exactly.
 */
public class QNodeSelectionLottery {

    double weightQuantumVolume = 0.5;  // Weight for quantumVolume
    double weightClops = 0.5;          // Weight for clops
    double minQuantumVolume = Double.MAX_VALUE;
    double maxQuantumVolume = Double.MIN_VALUE;
    double minClops = Double.MAX_VALUE;
    double maxClops = Double.MIN_VALUE;
    private final Random random;
    private final boolean legacy;

    /** System property that selects iQuantum's original ticket rules (for exact reproduction of iQuantum results). */
    public static final String LEGACY_PROPERTY = "iquantum.legacyLottery";

    public QNodeSelectionLottery(double weightQuantumVolume, double weightClops) {
        this(weightQuantumVolume, weightClops, new Random(), Boolean.getBoolean(LEGACY_PROPERTY));
    }

    /**
     * @param weightQuantumVolume weight of the quantum volume
     * @param weightClops         weight of CLOPS
     * @param seed                seed of the draw, for reproducible placement
     */
    public QNodeSelectionLottery(double weightQuantumVolume, double weightClops, long seed) {
        this(weightQuantumVolume, weightClops, new Random(seed), Boolean.getBoolean(LEGACY_PROPERTY));
    }

    /**
     * @param weightQuantumVolume weight of the quantum volume
     * @param weightClops         weight of CLOPS
     * @param seed                seed of the draw
     * @param legacy              iQuantum's original ticket rules instead of the corrected ones
     */
    public QNodeSelectionLottery(double weightQuantumVolume, double weightClops, long seed, boolean legacy) {
        this(weightQuantumVolume, weightClops, new Random(seed), legacy);
    }

    private QNodeSelectionLottery(double weightQuantumVolume, double weightClops, Random random, boolean legacy) {
        this.weightQuantumVolume = weightQuantumVolume;
        this.weightClops = weightClops;
        this.random = random;
        this.legacy = legacy;
    }

    /** @return whether this lottery uses iQuantum's original ticket rules */
    public boolean isLegacy() {
        return legacy;
    }

    /**
     * Selects a QNode from a list of QNodes using a lottery algorithm.
     * @param qNodeList list of QNodes
     * @return selected QNode, or null if the list is empty
     */
    public QNode selectQNode(List<? extends QNode> qNodeList) {
        int[] tickets = tickets(qNodeList);
        int totalTickets = 0;
        for (int t : tickets) {
            totalTickets += t;
        }
        int randomTicket = generateRandomTicket(totalTickets);
        int cumulativeTickets = 0;
        for (int i = 0; i < tickets.length; i++) {
            cumulativeTickets += tickets[i];
            if (cumulativeTickets >= randomTicket) {
                return qNodeList.get(i);
            }
        }
        return null; // No QNode selected
    }

    /**
     * @param qNodeList the candidates
     * @return the tickets of every candidate, in list order
     */
    int[] tickets(List<? extends QNode> qNodeList) {
        int n = qNodeList.size();
        int[] tickets = new int[n];
        if (n == 1) {
            // If there is only one QNode, return a default or fallback number of tickets
            tickets[0] = 1;
            return tickets;
        }
        Map<Key, Integer> identical = new HashMap<>();
        for (QNode node : qNodeList) {
            double quantumVolume = node.getQuantumVolume();
            double clops = node.getCLOPS();
            minQuantumVolume = Math.min(minQuantumVolume, quantumVolume);
            maxQuantumVolume = Math.max(maxQuantumVolume, quantumVolume);
            minClops = Math.min(minClops, clops);
            maxClops = Math.max(maxClops, clops);
            identical.merge(new Key(quantumVolume, clops), 1, Integer::sum);
        }
        for (int i = 0; i < n; i++) {
            QNode qNode = qNodeList.get(i);
            int numIdenticalNodes = identical.get(new Key(qNode.getQuantumVolume(), qNode.getCLOPS()));
            if (legacy && numIdenticalNodes > 1) {
                // iQuantum: a QNode with an identical twin holds as many tickets as there are twins (2, 3, ...),
                // far fewer than the 1-100 of the others, so twins were almost never chosen next to other QNodes
                // If there are multiple identical nodes, they all hold that many tickets
                tickets[i] = numIdenticalNodes;
                continue;
            }
            // Normalize the quantumVolume and clops values to a range between 0 and 1
            double normalizedQuantumVolume = normalizeValue(qNode.getQuantumVolume(), minQuantumVolume, maxQuantumVolume);
            double normalizedClops = normalizeValue(qNode.getCLOPS(), minClops, maxClops);
            double weightedSum = (weightQuantumVolume * normalizedQuantumVolume) + (weightClops * normalizedClops);
            // Scale the weighted sum to the range of tickets, 1 to 100
            int minTickets = 1;
            int maxTickets = 100;
            tickets[i] = (int) Math.round((weightedSum * (maxTickets - minTickets)) + minTickets);
        }
        return tickets;
    }

    private record Key(double quantumVolume, double clops) {
    }

    private double normalizeValue(double value, double minValue, double maxValue) {
        // An attribute with no spread (all candidates equal on it) gives every candidate the same, full weight.
        // iQuantum divided by zero here: every candidate got NaN, hence 0 tickets, and the first QNode always won.
        if (maxValue == minValue && !legacy) {
            return 1.0;
        }
        // Normalize value between 0 and 1 using linear scaling
        return (value - minValue) / (maxValue - minValue);
    }

    private int generateRandomTicket(int totalTickets) {
        if (totalTickets == 1) {
            return 1; // If there is only one ticket, return 1
        } else if (totalTickets <= 0) {
            return 0; // If there are no tickets, return 0
        }
        return random.nextInt(totalTickets) + 1; // Generate a random ticket between 1 and totalTickets
    }
}
