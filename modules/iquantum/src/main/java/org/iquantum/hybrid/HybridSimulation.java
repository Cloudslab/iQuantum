package org.iquantum.hybrid;

import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.cloudbus.cloudsim.Datacenter;
import org.cloudbus.cloudsim.DatacenterBroker;
import org.cloudbus.cloudsim.DatacenterCharacteristics;
import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.Pe;
import org.cloudbus.cloudsim.UtilizationModel;
import org.cloudbus.cloudsim.UtilizationModelFull;
import org.cloudbus.cloudsim.Vm;
import org.cloudbus.cloudsim.VmAllocationPolicySimple;
import org.cloudbus.cloudsim.VmSchedulerTimeShared;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEvent;
import org.cloudbus.cloudsim.provisioners.BwProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.PeProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.RamProvisionerSimple;
import org.iquantum.backends.quantum.IBMQNode;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.brokers.QCloudBroker;
import org.iquantum.core.QuantumSim;
import org.iquantum.core.QuantumTags;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.faulttolerance.FailureModel;
import org.iquantum.faulttolerance.FaultInjector;
import org.iquantum.faulttolerance.FaultTolerantQBroker;
import org.iquantum.faulttolerance.RecoveryPolicy;
import org.iquantum.policies.qtasks.QTaskScheduler;
import org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared;
import org.iquantum.tasks.QTask;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.iquantum.core.CloudSimState;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.qnet.QuantumNetwork;
import org.iquantum.qnet.QuantumNetworkEntity;

/**
 * One entry point for running simulation code on <b>CloudSim</b> (classical cloud computing),
 * on <b>iQuantum</b> (quantum computing), or on <b>both at the same time</b> (hybrid).
 *
 * <p>iQuantum runs on top of the CloudSim 7 engine, so classical and quantum entities share a
 * single simulation clock. This class hides the boilerplate that is otherwise needed in every
 * simulation (initialising the engine, creating the information services, starting and stopping
 * the simulation, resetting static state, collecting results) and adds a way for the classical and
 * the quantum part to <i>talk to each other while the simulation runs</i>.
 *
 * <h2>Three ways to use it</h2>
 *
 * <h3>1. Your own code, unchanged (CloudSim or iQuantum)</h3>
 * Write the entities exactly as you would in any CloudSim/iQuantum example and let this class
 * take care of the lifecycle:
 * <pre>{@code
 * HybridSimulation.runCloudSim(() -> {
 *     Datacenter dc = ...;            // your own entities
 *     DatacenterBroker broker = ...;
 *     broker.submitCloudletList(...);
 * });
 *
 * HybridSimulation.runIQuantum(() -> {
 *     QCloudDatacenter qdc = ...;
 *     QBroker qbroker = ...;
 * });
 * }</pre>
 *
 * <h3>2. The short way: helpers that build the usual objects for you</h3>
 * <pre>{@code
 * Result r = HybridSimulation.runClassical(c -> {
 *     c.addDatacenter("dc", 2, 4, 1000, 8192);     // 2 hosts x 4 PEs x 1000 MIPS
 *     c.addVms(2, 1000, 2, 1024);
 *     c.addCloudlets(10, 40_000, 1);
 * });
 *
 * Result q = HybridSimulation.runQuantum(s -> {
 *     QNode node = s.newNode(7, 128, 2600);        // 7 qubits, QV 128, 2600 CLOPS
 *     s.addDatacenter("qdc", node);
 *     s.addQTask(4, 52, 3000);                     // 4 qubits, 52 layers, 3000 shots
 * });
 * r.print(System.out);
 * }</pre>
 *
 * <h3>3. Hybrid: both sides in one simulation, exchanging data</h3>
 * <pre>{@code
 * Result r = HybridSimulation.builder("pipeline")
 *     .quiet(true)
 *     .classical(c -> {
 *         c.addDatacenter("dc", 1, 4, 1000, 8192);
 *         c.addVms(1, 1000, 4, 1024);
 *         c.addCloudlets(3, 20_000, 1);                          // 1. classical pre-processing
 *     })
 *     .quantum(q -> q.addDatacenter("qdc", q.newNode(7, 128, 2600)))
 *     .onCloudletFinished((cloudlet, session) -> {               // 2. runs at simulation time
 *         session.exchange().put("prep-" + cloudlet.getCloudletId(), cloudlet.getFinishTime());
 *         if (session.classical().finished().size() == 3) {      // all pre-processing done
 *             session.quantum().addQTask(4, 52, 3000);           // 3. start the quantum part
 *         }
 *     })
 *     .onQTaskFinished((qtask, session) ->                       // 4. quantum result -> classical
 *         session.classical().addCloudlet(10_000, 1))            //    post-processing
 *     .run();
 * }</pre>
 *
 * <h2>How the two sides communicate</h2>
 * <ul>
 *   <li><b>Shared clock:</b> both sides are ordinary CloudSim entities, so an event on one side is
 *       ordered correctly against events on the other side. No synchronisation code is needed.</li>
 *   <li><b>{@link Exchange}:</b> a small time-stamped key/value store visible to both sides and to
 *       every callback. Use it to pass results ("the classical stage produced N features") or
 *       parameters between the platforms. Every {@code put} is recorded in its history.</li>
 *   <li><b>Completion callbacks:</b> {@link Builder#onCloudletFinished} and
 *       {@link Builder#onQTaskFinished} are called <i>inside</i> the simulation at the simulated time
 *       the work finishes. From a callback you may submit new classical cloudlets and new quantum
 *       tasks through the {@link Session}, which is how a classical result can trigger quantum work
 *       and vice versa.</li>
 * </ul>
 *
 * <h2>Rules to keep in mind</h2>
 * <ul>
 *   <li>Declare a side ({@code classical(...)} / {@code quantum(...)}) before submitting work to it, even
 *       if its setup only creates the datacenter; a side that is not declared does not exist in the run.</li>
 *   <li>Datacenters, VMs and quantum nodes must be created during setup. Cloudlets and quantum
 *       tasks can be added at any time, including from callbacks.</li>
 *   <li>Without a pinned node ({@link QuantumSide#addQTask(int, int, int, List, QubitTopology, QNode)}), the
 *       broker picks a node with a random weighted lottery, so results may vary between runs.</li>
 *   <li>CloudSim keeps its state in static fields, so only one simulation can run per JVM at a time.
 *       {@code run()} is therefore synchronized and every run starts from a clean state.</li>
 *   <li>Gate names are case sensitive. {@link QuantumSide#newNode(int, int, double)} and
 *       {@link QuantumSide#addQTask(int, int, int)} both use {@link QuantumSide#GATES}; IBM nodes
 *       ({@link QuantumSide#newIbmNode(String)}) use {@link QuantumSide#IBM_GATES}.</li>
 * </ul>
 *
 * @since iQuantum Toolkit 1.0
 */
