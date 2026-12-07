/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qnet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A request for end-to-end entangled pairs between two network nodes, and its outcome.
 * <p>
 * Build one with {@link #between(String, String)} and submit it to a {@link QuantumNetworkEntity}. While the
 * simulation runs, the request accumulates statistics: delivered pairs with their fidelities and latencies,
 * generation attempts, swaps, purifications and discards.
 */
public final class EntanglementRequest {

    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    /** Life cycle of a request. */
    public enum Status {
        /** Not started yet. */
        PENDING,
        /** Generating pairs. */
        ACTIVE,
        /** All requested pairs delivered. */
        COMPLETED,
        /** The deadline passed first. */
        FAILED
    }

    /**
     * One delivered end-to-end pair.
     *
     * @param index    0 for the first pair of the request
     * @param time     the simulated delivery time
     * @param fidelity the fidelity at delivery
     * @param latency  the time since the previous delivery (or since the request started)
     */
    public record DeliveredPair(int index, double time, double fidelity, double latency) {
    }

    private final int id;
    private final String source;
    private final String destination;
    private final int pairs;
    private final double minFidelity;
    private final int purificationRounds;
    private final double cutoffSeconds;
    private final QuantumNetwork.Metric metric;
    private final double startTime;
    private final double deadline;
    private final Object payload;

    private Status status = Status.PENDING;
    private List<String> route = List.of();
    private double startedAt = -1;
    private double completedAt = -1;
    private final List<DeliveredPair> delivered = new ArrayList<>();
    long linkAttempts;
    long linksGenerated;
    long swaps;
    long swapFailures;
    long purifications;
    long purificationFailures;
    long cutoffDiscards;
    long thresholdDiscards;

    private EntanglementRequest(Builder b) {
        this.id = NEXT_ID.getAndIncrement();
        this.source = b.source;
        this.destination = b.destination;
        this.pairs = b.pairs;
        this.minFidelity = b.minFidelity;
        this.purificationRounds = b.purificationRounds;
        this.cutoffSeconds = b.cutoffSeconds;
        this.metric = b.metric;
        this.startTime = b.startTime;
        this.deadline = b.deadline;
        this.payload = b.payload;
        this.maxConsecutiveDiscards = b.maxConsecutiveDiscards;
    }

    private final int maxConsecutiveDiscards;

    /** @return how many below-threshold pairs in a row make the request fail */
    public int getMaxConsecutiveDiscards() {
        return maxConsecutiveDiscards;
    }

    /**
     * @param source      the source node
     * @param destination the destination node
     * @return a builder
     */
    public static Builder between(String source, String destination) {
        return new Builder(source, destination);
    }

    /** Builds an {@link EntanglementRequest}. */
    public static final class Builder {
        private final String source;
        private final String destination;
        private int pairs = 1;
        private double minFidelity = 0.5;
        private int purificationRounds;
        private double cutoffSeconds = Double.POSITIVE_INFINITY;
        private QuantumNetwork.Metric metric = QuantumNetwork.Metric.GENERATION_TIME;
        private double startTime;
        private double deadline = Double.POSITIVE_INFINITY;
        private Object payload;
        private int maxConsecutiveDiscards = 10_000;

        private Builder(String source, String destination) {
            if (source == null || destination == null || source.equals(destination)) {
                throw new IllegalArgumentException("source and destination must be two different nodes");
            }
            this.source = source;
            this.destination = destination;
        }

        /**
         * @param pairs how many end-to-end pairs to deliver
         * @return this builder
         */
        public Builder pairs(int pairs) {
            if (pairs <= 0) {
                throw new IllegalArgumentException("pairs must be positive");
            }
            this.pairs = pairs;
            return this;
        }

        /**
         * @param minFidelity pairs below this fidelity are discarded and regenerated (0.5 by default)
         * @return this builder
         */
        public Builder minFidelity(double minFidelity) {
            if (minFidelity < 0 || minFidelity > 1) {
                throw new IllegalArgumentException("minFidelity must be in [0, 1]");
            }
            this.minFidelity = minFidelity;
            return this;
        }

        /**
         * @param rounds rounds of end-to-end purification (each needs 2 pairs of the round below)
         * @return this builder
         */
        public Builder purification(int rounds) {
            if (rounds < 0 || rounds > 6) {
                throw new IllegalArgumentException("purification rounds must be in [0, 6]");
            }
            this.purificationRounds = rounds;
            return this;
        }

        /**
         * @param seconds stored pairs older than this are discarded and regenerated (none by default)
         * @return this builder
         */
        public Builder cutoff(double seconds) {
            if (!(seconds > 0)) {
                throw new IllegalArgumentException("cutoff must be positive");
            }
            this.cutoffSeconds = seconds;
            return this;
        }

        /**
         * @param metric the routing metric ({@link QuantumNetwork.Metric#GENERATION_TIME} by default)
         * @return this builder
         */
        public Builder metric(QuantumNetwork.Metric metric) {
            this.metric = metric;
            return this;
        }

        /**
         * @param time the simulated start time, for requests submitted before the simulation starts
         * @return this builder
         */
        public Builder startAt(double time) {
            if (time < 0) {
                throw new IllegalArgumentException("start time must be non-negative");
            }
            this.startTime = time;
            return this;
        }

        /**
         * @param time the request fails if its pairs are not all delivered by this simulated time
         * @return this builder
         */
        public Builder deadline(double time) {
            this.deadline = time;
            return this;
        }

        /**
         * The request fails after this many end-to-end pairs in a row fall below the minimum fidelity, which
         * stops requests that the network cannot satisfy (10 000 by default).
         *
         * @param limit the limit
         * @return this builder
         */
        public Builder maxConsecutiveDiscards(int limit) {
            if (limit <= 0) {
                throw new IllegalArgumentException("limit must be positive");
            }
            this.maxConsecutiveDiscards = limit;
            return this;
        }

        /**
         * @param payload any object to carry along (for example the QTask waiting for the pairs)
         * @return this builder
         */
        public Builder payload(Object payload) {
            this.payload = payload;
            return this;
        }

        /** @return the request */
        public EntanglementRequest build() {
            return new EntanglementRequest(this);
        }
    }

    // ------------------------------------------------------------------ specification

    /** @return the request id */
    public int getId() {
        return id;
    }

    /** @return the source node */
    public String getSource() {
        return source;
    }

    /** @return the destination node */
    public String getDestination() {
        return destination;
    }

    /** @return the number of pairs requested */
    public int getPairs() {
        return pairs;
    }

    /** @return the minimum delivered fidelity */
    public double getMinFidelity() {
        return minFidelity;
    }

    /** @return the rounds of end-to-end purification */
    public int getPurificationRounds() {
        return purificationRounds;
    }

    /** @return the memory cutoff */
    public double getCutoffSeconds() {
        return cutoffSeconds;
    }

    /** @return the routing metric */
    public QuantumNetwork.Metric getMetric() {
        return metric;
    }

    /** @return the requested start time */
    public double getStartTime() {
        return startTime;
    }

    /** @return the deadline */
    public double getDeadline() {
        return deadline;
    }

    /** @return the payload, or {@code null} */
    public Object getPayload() {
        return payload;
    }

    // ------------------------------------------------------------------ outcome

    /** @return the status */
    public Status getStatus() {
        return status;
    }

    /** @return whether all pairs were delivered */
    public boolean isCompleted() {
        return status == Status.COMPLETED;
    }

    /** @return whether the request is over (completed or failed) */
    public boolean isFinished() {
        return status == Status.COMPLETED || status == Status.FAILED;
    }

    /** @return the route used */
    public List<String> getRoute() {
        return route;
    }

    /** @return when generation started */
    public double getStartedAt() {
        return startedAt;
    }

    /** @return when the request finished ({@code -1} while running) */
    public double getCompletedAt() {
        return completedAt;
    }

    /** @return the delivered pairs */
    public List<DeliveredPair> getDelivered() {
        return Collections.unmodifiableList(delivered);
    }

    /** @return link-level generation attempts */
    public long getLinkAttempts() {
        return linkAttempts;
    }

    /** @return link-level pairs heralded */
    public long getLinksGenerated() {
        return linksGenerated;
    }

    /** @return entanglement swaps attempted */
    public long getSwaps() {
        return swaps;
    }

    /** @return entanglement swaps that failed */
    public long getSwapFailures() {
        return swapFailures;
    }

    /** @return purification rounds attempted */
    public long getPurifications() {
        return purifications;
    }

    /** @return purification rounds that failed */
    public long getPurificationFailures() {
        return purificationFailures;
    }

    /** @return pairs discarded because they were stored longer than the cutoff */
    public long getCutoffDiscards() {
        return cutoffDiscards;
    }

    /** @return end-to-end pairs discarded for falling below the minimum fidelity */
    public long getThresholdDiscards() {
        return thresholdDiscards;
    }

    /** @return the mean fidelity of the delivered pairs ({@code NaN} if none) */
    public double getMeanFidelity() {
        return delivered.stream().mapToDouble(DeliveredPair::fidelity).average().orElse(Double.NaN);
    }

    /** @return the time from start to finish ({@code NaN} while running) */
    public double getDuration() {
        return completedAt < 0 ? Double.NaN : completedAt - startedAt;
    }

    /** @return delivered pairs per second over the request's lifetime */
    public double getRate() {
        double d = getDuration();
        return d > 0 ? delivered.size() / d : Double.NaN;
    }

    /**
     * @return the asymptotic BBM92 secret-key rate (bits per second) the delivered pairs would give, with half
     * of the pairs lost to basis sifting
     */
    public double getSecretKeyRate() {
        double rate = getRate();
        return Double.isNaN(rate) ? Double.NaN
                : rate * 0.5 * EntanglementPhysics.secretKeyFraction(getMeanFidelity());
    }

    // ------------------------------------------------------------------ updates from the network entity

    void start(double now, List<String> route) {
        this.status = Status.ACTIVE;
        this.startedAt = now;
        this.route = List.copyOf(route);
    }

    void deliver(double now, double fidelity) {
        double since = delivered.isEmpty() ? startedAt : delivered.get(delivered.size() - 1).time();
        delivered.add(new DeliveredPair(delivered.size(), now, fidelity, now - since));
    }

    void finish(double now, boolean completed) {
        this.status = completed ? Status.COMPLETED : Status.FAILED;
        this.completedAt = now;
    }

    @Override
    public String toString() {
        return String.format("Request #%d %s->%s %d/%d pairs, %s", id, source, destination, delivered.size(), pairs,
                status);
    }
}
