/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qnet;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Simulates entanglement distribution over a {@link QuantumNetwork} on the CloudSim clock, so quantum-network
 * events interleave with classical cloud and quantum computing events of the same simulation.
 * <p>
 * Each request is routed, then every channel on its route heralds a link-level pair: the number of attempts is
 * geometric in the channel's success probability, and a channel serves one generation at a time (requests
 * sharing a channel queue). Adjacent entangled segments are swapped as soon as both are ready ("swap ASAP"); a
 * swap needs the classical signal to reach the segment ends, succeeds with the repeater's Bell-measurement
 * probability, and multiplies the Werner parameters. Stored pairs depolarize with the memories' coherence time
 * and are discarded after the request's cutoff. End-to-end pairs are optionally purified (BBPSSW, nested
 * rounds), checked against the minimum fidelity, and delivered.
 */
public class QuantumNetworkEntity extends SimEntity {

    /** The entity's own event tags. */
    public enum Tag implements CloudSimTags {
        /** Start a request. */
        START_REQUEST,
        /** A channel heralded a pair. */
        LINK_HERALDED,
        /** An entanglement swap completed. */
        SWAP_DONE,
        /** A purification round completed. */
        PURIFY_DONE,
        /** A stored segment reached the cutoff. */
        CUTOFF,
        /** A request reached its deadline. */
        DEADLINE
    }

    private static final class Segment {
        final Session session;
        final int from;
        final int to;
        final double fidelity;
        final double t0;
        boolean busy;
        boolean alive = true;

        Segment(Session session, int from, int to, double fidelity, double t0) {
            this.session = session;
            this.from = from;
            this.to = to;
            this.fidelity = fidelity;
            this.t0 = t0;
        }
    }

    private static final class Session {
        final EntanglementRequest request;
        final QuantumNetwork.Node[] nodes;
        final QuantumNetwork.Channel[] hops;
        final double[] prefixKm;
        final Segment[] owner;
        final boolean[] generating;
        final List<List<double[]>> purifyLevels = new ArrayList<>();   // {fidelity, t0}
        int consecutiveDiscards;
        boolean done;

        Session(EntanglementRequest request, QuantumNetwork.Node[] nodes, QuantumNetwork.Channel[] hops) {
            this.request = request;
            this.nodes = nodes;
            this.hops = hops;
            this.owner = new Segment[hops.length];
            this.generating = new boolean[hops.length];
            this.prefixKm = new double[hops.length + 1];
            for (int i = 0; i < hops.length; i++) {
                prefixKm[i + 1] = prefixKm[i] + hops[i].lengthKm();
            }
            for (int i = 0; i <= request.getPurificationRounds(); i++) {
                purifyLevels.add(new ArrayList<>());
            }
        }

        double km(int fromHop, int toHop) {
            return prefixKm[toHop + 1] - prefixKm[fromHop];
        }
    }

    private record LinkJob(Session session, int hop, QuantumNetwork.Channel channel) {
    }

    private record SwapOp(Segment left, Segment right) {
    }

    private record PurifyOp(Session session, int level, double f1, double f2) {
    }

    private static final class ChannelQueue {
        final Deque<LinkJob> jobs = new ArrayDeque<>();
        boolean busy;
    }

    private final QuantumNetwork network;
    private final Random rng;
    private final Map<QuantumNetwork.Channel, ChannelQueue> queues = new HashMap<>();
    private final List<EntanglementRequest> requests = new ArrayList<>();
    private final Map<EntanglementRequest, Session> sessions = new IdentityHashMap<>();
    private final List<BiConsumer<EntanglementRequest, EntanglementRequest.DeliveredPair>> deliveredListeners =
            new ArrayList<>();
    private final List<Consumer<EntanglementRequest>> finishedListeners = new ArrayList<>();
    private boolean started;

    /**
     * @param name    the entity name
     * @param network the network topology
     * @param seed    the random seed
     */
    public QuantumNetworkEntity(String name, QuantumNetwork network, long seed) {
        super(name);
        this.network = network;
        this.rng = new Random(seed);
    }