public final class HybridSimulation {

    /** Which platforms take part in a simulation. */
    public enum Mode {
        /** Only CloudSim entities. */
        CLASSICAL,
        /** Only iQuantum entities. */
        QUANTUM,
        /** CloudSim and iQuantum entities on one clock. */
        HYBRID,
        /** Only a quantum network. */
        NETWORK
    }

    /** CloudSim keeps static state, so simulations never overlap. */
    private static final Object LOCK = new Object();

    private final String name;
    private final int users;
    private final boolean trace;
    private final boolean quiet;
    private final double minTimeBetweenEvents;
    private final Consumer<ClassicalSide> classicalSetup;
    private final Consumer<QuantumSide> quantumSetup;
    private final List<BiConsumer<Cloudlet, Session>> cloudletListeners;
    private final List<BiConsumer<QTask, Session>> qtaskListeners;
    private final Consumer<NetworkSide> networkSetup;
    private final List<BiConsumer<EntanglementRequest, Session>> entanglementListeners;

    private HybridSimulation(Builder b) {
        this.networkSetup = b.networkSetup;
        this.entanglementListeners = new ArrayList<>(b.entanglementListeners);
        this.name = b.name;
        this.users = b.users;
        this.trace = b.trace;
        this.quiet = b.quiet;
        this.minTimeBetweenEvents = b.minTimeBetweenEvents;
        this.classicalSetup = b.classicalSetup;
        this.quantumSetup = b.quantumSetup;
        this.cloudletListeners = new ArrayList<>(b.cloudletListeners);
        this.qtaskListeners = new ArrayList<>(b.qtaskListeners);
    }

    // ------------------------------------------------------------------------------------------
    // Entry points
    // ------------------------------------------------------------------------------------------

    /**
     * Starts describing a simulation.
     *
     * @param name a label used in messages and in the {@link Result}
     * @return a new builder
     */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    /**
     * Runs a CloudSim-only simulation described with the {@link ClassicalSide} helpers.
     *
     * @param setup creates datacenters, VMs and cloudlets
     * @return the finished cloudlets and timing
     */
    public static Result runClassical(Consumer<ClassicalSide> setup) {
        return builder("classical").classical(setup).run();
    }

    /**
     * Runs an iQuantum-only simulation described with the {@link QuantumSide} helpers.
     *
     * @param setup creates quantum nodes, datacenters and tasks
     * @return the finished quantum tasks and timing
     */
    public static Result runQuantum(Consumer<QuantumSide> setup) {
        return builder("quantum").quantum(setup).run();
    }

    /**
     * Runs your own CloudSim code. The engine is initialised before {@code body} runs, started after it
     * returns, and stopped afterwards. {@code body} only has to create entities and submit work.
     *
     * @param body code that creates CloudSim entities (datacenters, brokers, ...)
     * @return the simulated end time (the lists of finished work stay empty: you hold your own brokers)
     */
    public static Result runCloudSim(Runnable body) {
        return runRaw("cloudsim", Mode.CLASSICAL, body);
    }

    /**
     * Runs your own iQuantum code. {@link QuantumSim#init} is called before {@code body} runs; the
     * simulation is started after it returns and stopped afterwards.
     *
     * @param body code that creates quantum entities (datacenters, brokers, ...)
     * @return the simulated end time (the lists of finished work stay empty: you hold your own brokers)
     */
    public static Result runIQuantum(Runnable body) {
        return runRaw("iquantum", Mode.QUANTUM, body);
    }

    /**
     * Runs your own code that mixes CloudSim and iQuantum entities in one simulation.
     *
     * @param body code that creates both classical and quantum entities
     * @return the simulated end time (the lists of finished work stay empty: you hold your own brokers)
     */
    public static Result runHybrid(Runnable body) {
        return runRaw("hybrid", Mode.HYBRID, body);
    }

    private static Result runRaw(String label, Mode mode, Runnable body) {
        synchronized (LOCK) {
            long start = System.nanoTime();
            try {
                if (mode == Mode.CLASSICAL) {
                    CloudSim.init(1, Calendar.getInstance(), false, CloudSimState.DEFAULT_MIN_TIME_BETWEEN_EVENTS);
                    CloudSimState.resetNetworkTopology();
                } else {
                    QuantumSim.init(1, Calendar.getInstance(), false);
                }
                body.run();
                double end = CloudSim.startSimulation();
                CloudSim.stopSimulation();
                return new Result(label, mode, end, millisSince(start), List.of(), List.of(), new Exchange());
            } catch (RuntimeException e) {
                throw new IllegalStateException("Simulation '" + label + "' failed: " + e.getMessage(), e);
            }
        }
    }

    private static long millisSince(long nanoStart) {
        return (System.nanoTime() - nanoStart) / 1_000_000L;
    }

    /**
     * Runs the simulation described by this object.
     *
     * @return the results; never {@code null}
     * @throws IllegalStateException if neither side was declared, or if the simulation or one of the
     *                               callbacks threw an exception (the original exception is the cause)
     */
    public Result run() {
        if (classicalSetup == null && quantumSetup == null && networkSetup == null) {
            throw new IllegalStateException("Simulation '" + name
                    + "' has neither a classical, a quantum nor a network side");
        }
        synchronized (LOCK) {
            boolean logWasDisabled = Log.isDisabled();
            long start = System.nanoTime();
            Engine engine = new Engine(this);
            try {
                if (quiet) {
                    Log.setDisabled(true);
                }
                initEngine();
                engine.classical = classicalSetup == null ? null : new ClassicalSide(engine);
                engine.quantum = quantumSetup == null ? null : new QuantumSide(engine);
                if (engine.classical != null) {
                    classicalSetup.accept(engine.classical);
                }
                if (engine.quantum != null) {
                    quantumSetup.accept(engine.quantum);
                }
                if (networkSetup != null) {
                    engine.network = new NetworkSide(engine);
                    networkSetup.accept(engine.network);
                }

                engine.running = true;
                double end = CloudSim.startSimulation();
                CloudSim.stopSimulation();
                engine.running = false;
                return engine.result(end, millisSince(start));
            } catch (RuntimeException e) {
                throw new IllegalStateException("Simulation '" + name + "' failed: " + e.getMessage(), e);
            } finally {
                Log.setDisabled(logWasDisabled);
            }
        }
    }

