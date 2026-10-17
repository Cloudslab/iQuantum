/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qnet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The topology of a quantum network: nodes with quantum memories, joined by optical-fibre channels that generate
 * entangled pairs. Also routes requests over the topology.
 */
public final class QuantumNetwork {

    /**
     * A network node: an end node or a repeater.
     *
     * @param name                 unique name
     * @param memoryCoherenceSeconds coherence time of its quantum memories (infinite for a perfect memory)
     * @param swapSuccess          probability that a Bell-state measurement (entanglement swap) succeeds
     * @param swapFactor           Werner factor of a successful swap (1 for a perfect measurement)
     */
    public record Node(String name, double memoryCoherenceSeconds, double swapSuccess, double swapFactor) {
        public Node {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("node name must not be blank");
            }
            if (!(memoryCoherenceSeconds > 0)) {
                throw new IllegalArgumentException("memory coherence time must be positive");
            }
            if (swapSuccess <= 0 || swapSuccess > 1 || swapFactor < 0 || swapFactor > 1) {
                throw new IllegalArgumentException("swap success must be in (0, 1] and swap factor in [0, 1]");
            }
        }

        /**
         * A node with perfect swaps.
         *
         * @param name                   unique name
         * @param memoryCoherenceSeconds memory coherence time
         * @return the node
         */
        public static Node of(String name, double memoryCoherenceSeconds) {
            return new Node(name, memoryCoherenceSeconds, 1.0, 1.0);
        }
    }

    /**
     * An optical-fibre channel that heralds entangled pairs between two nodes.
     *
     * @param a                  one end
     * @param b                  the other end
     * @param lengthKm           fibre length
     * @param attenuationDbPerKm fibre loss (0.2 dB/km at 1550 nm)
     * @param attemptRateHz      source repetition rate
     * @param sourceFidelity     fidelity of a freshly heralded pair
     * @param detectorEfficiency single-photon detection efficiency
     */
    public record Channel(String a, String b, double lengthKm, double attenuationDbPerKm, double attemptRateHz,
                          double sourceFidelity, double detectorEfficiency) {
        public Channel {
            if (a.equals(b)) {
                throw new IllegalArgumentException("a channel needs two different ends");
            }
            if (lengthKm < 0 || attenuationDbPerKm < 0 || !(attemptRateHz > 0)) {
                throw new IllegalArgumentException("length and attenuation must be non-negative, rate positive");
            }
            if (sourceFidelity <= 0.25 || sourceFidelity > 1 || detectorEfficiency <= 0 || detectorEfficiency > 1) {
                throw new IllegalArgumentException("source fidelity must be in (1/4, 1], efficiency in (0, 1]");
            }
        }

        /**
         * A telecom fibre channel: 0.2 dB/km, 1 MHz source, fidelity 0.98, 90% detectors.
         *
         * @param a        one end
         * @param b        the other end
         * @param lengthKm fibre length
         * @return the channel
         */
        public static Channel fibre(String a, String b, double lengthKm) {
            return new Channel(a, b, lengthKm, 0.2, 1e6, 0.98, 0.9);
        }

        /** @return the probability that one attempt heralds a pair */
        public double successProbability() {
            return EntanglementPhysics.linkSuccessProbability(lengthKm, attenuationDbPerKm, detectorEfficiency);
        }

        /** @return the duration of one attempt */
        public double attemptTime() {
            return EntanglementPhysics.attemptTime(lengthKm, attemptRateHz);
        }

        /** @return the mean time to herald one pair */
        public double expectedGenerationTime() {
            return attemptTime() / successProbability();
        }

        /**
         * @param name one end
         * @return the other end
         */
        public String other(String name) {
            return a.equals(name) ? b : a;
        }
    }

    /** What a route minimises. */
    public enum Metric {
        /** Number of channels. */
        HOPS,
        /** Total fibre length. */
        DISTANCE,
        /** Sum of the channels' mean pair-generation times. */
        GENERATION_TIME,
        /** Loss of Werner parameter across the swaps (maximises the end-to-end fidelity, ignoring storage). */
        FIDELITY
    }

    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final List<Channel> channels = new ArrayList<>();
    private final Map<String, List<Channel>> adjacency = new HashMap<>();

    /**
     * @param node the node to add
     * @return this network
     */
    public QuantumNetwork addNode(Node node) {
        if (nodes.putIfAbsent(node.name(), node) != null) {
            throw new IllegalArgumentException("duplicate node " + node.name());
        }
        adjacency.put(node.name(), new ArrayList<>());
        return this;
    }

    /**
     * @param channel the channel to add; both ends must exist
     * @return this network
     */
    public QuantumNetwork addChannel(Channel channel) {
        if (!nodes.containsKey(channel.a()) || !nodes.containsKey(channel.b())) {
            throw new IllegalArgumentException("unknown node in channel " + channel.a() + "-" + channel.b());
        }
        if (findChannel(channel.a(), channel.b()) != null) {
            throw new IllegalArgumentException("duplicate channel " + channel.a() + "-" + channel.b());
        }
        channels.add(channel);
        adjacency.get(channel.a()).add(channel);
        adjacency.get(channel.b()).add(channel);
        return this;
    }

    /**
     * @param name a node name
     * @return the node
     */
    public Node node(String name) {
        Node n = nodes.get(name);
        if (n == null) {
            throw new IllegalArgumentException("unknown node " + name);
        }
        return n;
    }

    /** @return the nodes, in insertion order */
    public List<Node> nodes() {
        return List.copyOf(nodes.values());
    }

    /** @return the channels, in insertion order */
    public List<Channel> channels() {
        return Collections.unmodifiableList(channels);
    }

    /**
     * @param a one end
     * @param b the other end
     * @return the channel between them, or {@code null}
     */
    public Channel findChannel(String a, String b) {
        for (Channel c : adjacency.getOrDefault(a, List.of())) {
            if (c.other(a).equals(b)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Builds a linear repeater chain {@code A - R1 - ... - Rk - B} of equally spaced telecom fibre links.
     *
     * @param totalKm                end-to-end distance
     * @param repeaters              number of repeaters
     * @param memoryCoherenceSeconds memory coherence time of every node
     * @return the network; the end nodes are named {@code A} and {@code B}
     */
    public static QuantumNetwork repeaterChain(double totalKm, int repeaters, double memoryCoherenceSeconds) {
        if (repeaters < 0) {
            throw new IllegalArgumentException("repeaters must be non-negative");
        }
        QuantumNetwork net = new QuantumNetwork();
        List<String> names = new ArrayList<>();
        names.add("A");
        for (int i = 1; i <= repeaters; i++) {
            names.add("R" + i);
        }
        names.add("B");
        for (String n : names) {
            net.addNode(Node.of(n, memoryCoherenceSeconds));
        }
        double hop = totalKm / (repeaters + 1);
        for (int i = 0; i + 1 < names.size(); i++) {
            net.addChannel(Channel.fibre(names.get(i), names.get(i + 1), hop));
        }
        return net;
    }

    /**
     * Finds the best route with Dijkstra's algorithm.
     *
     * @param from   the source node
     * @param to     the destination node
     * @param metric what to minimise
     * @return the node names along the route, from {@code from} to {@code to}
     * @throws IllegalArgumentException if the nodes are not connected
     */
    public List<String> route(String from, String to, Metric metric) {
        node(from);
        node(to);
        Map<String, Double> dist = new HashMap<>();
        Map<String, String> prev = new HashMap<>();
        PriorityQueue<Map.Entry<String, Double>> queue = new PriorityQueue<>(Map.Entry.comparingByValue());
        dist.put(from, 0.0);
        queue.add(Map.entry(from, 0.0));
        while (!queue.isEmpty()) {
            Map.Entry<String, Double> e = queue.poll();
            String u = e.getKey();
            if (e.getValue() > dist.get(u)) {
                continue;
            }
            if (u.equals(to)) {
                break;
            }
            for (Channel c : adjacency.get(u)) {
                String v = c.other(u);
                double alt = dist.get(u) + cost(c, v, metric);
                if (alt < dist.getOrDefault(v, Double.POSITIVE_INFINITY)) {
                    dist.put(v, alt);
                    prev.put(v, u);
                    queue.add(Map.entry(v, alt));
                }
            }
        }
        if (!dist.containsKey(to)) {
            throw new IllegalArgumentException("no route from " + from + " to " + to);
        }
        List<String> path = new ArrayList<>();
        for (String at = to; at != null; at = prev.get(at)) {
            path.add(at);
        }
        Collections.reverse(path);
        return path;
    }

    private double cost(Channel c, String towards, Metric metric) {
        return switch (metric) {
            case HOPS -> 1.0;
            case DISTANCE -> c.lengthKm();
            case GENERATION_TIME -> c.expectedGenerationTime();
            case FIDELITY -> {
                double w = EntanglementPhysics.werner(c.sourceFidelity()) * node(towards).swapFactor();
                yield -Math.log(Math.max(w, 1e-12));
            }
        };
    }
}