    /**
     * Restarts the random sequence of link attempts, swaps and purifications; call it before the simulation starts.
     *
     * @param seed the new random seed
     */
    public void setSeed(long seed) {
        rng.setSeed(seed);
    }

    /** The generation queue of a channel (channels may be added to the topology after this entity exists). */
    private ChannelQueue queue(QuantumNetwork.Channel c) {
        return queues.computeIfAbsent(c, k -> new ChannelQueue());
    }

    /** @return the topology */
    public QuantumNetwork getNetwork() {
        return network;
    }

    /**
     * Submits a request. Before the simulation starts it begins at its start time; during the simulation it
     * begins at that time or now, whichever is later.
     *
     * @param request the request
     * @return the request
     */
    public EntanglementRequest submit(EntanglementRequest request) {
        requests.add(request);
        if (started) {
            schedule(getId(), Math.max(0, request.getStartTime() - CloudSim.clock()), Tag.START_REQUEST, request);
        }
        return request;
    }

    /**
     * @param listener called for every delivered pair
     */
    public void onDelivered(BiConsumer<EntanglementRequest, EntanglementRequest.DeliveredPair> listener) {
        deliveredListeners.add(listener);
    }

    /**
     * @param listener called when a request completes or fails
     */
    public void onFinished(Consumer<EntanglementRequest> listener) {
        finishedListeners.add(listener);
    }

    /** @return every submitted request */
    public List<EntanglementRequest> getRequests() {
        return Collections.unmodifiableList(requests);
    }

    /** @return whether every submitted request is finished */
    public boolean isIdle() {
        return requests.stream().allMatch(EntanglementRequest::isFinished);
    }

    @Override
    public void startEntity() {
        started = true;
        Log.printlnConcat(getName(), " is starting with ", network.nodes().size(), " nodes and ",
                network.channels().size(), " channels");
        for (EntanglementRequest r : requests) {
            schedule(getId(), r.getStartTime(), Tag.START_REQUEST, r);
        }
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (!(ev.getTag() instanceof Tag tag)) {
            return;
        }
        switch (tag) {
            case START_REQUEST -> startRequest((EntanglementRequest) ev.getData());
            case LINK_HERALDED -> onLinkHeralded((LinkJob) ev.getData());
            case SWAP_DONE -> onSwapDone((SwapOp) ev.getData());
            case PURIFY_DONE -> onPurifyDone((PurifyOp) ev.getData());
            case CUTOFF -> onCutoff((Segment) ev.getData());
            case DEADLINE -> {
                Session s = sessions.get((EntanglementRequest) ev.getData());
                if (s != null && !s.done) {
                    finish(s, false);
                }
            }
        }
    }

    // ---------------------------------------------------------------- request life cycle