    private void initEngine() {
        Calendar calendar = Calendar.getInstance();
        boolean customGap = !Double.isNaN(minTimeBetweenEvents);
        if (quantumSetup != null) {
            if (customGap) {
                QuantumSim.init(users, calendar, trace, minTimeBetweenEvents);
            } else {
                QuantumSim.init(users, calendar, trace);
            }
        } else {
            CloudSim.init(users, calendar, trace,
                    customGap ? minTimeBetweenEvents : CloudSimState.DEFAULT_MIN_TIME_BETWEEN_EVENTS);
            CloudSimState.resetNetworkTopology();
        }
    }

    // ------------------------------------------------------------------------------------------
    // Builder
    // ------------------------------------------------------------------------------------------

    /** Fluent description of a simulation. Create it with {@link HybridSimulation#builder(String)}. */
    public static final class Builder {
        private final String name;
        private int users = 1;
        private boolean trace = false;
        private boolean quiet = false;
        private double minTimeBetweenEvents = Double.NaN;
        private Consumer<ClassicalSide> classicalSetup;
        private Consumer<QuantumSide> quantumSetup;
        private final List<BiConsumer<Cloudlet, Session>> cloudletListeners = new ArrayList<>();
        private final List<BiConsumer<QTask, Session>> qtaskListeners = new ArrayList<>();
        private Consumer<NetworkSide> networkSetup;
        private final List<BiConsumer<EntanglementRequest, Session>> entanglementListeners = new ArrayList<>();

        private Builder(String name) {
            this.name = name == null ? "simulation" : name;
        }

        /**
         * Number of users (brokers) taking part. CloudSim 7 no longer needs an exact value; the default
         * of 1 is fine for every simulation.
         */
        public Builder users(int users) {
            this.users = Math.max(1, users);
            return this;
        }

        /** Enables CloudSim's event trace. Default {@code false}. */
        public Builder trace(boolean trace) {
            this.trace = trace;
            return this;
        }

        /** Silences CloudSim/iQuantum's log output during the run. Default {@code false}. */
        public Builder quiet(boolean quiet) {
            this.quiet = quiet;
            return this;
        }

        /** Minimum simulated time between two events (default: CloudSim's own default, 0.01). */
        public Builder minTimeBetweenEvents(double seconds) {
            this.minTimeBetweenEvents = seconds;
            return this;
        }

        /**
         * Declares the CloudSim side. {@code setup} is called once, after the engine is initialised and
         * before the simulation starts, to create datacenters, VMs and cloudlets.
         */
        public Builder classical(Consumer<ClassicalSide> setup) {
            this.classicalSetup = setup == null ? c -> { } : setup;
            return this;
        }

        /**
         * Declares the iQuantum side. {@code setup} is called once, after the engine is initialised and
         * before the simulation starts, to create quantum nodes, datacenters and tasks.
         */
        public Builder quantum(Consumer<QuantumSide> setup) {
            this.quantumSetup = setup == null ? q -> { } : setup;
            return this;
        }

        /**
         * Registers a callback that runs, at simulated time, every time a classical cloudlet finishes.
         * Use the {@link Session} to read/write the {@link Exchange} or to submit more work to either side.
         */
        public Builder onCloudletFinished(BiConsumer<Cloudlet, Session> listener) {
            cloudletListeners.add(listener);
            return this;
        }

        /**
         * Registers a callback that runs, at simulated time, every time a quantum task returns
         * (successful or failed; check {@code qtask.getQTaskStatus()}).
         */
        public Builder onQTaskFinished(BiConsumer<QTask, Session> listener) {
            qtaskListeners.add(listener);
            return this;
        }

        /**
         * Declares a quantum network: nodes, fibre channels and entanglement requests, simulated on the same
         * clock as the classical and quantum sides.
         *
         * @param setup builds the network and submits the first requests
         * @return this builder
         */
        public Builder network(Consumer<NetworkSide> setup) {
            this.networkSetup = setup == null ? n -> { } : setup;
            return this;
        }

        /**
         * @param listener called whenever an entanglement request completes or fails; it may submit more
         *                 classical, quantum or network work through the session
         * @return this builder
         */
        public Builder onEntanglementFinished(BiConsumer<EntanglementRequest, Session> listener) {
            entanglementListeners.add(listener);
            return this;
        }

        /** Creates the simulation without running it. It can be {@link HybridSimulation#run() run} repeatedly. */
        public HybridSimulation build() {
            return new HybridSimulation(this);
        }

        /** Shortcut for {@code build().run()}. */
        public Result run() {
            return build().run();
        }
    }

    // ------------------------------------------------------------------------------------------
    // Session: the handle callbacks use to talk to the running simulation
    // ------------------------------------------------------------------------------------------

    /** What a callback sees of the running simulation. */
    public static final class Session {
        private final Engine engine;

        private Session(Engine engine) {
            this.engine = engine;
        }

        /** The current simulated time in seconds. */
        public double now() {
            return CloudSim.clock();
        }

        /** The data store shared by both sides. */
        public Exchange exchange() {
            return engine.exchange;
        }

        /**
         * The CloudSim side; use it to submit cloudlets or to read the finished ones.
         *
         * @throws IllegalStateException if no classical side was declared
         */
        public ClassicalSide classical() {
            if (engine.classical == null) {
                throw new IllegalStateException("No classical side declared: call builder.classical(...)");
            }
            return engine.classical;
        }

        /**
         * The iQuantum side; use it to submit quantum tasks or to read the finished ones.
         *
         * @throws IllegalStateException if no quantum side was declared
         */
        public QuantumSide quantum() {
            if (engine.quantum == null) {
                throw new IllegalStateException("No quantum side declared: call builder.quantum(...)");
            }
            return engine.quantum;
        }

