/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.core.predicates.PredicateAny;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * A QKD link on the simulation clock: it runs the BB84 emulation block after block, adds each block's secret key
 * (minus the key spent on Wegman–Carter authentication of the block's public discussion) to a key pool, and hands
 * key to consumers that request it, for example to one-time-pad encrypt a transfer between datacenters. Consumers
 * wait while the pool is short of key.
 * <p>
 * An eavesdropper can be switched on at a given time: blocks then abort and the pool stops growing, which is how a
 * denial-of-service on QKD shows up in the rest of the simulation.
 */
public class QkdLinkEntity extends SimEntity {

    /** The link's own event tags. */
    public enum Tag implements CloudSimTags {
        /** A key block finished. */
        BLOCK_DONE,
        /** The eavesdropper changes (data: the new eavesdropper). */
        SET_EAVESDROPPER
    }

    /**
     * One distilled key block.
     *
     * @param index      block number
     * @param time       when it finished
     * @param keyBits    net key bits added to the pool
     * @param aborted    whether the block aborted
     * @param qber       its measured error rate
     * @param reason     the abort reason, or {@code ""}
     */
    public record Block(int index, double time, int keyBits, boolean aborted, double qber, String reason) {
    }

    private record Request(long bits, Runnable onGranted, double since) {
    }

    private final BB84.Config blockConfig;
    private final double blockSeconds;
    private final int authenticationBitsPerBlock;
    private final double horizon;
    private final Deque<Request> queue = new ArrayDeque<>();
    private final List<Block> blocks = new ArrayList<>();
    private final List<Double> waits = new ArrayList<>();
    private final List<Object[]> plannedEves = new ArrayList<>();
    private Eavesdropper eve;
    /** The eavesdropper this block is exposed to: active at any time while the block was being sent. */
    private Eavesdropper blockEve;
    /** When the current block started. */
    private double blockStart;
    private long pool;
    private long produced;
    private long consumed;
    private boolean stopped;
    private boolean started;

    /**
     * @param name                       entity name
     * @param blockConfig                the BB84 experiment run for every block (pulses per block, channel, ...)
     * @param blockSeconds               how long one block takes (pulses divided by the source repetition rate)
     * @param authenticationBitsPerBlock key bits spent per block on authenticating its public discussion
     * @param horizon                    no block starts after this simulated time
     */
    public QkdLinkEntity(String name, BB84.Config blockConfig, double blockSeconds, int authenticationBitsPerBlock,
                         double horizon) {
        super(name);
        if (!(blockSeconds > 0) || authenticationBitsPerBlock < 0 || !(horizon > 0)) {
            throw new IllegalArgumentException("block time and horizon must be positive");
        }
        this.blockConfig = blockConfig;
        this.blockSeconds = blockSeconds;
        this.authenticationBitsPerBlock = authenticationBitsPerBlock;
        this.horizon = horizon;
        this.eve = blockConfig.eve();
    }

    /**
     * Switches the eavesdropper at a given time.
     *
     * @param time when
     * @param e    the eavesdropper ({@link Eavesdropper#none()} to stop eavesdropping)
     */
    public void setEavesdropperAt(double time, Eavesdropper e) {
        if (started) {
            schedule(getId(), Math.max(0, time - CloudSim.clock()), Tag.SET_EAVESDROPPER, e);
        } else {
            plannedEves.add(new Object[]{time, e});
        }
    }

    /**
     * Asks for key. The callback runs, at simulated time, as soon as the pool holds enough key; requests are served
     * in order.
     *
     * @param bits      key bits wanted
     * @param onGranted what to do with them
     */
    public void request(long bits, Runnable onGranted) {
        if (bits <= 0) {
            throw new IllegalArgumentException("bits must be positive");
        }
        queue.add(new Request(bits, onGranted, started ? CloudSim.clock() : 0));
        if (started) {
            serve();
        }
    }

    @Override
    public void startEntity() {
        started = true;
        Log.printlnConcat(getName(), " is starting");
        for (Object[] p : plannedEves) {
            schedule(getId(), (Double) p[0], Tag.SET_EAVESDROPPER, p[1]);
        }
        blockEve = eve;
        blockStart = 0;
        schedule(getId(), blockSeconds, Tag.BLOCK_DONE, 0);
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (stopped) {
            return;
        }
        if (ev.getTag() == Tag.SET_EAVESDROPPER) {
            eve = (Eavesdropper) ev.getData();
            // A block is exposed to an eavesdropper active at any time while it is sent. An attack that starts while
            // a block is in flight exposes it (one starting at its very end, within clock rounding, belongs to the
            // next block); an attack that ends never cleans the block in flight, unless it ends at the block's start.
            double tol = 1e-9 * Math.max(1, blockSeconds);
            double untilEnd = blockStart + blockSeconds - CloudSim.clock();
            double sinceStart = CloudSim.clock() - blockStart;
            if (eve.strategy() != Eavesdropper.Strategy.NONE) {
                if (untilEnd > tol) {
                    blockEve = eve;
                }
            } else if (sinceStart <= tol) {
                blockEve = eve;
            }
            Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": eavesdropper now ", eve.strategy());
        } else if (ev.getTag() == Tag.BLOCK_DONE) {
            int index = (Integer) ev.getData();
            BB84.Result r = BB84.run(blockConfig.withEve(blockEve).withSeed(blockConfig.seed() + 7919L * index));
            int net = r.aborted() ? 0 : Math.max(0, r.finalKeyBits() - authenticationBitsPerBlock);
            pool += net;
            produced += net;
            blocks.add(new Block(index, CloudSim.clock(), net, r.aborted(), r.qber(), r.abortReason()));
            serve();
            blockEve = eve;
            blockStart = CloudSim.clock();
            if (CloudSim.clock() + blockSeconds <= horizon) {
                schedule(getId(), blockSeconds, Tag.BLOCK_DONE, index + 1);
            }
        }
    }

    private void serve() {
        while (!queue.isEmpty() && queue.peek().bits() <= pool) {
            Request r = queue.poll();
            pool -= r.bits();
            consumed += r.bits();
            waits.add(CloudSim.clock() - r.since());
            r.onGranted().run();
        }
    }

    /** Stops producing key (pending blocks are cancelled) so that the simulation can end. */
    public void stop() {
        if (!stopped) {
            stopped = true;
            CloudSim.cancelAll(getId(), new PredicateAny());
        }
    }

    /** @return key bits available now */
    public long getPoolBits() {
        return pool;
    }

    /** @return key bits produced so far (net of authentication) */
    public long getProducedBits() {
        return produced;
    }

    /** @return key bits handed to consumers */
    public long getConsumedBits() {
        return consumed;
    }

    /** @return requests still waiting for key */
    public int getWaitingRequests() {
        return queue.size();
    }

    /** @return the time each served request waited for key */
    public List<Double> getWaits() {
        return Collections.unmodifiableList(waits);
    }

    /** @return every block so far */
    public List<Block> getBlocks() {
        return Collections.unmodifiableList(blocks);
    }

    @Override
    public void shutdownEntity() {
        Log.printlnConcat(getName(), " produced ", produced, " key bits in ", blocks.size(), " blocks");
    }
}