    private void startRequest(EntanglementRequest r) {
        if (r.getStatus() != EntanglementRequest.Status.PENDING) {
            return;
        }
        List<String> path;
        try {
            path = network.route(r.getSource(), r.getDestination(), r.getMetric());
        } catch (IllegalArgumentException e) {
            r.start(CloudSim.clock(), List.of());
            r.finish(CloudSim.clock(), false);
            Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": request #", r.getId(), " failed: ", e.getMessage());
            finishedListeners.forEach(l -> l.accept(r));
            return;
        }
        QuantumNetwork.Node[] nodes = new QuantumNetwork.Node[path.size()];
        QuantumNetwork.Channel[] hops = new QuantumNetwork.Channel[path.size() - 1];
        for (int i = 0; i < path.size(); i++) {
            nodes[i] = network.node(path.get(i));
            if (i > 0) {
                hops[i - 1] = network.findChannel(path.get(i - 1), path.get(i));
            }
        }
        Session s = new Session(r, nodes, hops);
        sessions.put(r, s);
        r.start(CloudSim.clock(), path);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": request #", r.getId(), " routed ", String.join("-", path));
        if (Double.isFinite(r.getDeadline())) {
            schedule(getId(), Math.max(0, r.getDeadline() - CloudSim.clock()), Tag.DEADLINE, r);
        }
        for (int h = 0; h < hops.length; h++) {
            requestLink(s, h);
        }
    }

    private void finish(Session s, boolean completed) {
        s.done = true;
        for (int h = 0; h < s.owner.length; h++) {
            if (s.owner[h] != null) {
                s.owner[h].alive = false;
                s.owner[h] = null;
            }
        }
        sessions.remove(s.request);
        s.request.finish(CloudSim.clock(), completed);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": ", s.request);
        finishedListeners.forEach(l -> l.accept(s.request));
    }

    // ---------------------------------------------------------------- link layer

    private void requestLink(Session s, int hop) {
        if (s.done || s.generating[hop] || s.owner[hop] != null) {
            return;
        }
        s.generating[hop] = true;
        QuantumNetwork.Channel c = s.hops[hop];
        queue(c).jobs.add(new LinkJob(s, hop, c));
        pump(c);
    }

    private void pump(QuantumNetwork.Channel c) {
        ChannelQueue q = queue(c);
        while (!q.busy && !q.jobs.isEmpty()) {
            LinkJob job = q.jobs.poll();
            if (job.session().done) {
                job.session().generating[job.hop()] = false;
                continue;
            }
            long attempts = geometric(c.successProbability());
            job.session().request.linkAttempts += attempts;
            q.busy = true;
            schedule(getId(), attempts * c.attemptTime(), Tag.LINK_HERALDED, job);
        }
    }

    private long geometric(double p) {
        if (p >= 1) {
            return 1;
        }
        double u = rng.nextDouble();
        return Math.max(1, (long) Math.ceil(Math.log1p(-u) / Math.log1p(-p)));
    }

    private void onLinkHeralded(LinkJob job) {
        queue(job.channel()).busy = false;
        Session s = job.session();
        s.generating[job.hop()] = false;
        if (!s.done) {
            s.request.linksGenerated++;
            Segment seg = new Segment(s, job.hop(), job.hop(), job.channel().sourceFidelity(), CloudSim.clock());
            s.owner[job.hop()] = seg;
            armCutoff(seg);
            progress(s);
        }
        pump(job.channel());
    }

    // ---------------------------------------------------------------- swapping and storage

    private double fidelityNow(Segment seg) {
        Session s = seg.session;
        return EntanglementPhysics.decohere(seg.fidelity, CloudSim.clock() - seg.t0,
                s.nodes[seg.from].memoryCoherenceSeconds(), s.nodes[seg.to + 1].memoryCoherenceSeconds());
    }

    private void armCutoff(Segment seg) {
        double cutoff = seg.session.request.getCutoffSeconds();
        if (Double.isFinite(cutoff)) {
            schedule(getId(), cutoff, Tag.CUTOFF, seg);
        }
    }

    private void onCutoff(Segment seg) {
        if (seg.alive && !seg.busy && !seg.session.done) {
            seg.session.request.cutoffDiscards++;
            discard(seg);
        }
    }

    private void discard(Segment seg) {
        seg.alive = false;
        Session s = seg.session;
        for (int h = seg.from; h <= seg.to; h++) {
            s.owner[h] = null;
        }
        for (int h = seg.from; h <= seg.to; h++) {
            requestLink(s, h);
        }
    }

    private void progress(Session s) {
        int last = s.hops.length - 1;
        Segment first = s.owner[0];
        if (first != null && !first.busy && first.from == 0 && first.to == last) {
            consumeEndToEnd(s, first);
            return;
        }
        for (int h = 0; h < last; h++) {
            Segment a = s.owner[h];
            Segment b = s.owner[h + 1];
            if (a == null || b == null || a == b || a.busy || b.busy || a.to != h) {
                continue;
            }
            a.busy = true;
            b.busy = true;
            s.request.swaps++;
            double km = Math.max(s.km(a.from, a.to), s.km(b.from, b.to));
            schedule(getId(), km / EntanglementPhysics.FIBRE_LIGHT_SPEED_KM_PER_S, Tag.SWAP_DONE, new SwapOp(a, b));
        }
    }

    private void onSwapDone(SwapOp op) {
        Segment a = op.left();
        Segment b = op.right();
        Session s = a.session;
        if (s.done || !a.alive || !b.alive) {
            return;
        }
        QuantumNetwork.Node middle = s.nodes[a.to + 1];
        a.alive = false;
        b.alive = false;
        if (rng.nextDouble() < middle.swapSuccess()) {
            double f = EntanglementPhysics.swap(fidelityNow(a), fidelityNow(b), middle.swapFactor());
            Segment merged = new Segment(s, a.from, b.to, f, CloudSim.clock());
            for (int h = merged.from; h <= merged.to; h++) {
                s.owner[h] = merged;
            }
            armCutoff(merged);
            progress(s);
        } else {
            s.request.swapFailures++;
            for (int h = a.from; h <= b.to; h++) {
                s.owner[h] = null;
            }
            for (int h = a.from; h <= b.to; h++) {
                requestLink(s, h);
            }
        }
    }

    // ---------------------------------------------------------------- end-to-end pairs

    private void consumeEndToEnd(Session s, Segment seg) {
        double f = fidelityNow(seg);
        seg.alive = false;
        for (int h = 0; h < s.owner.length; h++) {
            s.owner[h] = null;
        }
        addPair(s, 0, f);
        if (!s.done) {
            for (int h = 0; h < s.hops.length; h++) {
                requestLink(s, h);
            }
        }
    }

    private void addPair(Session s, int level, double fidelity) {
        if (level == s.request.getPurificationRounds()) {
            deliver(s, fidelity);
            return;
        }
        List<double[]> waiting = s.purifyLevels.get(level);
        waiting.add(new double[]{fidelity, CloudSim.clock()});
        if (waiting.size() < 2) {
            return;
        }
        double[] p1 = waiting.remove(0);
        double[] p2 = waiting.remove(0);
        double tEnd1 = s.nodes[0].memoryCoherenceSeconds();
        double tEnd2 = s.nodes[s.nodes.length - 1].memoryCoherenceSeconds();
        double f1 = EntanglementPhysics.decohere(p1[0], CloudSim.clock() - p1[1], tEnd1, tEnd2);
        double f2 = EntanglementPhysics.decohere(p2[0], CloudSim.clock() - p2[1], tEnd1, tEnd2);
        s.request.purifications++;
        double delay = s.prefixKm[s.hops.length] / EntanglementPhysics.FIBRE_LIGHT_SPEED_KM_PER_S;
        schedule(getId(), delay, Tag.PURIFY_DONE, new PurifyOp(s, level, f1, f2));
    }

    private void onPurifyDone(PurifyOp op) {
        Session s = op.session();
        if (s.done) {
            return;
        }
        if (rng.nextDouble() < EntanglementPhysics.purificationSuccess(op.f1(), op.f2())) {
            addPair(s, op.level() + 1, EntanglementPhysics.purify(op.f1(), op.f2()));
        } else {
            s.request.purificationFailures++;
        }
    }

    private void deliver(Session s, double fidelity) {
        EntanglementRequest r = s.request;
        if (fidelity < r.getMinFidelity()) {
            r.thresholdDiscards++;
            if (++s.consecutiveDiscards >= r.getMaxConsecutiveDiscards()) {
                Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": request #", r.getId(),
                        " gave up: ", s.consecutiveDiscards, " pairs in a row below fidelity ", r.getMinFidelity());
                finish(s, false);
            }
            return;
        }
        s.consecutiveDiscards = 0;
        r.deliver(CloudSim.clock(), fidelity);
        EntanglementRequest.DeliveredPair pair = r.getDelivered().get(r.getDelivered().size() - 1);
        deliveredListeners.forEach(l -> l.accept(r, pair));
        if (r.getDelivered().size() >= r.getPairs()) {
            finish(s, true);
        }
    }

    @Override
    public void shutdownEntity() {
        Log.printlnConcat(getName(), " is shutting down");
    }
}