        /** The network side, to submit more entanglement requests at run time. */
        public NetworkSide network() {
            if (engine.network == null) {
                throw new IllegalStateException("No network side declared: call builder.network(...)");
            }
            return engine.network;
        }
    }

    /**
     * The quantum-network side of a simulation: a {@link QuantumNetwork} topology and the
     * {@link QuantumNetworkEntity} that distributes entanglement over it.
     */
    public static final class NetworkSide {
        private final Engine engine;
        private final QuantumNetwork topology = new QuantumNetwork();
        private final QuantumNetworkEntity entity;
        private long seed = 1;

        private NetworkSide(Engine engine) {
            this.engine = engine;
            this.entity = new QuantumNetworkEntity("QuantumNetwork", topology, seed);
            this.entity.onFinished(engine::entanglementFinished);
        }

        /** The data store shared by all sides. */
        public Exchange exchange() {
            return engine.exchange;
        }

        /** The topology, to add nodes and channels directly. */
        public QuantumNetwork topology() {
            return topology;
        }

        /** The network entity, for listeners and statistics. */
        public QuantumNetworkEntity entity() {
            return entity;
        }

        /**
         * Sets the random seed of the network (link attempts, swaps, purification); the default is 1.
         *
         * @param seed the random seed
         * @return this side
         */
        public NetworkSide seed(long seed) {
            entity.setSeed(seed);
            return this;
        }

        /**
         * Adds a node with perfect swaps.
         *
         * @param name                   the node name
         * @param memoryCoherenceSeconds the coherence time of its memories
         * @return this side
         */
        public NetworkSide addNode(String name, double memoryCoherenceSeconds) {
            topology.addNode(QuantumNetwork.Node.of(name, memoryCoherenceSeconds));
            return this;
        }

        /**
         * @param node the node
         * @return this side
         */
        public NetworkSide addNode(QuantumNetwork.Node node) {
            topology.addNode(node);
            return this;
        }

        /**
         * Joins two nodes with a telecom fibre channel ({@link QuantumNetwork.Channel#fibre}).
         *
         * @param a        one end
         * @param b        the other end
         * @param lengthKm the fibre length
         * @return this side
         */
        public NetworkSide connect(String a, String b, double lengthKm) {
            topology.addChannel(QuantumNetwork.Channel.fibre(a, b, lengthKm));
            return this;
        }

        /**
         * @param channel the channel
         * @return this side
         */
        public NetworkSide connect(QuantumNetwork.Channel channel) {
            topology.addChannel(channel);
            return this;
        }

        /**
         * Submits an entanglement request, during setup or while the simulation runs.
         *
         * @param request the request
         * @return the request
         */
        public EntanglementRequest request(EntanglementRequest request) {
            return entity.submit(request);
        }

        /**
         * Submits a request for {@code pairs} end-to-end pairs with the default options.
         *
         * @param source      the source node
         * @param destination the destination node
         * @param pairs       how many pairs
         * @return the request
         */
        public EntanglementRequest request(String source, String destination, int pairs) {
            EntanglementRequest.Builder b = EntanglementRequest.between(source, destination).pairs(pairs);
            if (engine.running) {
                b.startAt(CloudSim.clock());
            }
            return entity.submit(b.build());
        }

        /** Every request submitted so far. */
        public List<EntanglementRequest> requests() {
            return entity.getRequests();
        }
    }

    // ------------------------------------------------------------------------------------------
    // Exchange: shared, time-stamped data between the two platforms
    // ------------------------------------------------------------------------------------------

    /**
     * A key/value store shared by the classical side, the quantum side and all callbacks. Every write is
     * time-stamped with the simulated time and kept in {@link #history()}.
     */
    public static final class Exchange {
        /** One recorded write. */
        public record Entry(double time, String key, Object value) { }

        private final Map<String, Object> values = new LinkedHashMap<>();
        private final List<Entry> history = new ArrayList<>();
        private final Map<String, List<Consumer<Object>>> subscribers = new LinkedHashMap<>();

        /** Stores {@code value} under {@code key}, replacing a previous value, and notifies subscribers. */
        public Exchange put(String key, Object value) {
            values.put(key, value);
            history.add(new Entry(CloudSim.clock(), key, value));
            for (Consumer<Object> s : subscribers.getOrDefault(key, List.of())) {
                s.accept(value);
            }
            return this;
        }

        /**
         * Reads a value.
         *
         * @return the value, or {@code null} if the key is not set
         * @throws ClassCastException if the stored value is not a {@code type}
         */
        public <T> T get(String key, Class<T> type) {
            Object v = values.get(key);
            return v == null ? null : type.cast(v);
        }

        /** Reads a value, or {@code fallback} if the key is not set. */
        @SuppressWarnings("unchecked")
        public <T> T getOrDefault(String key, T fallback) {
            Object v = values.get(key);
            return v == null ? fallback : (T) v;
        }

        /** Whether a value is stored under {@code key}. */
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        /** Calls {@code listener} with the new value every time {@code key} is written. */
        public Exchange subscribe(String key, Consumer<Object> listener) {
            subscribers.computeIfAbsent(key, k -> new ArrayList<>()).add(listener);
            return this;
        }

        /** The latest value of every key. */
        public Map<String, Object> snapshot() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        /** Every write in the order it happened, with its simulated time. */
        public List<Entry> history() {
            return Collections.unmodifiableList(history);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Classical (CloudSim) side
    // ------------------------------------------------------------------------------------------

    /** Helpers for the CloudSim half of a simulation. */
    public static final class ClassicalSide {
        private final Engine engine;
        private final List<ClassicalBroker> brokers = new ArrayList<>();
        private ClassicalBroker defaultBroker;
        private int nextVmId = 0;
        private int nextCloudletId = 0;
        private final UtilizationModel full = new UtilizationModelFull();

        private ClassicalSide(Engine engine) {
            this.engine = engine;
        }

        /** The data store shared with the quantum side. */
        public Exchange exchange() {
            return engine.exchange;
        }

        /**
         * Creates a datacenter of identical hosts (time-shared, 10 Gbps bandwidth, 1 TB storage each).
         *
         * @param name       entity name, without spaces
         * @param hosts      number of hosts
         * @param pesPerHost processing elements (cores) per host
         * @param mipsPerPe  speed of each core in MIPS
         * @param ramMb      memory per host in MB
         * @return the datacenter (already registered in the simulation)
         */
        public Datacenter addDatacenter(String name, int hosts, int pesPerHost, int mipsPerPe, int ramMb) {
            List<Host> hostList = new ArrayList<>();
            for (int h = 0; h < hosts; h++) {
                List<Pe> pes = new ArrayList<>();
                for (int p = 0; p < pesPerHost; p++) {
                    pes.add(new Pe(p, new PeProvisionerSimple(mipsPerPe)));
                }
                hostList.add(new Host(h, new RamProvisionerSimple(ramMb), new BwProvisionerSimple(10_000),
                        1_000_000, pes, new VmSchedulerTimeShared(pes)));
            }
            DatacenterCharacteristics characteristics = new DatacenterCharacteristics(
                    "x86", "Linux", "Xen", hostList, 10.0, 3.0, 0.05, 0.001, 0.0);
            try {
                return new Datacenter(name, characteristics, new VmAllocationPolicySimple(hostList),
                        new LinkedList<>(), 0);
            } catch (Exception e) {
                throw new IllegalStateException("Cannot create datacenter " + name, e);
            }
        }

        /** The broker used by the {@code add*} methods that do not name one; created on first use. */
        public ClassicalBroker broker() {
            if (defaultBroker == null) {
                defaultBroker = addBroker("Broker");
            }
            return defaultBroker;
        }

        /** Creates an additional broker (one per "customer"). */
        public ClassicalBroker addBroker(String name) {
            try {
                ClassicalBroker b = new ClassicalBroker(name, engine);
                brokers.add(b);
                return b;
            } catch (Exception e) {
                throw new IllegalStateException("Cannot create broker " + name, e);
            }
        }

        /** Adds a VM (space-shared cloudlet scheduler, 10 GB image, 1 Gbps) to the default broker. */
        public Vm addVm(int mips, int pes, int ramMb) {
            return addVm(broker(), mips, pes, ramMb);
        }

        /** Adds a VM to a given broker. VMs can only be added during setup. */
        public Vm addVm(ClassicalBroker broker, int mips, int pes, int ramMb) {
            if (engine.running) {
                throw new IllegalStateException("VMs must be added during setup, not while the simulation runs");
            }
            Vm vm = new Vm(nextVmId++, broker.getId(), mips, pes, ramMb, 1000, 10_000, "Xen",
                    new CloudletSchedulerSpaceShared());
            broker.submitGuestList(List.of(vm));
            return vm;
        }

        /** Adds {@code count} identical VMs to the default broker. */
        public List<Vm> addVms(int count, int mips, int pes, int ramMb) {
            List<Vm> vms = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                vms.add(addVm(mips, pes, ramMb));
            }
            return vms;
        }

        /**
         * Submits a cloudlet to the default broker. Works before the simulation starts and from callbacks
         * while it runs.
         *
         * @param lengthMi work in million instructions
         * @param pes      cores needed
         */
        public Cloudlet addCloudlet(long lengthMi, int pes) {
            return addCloudlet(broker(), lengthMi, pes);
        }

        /** Submits a cloudlet to a given broker. */
        public Cloudlet addCloudlet(ClassicalBroker broker, long lengthMi, int pes) {
            Cloudlet c = new Cloudlet(nextCloudletId++, lengthMi, pes, 300, 300, full, full, full);
            broker.submitNow(List.of(c));
            return c;
        }

        /** Submits {@code count} identical cloudlets to the default broker. */
        public List<Cloudlet> addCloudlets(int count, long lengthMi, int pes) {
            List<Cloudlet> list = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                list.add(addCloudlet(lengthMi, pes));
            }
            return list;
        }

        /** Submits cloudlets you built yourself to the default broker. */
        public void submit(List<? extends Cloudlet> cloudlets) {
            broker().submitNow(cloudlets);
        }

        /** The cloudlets that have finished so far, across all brokers, in order of arrival. */
        public List<Cloudlet> finished() {
            List<Cloudlet> all = new ArrayList<>();
            for (ClassicalBroker b : brokers) {
                all.addAll(b.getCloudletReceivedList());
            }
            return all;
        }
    }

    /**
     * A CloudSim broker that stays open while the other side may still hand it work, and that reports
     * finished cloudlets to the {@link Builder#onCloudletFinished} callbacks.
     */
    public static final class ClassicalBroker extends DatacenterBroker {
        private final Engine engine;
        private boolean holdOpen = true;

        private ClassicalBroker(String name, Engine engine) throws Exception {
            super(name);
            this.engine = engine;
        }

        private void submitNow(List<? extends Cloudlet> cloudlets) {
            for (Cloudlet c : cloudlets) {
                c.setUserId(getId());
            }
            submitCloudletList(cloudlets);
            if (!getGuestsCreatedList().isEmpty()) {
                submitCloudlets(); // VMs already exist: dispatch immediately (runtime submission)
            }
        }

        private boolean isIdle() {
            return getCloudletList().isEmpty() && cloudletsSubmitted == 0;
        }

        private void release() {
            holdOpen = false;
            super.clearDatacenters();
            super.finishExecution();
        }

        @Override
        protected void processCloudletReturn(SimEvent ev) {
            super.processCloudletReturn(ev);
            engine.cloudletFinished((Cloudlet) ev.getData());
        }

        // The stock broker destroys its VMs as soon as its own cloudlets are done; the quantum side may
        // still send more work, so this is deferred until the whole simulation is idle (see release()).
        @Override
        protected void clearDatacenters() {
            if (!holdOpen) {
                super.clearDatacenters();
            }
        }

        @Override
        protected void finishExecution() {
            if (!holdOpen) {
                super.finishExecution();
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Quantum (iQuantum) side
    // ------------------------------------------------------------------------------------------

    /** Helpers for the iQuantum half of a simulation. */
    public static final class QuantumSide {
        /** Gate set used by {@link #newNode(int, int, double)} and {@link #addQTask(int, int, int)}. */
        public static final List<String> GATES = List.of("CX", "ID", "RZ", "SX", "X");
        /** Gate set of the IBM nodes created by {@link #newIbmNode(String)} (lower case). */
        public static final List<String> IBM_GATES = List.of("cx", "id", "rz", "sx", "x", "measure");

        private final Engine engine;
        private final List<QuantumBroker> brokers = new ArrayList<>();
        private final List<QCloudDatacenter> datacenters = new ArrayList<>();
        private QuantumBroker defaultBroker;
        private FaultTolerantQBroker ftBroker;
        private FaultInjector injector;
        private int nextNodeId = 0;
        private int nextTaskId = 0;

        private QuantumSide(Engine engine) {
            this.engine = engine;
        }

        /** The data store shared with the classical side. */
        public Exchange exchange() {
            return engine.exchange;
        }

        /**
         * Creates a quantum node with a linear qubit topology, the {@link #GATES} gate set and a
         * space-shared scheduler (one task at a time).
         *
         * @param qubits        number of qubits
         * @param quantumVolume quantum volume; at most {@code 2^qubits}
         * @param clops         circuit layer operations per second (speed)
         */
        public QNode newNode(int qubits, int quantumVolume, double clops) {
            return newNode(qubits, quantumVolume, clops, GATES, line(qubits));
        }

        /** Creates a quantum node with your own gate set and qubit topology. */
        public QNode newNode(int qubits, int quantumVolume, double clops, List<String> gates,
                             QubitTopology topology) {
            return new QNode(nextNodeId++, qubits, quantumVolume, clops, new ArrayList<>(gates), topology,
                    new QTaskSchedulerSpaceShared());
        }

        /**
         * Creates a node modelled on a real IBM machine, e.g. {@code "ibm_hanoi"}. The coupling map is read
         * from {@code dataset/iquantum/IBMQTopologies} (see
         * {@link org.iquantum.utils.DatasetPaths}). Tasks for IBM nodes must use {@link #IBM_GATES}.
         */
        public QNode newIbmNode(String ibmName) {
            return IBMQNode.createNode(nextNodeId++, ibmName, new QTaskSchedulerSpaceShared());
        }

        /**
         * A QNode with its own QTask scheduler (for example {@code FaultTolerance.scheduler()} for logical
         * workloads, or a QPUTwin execution scheduler).
         *
         * @param qubits        number of qubits
         * @param quantumVolume quantum volume
         * @param clops         circuit layer operations per second
         * @param gates         native gates
         * @param topology      coupling map
         * @param scheduler     the QTask scheduler
         * @return the QNode
         */
        public QNode newNode(int qubits, int quantumVolume, double clops, List<String> gates, QubitTopology topology,
                             QTaskScheduler scheduler) {
            return new QNode(nextNodeId++, qubits, quantumVolume, clops, new ArrayList<>(gates), topology, scheduler);
        }

        /**
         * @param ibmName   an IBM device of iQuantum's dataset
         * @param scheduler the QTask scheduler
         * @return the QNode with that device's calibration and coupling map
         */
        public QNode newIbmNode(String ibmName, QTaskScheduler scheduler) {
            return IBMQNode.createNode(nextNodeId++, ibmName, scheduler);
        }

        /**
         * Reserves the next QNode id, for QNodes built elsewhere (for example from a QPUTwin twin).
         *
         * @return the id
         */
        public int nextNodeId() {
            return nextNodeId++;
        }

        /**
         * Reserves the next QTask id, for QTasks built elsewhere (for example a {@code LogicalQTask}) and passed to
         * {@link #submit}.
         *
         * @return the id
         */
        public int nextTaskId() {
            return nextTaskId++;
        }

        /**
         * Runs this simulation's QTasks through a {@link FaultTolerantQBroker} instead of iQuantum's broker: QTasks
         * survive QNode failures according to the policy, and logical QTasks are placed by their surface-code plan.
         * Call it before adding QTasks.
         *
         * @param policy    what happens to a QTask interrupted by a failure
         * @param selection how a QNode is chosen
         * @return the broker
         */
        public FaultTolerantQBroker useFaultTolerance(RecoveryPolicy policy, FaultTolerantQBroker.Selection selection) {
            if (ftBroker != null) {
                return ftBroker;
            }
            if (defaultBroker != null && !defaultBroker.getQTaskList().isEmpty()) {
                throw new IllegalStateException("useFaultTolerance must be called before QTasks are added");
            }
            try {
                ftBroker = new FaultTolerantQBroker("FTQBroker", policy, selection);
            } catch (Exception e) {
                throw new IllegalStateException("Cannot create the fault-tolerant broker", e);
            }
            ftBroker.onFinished(job -> engine.qtaskFinished(job.getQTask()));
            return ftBroker;
        }

        /** @return the fault-tolerant broker, or {@code null} if {@link #useFaultTolerance} was not called */
        public FaultTolerantQBroker faultTolerantBroker() {
            return ftBroker;
        }

        /**
         * Makes the QNodes of every quantum datacenter created so far fail and recover on the clock. The injector
         * stops by itself once all work of the simulation is done.
         *
         * @param model   time to failure and time to repair
         * @param seed    random seed
         * @param horizon no failure is injected after this simulated time
         * @return the injector, to schedule further failures with {@link FaultInjector#scheduleFailure}
         */
        public FaultInjector injectFaults(FailureModel model, long seed, double horizon) {
            if (injector == null) {
                injector = new FaultInjector("FaultInjector", datacenters, model, seed, horizon);
            }
            return injector;
        }

        /** @return the fault injector, or {@code null} */
        public FaultInjector faultInjector() {
            return injector;
        }

        /** Creates a cloud quantum datacenter that owns the given nodes. */
        public QCloudDatacenter addDatacenter(String name, QNode... nodes) {
            return addDatacenter(name, Arrays.asList(nodes));
        }

        /** Creates a cloud quantum datacenter that owns the given nodes. */
        public QCloudDatacenter addDatacenter(String name, List<QNode> nodes) {
            try {
                QCloudDatacenter dc = new QCloudDatacenter(name,
                        new QDatacenterCharacteristics(new ArrayList<>(nodes), 0.0, 3.0));
                datacenters.add(dc);
                return dc;
            } catch (Exception e) {
                throw new IllegalStateException("Cannot create quantum datacenter " + name, e);
            }
        }

        /** The broker used by the {@code addQTask} methods; created on first use. */
        public QuantumBroker broker() {
            if (defaultBroker == null) {
                try {
                    defaultBroker = new QuantumBroker("QBroker", engine);
                    brokers.add(defaultBroker);
                } catch (Exception e) {
                    throw new IllegalStateException("Cannot create quantum broker", e);
                }
            }
            return defaultBroker;
        }

        /**
         * Submits a quantum task that uses the {@link #GATES} gate set and a linear topology. The broker
         * chooses a suitable node. Works before the simulation starts and from callbacks while it runs.
         *
         * @param qubits circuit width
         * @param layers circuit depth
         * @param shots  repetitions
         */
        public QTask addQTask(int qubits, int layers, int shots) {
            return addQTask(qubits, layers, shots, GATES, line(qubits), null);
        }

        /** Submits a task with your own gate set and topology; the broker chooses the node. */
        public QTask addQTask(int qubits, int layers, int shots, List<String> gates, QubitTopology topology) {
            return addQTask(qubits, layers, shots, gates, topology, null);
        }

        /**
         * Submits a task with your own gates and topology.
         *
         * @param pinnedNode run on exactly this node (deterministic), or {@code null} to let the broker choose
         */
        public QTask addQTask(int qubits, int layers, int shots, List<String> gates, QubitTopology topology,
                              QNode pinnedNode) {
            QTask t = new QTask(nextTaskId++, qubits, layers, shots, new ArrayList<>(gates), topology);
            if (pinnedNode != null) {
                t.setQNodeId(pinnedNode.getId());
            }
            submit(List.of(t));
            return t;
        }

        /** Submits tasks you built yourself (for example imported with {@code QTaskImporter}). */
        public void submit(List<? extends QTask> tasks) {
            if (ftBroker != null) {
                for (QTask t : tasks) {
                    t.setBrokerId(ftBroker.getId());
                }
                ftBroker.submitQTaskList(tasks);
                if (CloudSim.running()) {
                    CloudSim.send(ftBroker.getId(), ftBroker.getId(), 0, QuantumTags.QTASK_SUBMIT_READY, null);
                }
                return;
            }
            broker().submitNow(tasks);
        }

        /** The tasks that have returned so far (successful or failed), in order of arrival. */
        public List<QTask> finished() {
            List<QTask> all = new ArrayList<>();
            for (QuantumBroker b : brokers) {
                all.addAll(b.getQTaskReceivedList());
            }
            if (ftBroker != null) {
                for (FaultTolerantQBroker.JobRecord job : ftBroker.getJobs()) {
                    if (job.getFinishTime() >= 0) {
                        all.add(job.getQTask());
                    }
                }
            }
            return all;
        }

        private boolean idle() {
            for (QuantumBroker b : brokers) {
                if (!b.isIdle()) {
                    return false;
                }
            }
            return ftBroker == null || ftBroker.isIdle();
        }
    }

    /**
     * A quantum broker that accepts tasks while the simulation runs and reports returned tasks to the
     * {@link Builder#onQTaskFinished} callbacks.
     */
    public static final class QuantumBroker extends QCloudBroker {
        private final Engine engine;

        private QuantumBroker(String name, Engine engine) throws Exception {
            super(name);
            this.engine = engine;
        }

        private void submitNow(List<? extends QTask> tasks) {
            for (QTask t : tasks) {
                t.setBrokerId(getId());
            }
            submitQTaskList(tasks);
            // Once the datacenters are known (simulation running) re-run the broker's scheduling pass for
            // each of them, exactly as it does for the tasks submitted before the start.
            for (int datacenterId : new ArrayList<>(getQDatacenterIdList())) {
                sendNow(getId(), QuantumTags.QTASK_SUBMIT_READY, new int[]{datacenterId});
            }
        }

        private boolean isIdle() {
            return getQTaskList().isEmpty() && numQTaskSubmitted == 0;
        }

        @Override
        public void processEvent(SimEvent ev) {
            super.processEvent(ev);
            if (ev.getTag() == QuantumTags.QTASK_RETURN) {
                engine.qtaskFinished((QTask) ev.getData());
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Qubit topology helpers
    // ------------------------------------------------------------------------------------------

    /** A chain of qubits 0-1-2-...-(n-1). */
    public static QubitTopology line(int qubits) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i + 1 < qubits; i++) {
            edges.add(new int[]{i, i + 1});
            edges.add(new int[]{i + 1, i});
        }
        return new QubitTopology(qubits, edges);
    }

    /** A ring of qubits: a chain whose ends are also connected. */
    public static QubitTopology ring(int qubits) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i < qubits && qubits > 1; i++) {
            int j = (i + 1) % qubits;
            edges.add(new int[]{i, j});
            edges.add(new int[]{j, i});
        }
        return new QubitTopology(qubits, edges);
    }

    /** Every qubit connected to every other qubit. */
    public static QubitTopology fullyConnected(int qubits) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i < qubits; i++) {
            for (int j = 0; j < qubits; j++) {
                if (i != j) {
                    edges.add(new int[]{i, j});
                }
            }
        }
        return new QubitTopology(qubits, edges);
    }

    // ------------------------------------------------------------------------------------------
    // Engine: per-run state and the glue between the two sides
    // ------------------------------------------------------------------------------------------

    private static final class Engine {
        private final HybridSimulation config;
        private final Exchange exchange = new Exchange();
        private final Session session = new Session(this);
        private ClassicalSide classical;
        private QuantumSide quantum;
        private NetworkSide network;
        private boolean running;

        private Engine(HybridSimulation config) {
            this.config = config;
        }

        private void entanglementFinished(EntanglementRequest request) {
            for (BiConsumer<EntanglementRequest, Session> l : config.entanglementListeners) {
                l.accept(request, session);
            }
            releaseIfIdle();
        }

        private void cloudletFinished(Cloudlet cloudlet) {
            for (BiConsumer<Cloudlet, Session> l : config.cloudletListeners) {
                l.accept(cloudlet, session);
            }
            releaseIfIdle();
        }

        private void qtaskFinished(QTask task) {
            for (BiConsumer<QTask, Session> l : config.qtaskListeners) {
                l.accept(task, session);
            }
            releaseIfIdle();
        }

        /** Destroys the VMs once neither side has work left (callbacks may have added some just before). */
        private void releaseIfIdle() {
            if (classical != null) {
                for (ClassicalBroker b : classical.brokers) {
                    if (!b.isIdle()) {
                        return;
                    }
                }
            }
            if (quantum != null && !quantum.idle()) {
                return;
            }
            if (network != null && !network.entity.isIdle()) {
                return;
            }
            if (quantum != null && quantum.injector != null && !quantum.injector.isStopped()) {
                quantum.injector.stop();
            }
            if (classical != null) {
                for (ClassicalBroker b : classical.brokers) {
                    if (b.holdOpen) {
                        b.release();
                    }
                }
            }
        }

        private Result result(double endTime, long wallMillis) {
            int sides = (classical != null ? 1 : 0) + (quantum != null ? 1 : 0) + (network != null ? 1 : 0);
            Mode mode = sides > 1 ? Mode.HYBRID
                    : quantum != null ? Mode.QUANTUM : network != null ? Mode.NETWORK : Mode.CLASSICAL;
            Result r = new Result(config.name, mode, endTime, wallMillis,
                    classical == null ? List.of() : classical.finished(),
                    quantum == null ? List.of() : quantum.finished(), exchange);
            if (network != null) {
                r.entanglement.addAll(network.entity.getRequests());
            }
            return r;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Result
    // ------------------------------------------------------------------------------------------

    /** What a finished simulation produced. */
    public static final class Result {
        private final String name;
        private final Mode mode;
        private final double simulatedTime;
        private final long wallClockMillis;
        private final List<Cloudlet> cloudlets;
        private final List<QTask> qtasks;
        private final Exchange exchange;
        private final List<EntanglementRequest> entanglement = new ArrayList<>();

        private Result(String name, Mode mode, double simulatedTime, long wallClockMillis,
                       List<Cloudlet> cloudlets, List<QTask> qtasks, Exchange exchange) {
            this.name = name;
            this.mode = mode;
            this.simulatedTime = simulatedTime;
            this.wallClockMillis = wallClockMillis;
            this.cloudlets = Collections.unmodifiableList(new ArrayList<>(cloudlets));
            this.qtasks = Collections.unmodifiableList(new ArrayList<>(qtasks));
            this.exchange = exchange;
        }

        /** The simulation's label. */
        public String name() {
            return name;
        }

        /** Which platforms took part. */
        public Mode mode() {
            return mode;
        }

        /** The simulated time at which the last event happened, in seconds. */
        public double simulatedTime() {
            return simulatedTime;
        }

        /** Real time the run took, in milliseconds. */
        public long wallClockMillis() {
            return wallClockMillis;
        }

        /** Finished classical cloudlets (empty for {@code runCloudSim}/{@code runHybrid} raw runs). */
        public List<Cloudlet> cloudlets() {
            return cloudlets;
        }

        /** Returned quantum tasks (empty for {@code runIQuantum}/{@code runHybrid} raw runs). */
        public List<QTask> qtasks() {
            return qtasks;
        }

        /** Everything that was written to the shared {@link Exchange} during the run. */
        public Exchange exchange() {
            return exchange;
        }

        /** Every entanglement request of the network side (empty without one). */
        public List<EntanglementRequest> entanglementRequests() {
            return Collections.unmodifiableList(entanglement);
        }

        /** True if every cloudlet, quantum task and entanglement request finished successfully. */
        public boolean allSucceeded() {
            return cloudlets.stream().allMatch(c -> c.getStatus() == Cloudlet.CloudletStatus.SUCCESS)
                    && qtasks.stream().allMatch(t -> t.getQTaskStatus() == QTask.SUCCESS)
                    && entanglement.stream().allMatch(EntanglementRequest::isCompleted);
        }

        /** A readable report of the run (tables of cloudlets and quantum tasks, and the exchange log). */
        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("== %s [%s]: simulated %.2f s, ran in %d ms%n", name, mode, simulatedTime,
                    wallClockMillis));
            if (!cloudlets.isEmpty()) {
                sb.append(String.format("%nClassical (CloudSim) cloudlets%n"));
                sb.append(String.format("%-9s %-10s %-11s %-6s %10s %12s %12s%n",
                        "Cloudlet", "Status", "Datacenter", "VM", "CPU time", "Start", "Finish"));
                for (Cloudlet c : cloudlets) {
                    sb.append(String.format("%-9d %-10s %-11d %-6d %10.2f %12.2f %12.2f%n",
                            c.getCloudletId(), c.getStatus(), c.getResourceId(), c.getGuestId(),
                            c.getActualCPUTime(), c.getExecStartTime(), c.getFinishTime()));
                }
            }
            if (!qtasks.isEmpty()) {
                sb.append(String.format("%nQuantum (iQuantum) tasks%n"));
                sb.append(String.format("%-6s %-26s %-11s %-6s %10s %12s %12s%n",
                        "QTask", "Status", "QDatacenter", "QNode", "QPU time", "Start", "Finish"));
                for (QTask t : qtasks) {
                    boolean ok = t.getQTaskStatus() == QTask.SUCCESS;
                    sb.append(String.format("%-6d %-26s %-11s %-6s %10s %12s %12s%n",
                            t.getQTaskId(), ok ? "SUCCESS" : shortStatus(t),
                            ok ? String.valueOf(t.getResourceId()) : "-",
                            ok ? String.valueOf(t.getQNodeId()) : "-",
                            ok ? String.format("%.2f", t.getActualQPUTime()) : "-",
                            ok ? String.format("%.2f", t.getExecStartTime()) : "-",
                            ok ? String.format("%.2f", t.getFinishTime()) : "-"));
                }
            }
            if (!exchange.history().isEmpty()) {
                sb.append(String.format("%nData exchanged between the platforms%n"));
                for (Exchange.Entry e : exchange.history()) {
                    sb.append(String.format("  t=%-10.2f %s = %s%n", e.time(), e.key(), e.value()));
                }
            }
            return sb.toString();
        }

        private static String shortStatus(QTask t) {
            return switch (t.getQTaskStatus()) {
                case QTask.FAILED_QUBITS_INSUFFICIENT -> "FAILED: not enough qubits";
                case QTask.FAILED_GATES_INSUFFICIENT -> "FAILED: unsupported gates";
                case QTask.FAILED_QUBIT_MAP -> "FAILED: no qubit mapping";
                default -> t.getQTaskStatusString();
            };
        }

        /** Prints {@link #summary()}. Works even when the simulation log was silenced with {@code quiet(true)}. */
        public void print(PrintStream out) {
            out.print(summary());
        }
    }
}
