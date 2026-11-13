/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.policies.qtasks.QTaskDurationModel;
import org.iquantum.policies.qtasks.QTaskSchedulerDurationBased;
import org.iquantum.tasks.QTask;

/**
 * A QTask scheduler that executes every QTask on a QPUTwin digital twin when the QTask starts, and keeps it on
 * the QNode for the hardware time the twin estimates for the job.
 * <p>
 * A QTask with an OpenQASM circuit in its {@value #QASM} attribute runs that circuit. Other QTasks (abstract
 * qubits × layers × shots, as in iQuantum's datasets) run a reproducible brickwork circuit of the same width
 * from {@link CircuitSynthesizer}, as long as it is narrow enough to simulate; deeper ones run a truncated circuit
 * whose run time is scaled to the full depth. After the run the QTask carries the attributes {@value #RESULT},
 * {@value #COUNTS} and {@value #HARDWARE_SECONDS}, and, when comparison with the ideal emulator is on,
 * {@value #FIDELITY}. If QPUTwin cannot be used, the QTask falls back to iQuantum's CLOPS timing and gets
 * {@value #ERROR} or {@value #SKIPPED}.
 */
public class QPUTwinExecutionScheduler extends QTaskSchedulerDurationBased {

    /** QTask attribute: OpenQASM source to run. */
    public static final String QASM = "qasm";
    /** QTask attribute: the {@link QPUTwinResult}. */
    public static final String RESULT = "qputwin.result";
    /** QTask attribute: the measurement counts. */
    public static final String COUNTS = "qputwin.counts";
    /** QTask attribute: the hardware time used as the execution time (seconds). */
    public static final String HARDWARE_SECONDS = "qputwin.hardwareSeconds";
    /** QTask attribute: Hellinger fidelity of the noisy counts against the ideal emulator. */
    public static final String FIDELITY = "qputwin.hellingerFidelity";
    /** QTask attribute: why QPUTwin could not run the QTask. */
    public static final String ERROR = "qputwin.error";
    /** QTask attribute: why the QTask was not sent to QPUTwin. */
    public static final String SKIPPED = "qputwin.skipped";

    /** How QTasks are run on the twin. */
    public static final class Options {
        private boolean noisy = true;
        private double noiseScale = 1.0;
        private boolean compareWithIdeal;
        private int maxSynthesizedQubits = 12;
        private int maxSynthesizedLayers = 64;
        private boolean failOnError;
        private long seed;

        /** @return the default options: calibrated noise, no ideal comparison, fall back on errors */
        public static Options defaults() {
            return new Options();
        }

        /**
         * @param scale noise scale (1 = as calibrated); 0 or {@link #ideal()} for the ideal emulator
         * @return these options
         */
        public Options noise(double scale) {
            this.noisy = true;
            this.noiseScale = scale;
            return this;
        }

        /** @return these options, set to run the ideal emulator */
        public Options ideal() {
            this.noisy = false;
            return this;
        }

        /**
         * @param compare also run the ideal emulator and record the Hellinger fidelity of the noisy counts
         * @return these options
         */
        public Options compareWithIdeal(boolean compare) {
            this.compareWithIdeal = compare;
            return this;
        }

        /**
         * @param qubits widest abstract QTask turned into a circuit (wider ones use CLOPS timing)
         * @param layers deepest circuit synthesized (deeper ones are truncated and their time scaled)
         * @return these options
         */
        public Options synthesisLimits(int qubits, int layers) {
            if (qubits <= 0 || layers <= 0) {
                throw new IllegalArgumentException("limits must be positive");
            }
            this.maxSynthesizedQubits = qubits;
            this.maxSynthesizedLayers = layers;
            return this;
        }

        /**
         * @param fail throw (and stop the simulation) when QPUTwin rejects a QTask, instead of falling back
         * @return these options
         */
        public Options failOnError(boolean fail) {
            this.failOnError = fail;
            return this;
        }

        /**
         * @param seed base sampling seed (the QTask id is added to it)
         * @return these options
         */
        public Options seed(long seed) {
            this.seed = seed;
            return this;
        }
    }

    private final QPUTwinClient client;
    private final String backend;

    /**
     * @param client  the QPUTwin client
     * @param backend the twin's backend id
     * @param options how QTasks are run
     */
    public QPUTwinExecutionScheduler(QPUTwinClient client, String backend, Options options) {
        super(model(client, backend, options));
        this.client = client;
        this.backend = backend;
    }

    /** @return the QPUTwin client */
    public QPUTwinClient getClient() {
        return client;
    }

    /** @return the backend id */
    public String getBackend() {
        return backend;
    }

    private static QTaskDurationModel model(QPUTwinClient client, String backend, Options o) {
        QTaskDurationModel clops = QTaskDurationModel.clops();
        return (QTask task, QNode node) -> {
            String qasm = task.getAttribute(QASM) instanceof String s ? s : null;
            double depthScale = 1.0;
            if (qasm == null) {
                if (task.getNumQubits() > o.maxSynthesizedQubits) {
                    task.setAttribute(SKIPPED, task.getNumQubits() + " qubits exceed the synthesis limit of "
                            + o.maxSynthesizedQubits);
                    return clops.durationOf(task, node);
                }
                int layers = Math.min(task.getNumLayers(), o.maxSynthesizedLayers);
                depthScale = (double) task.getNumLayers() / layers;
                qasm = CircuitSynthesizer.layered(task.getNumQubits(), layers, o.seed + task.getQTaskId());
            }
            try {
                QPUTwinJob job = QPUTwinJob.of(backend, qasm).shots(task.getNumShots()).seed(o.seed + task.getQTaskId());
                if (o.noisy) {
                    job.noise(o.noiseScale);
                } else {
                    job.ideal();
                }
                QPUTwinResult result = client.run(job);
                task.setAttribute(RESULT, result);
                task.setAttribute(COUNTS, result.counts());
                if (o.compareWithIdeal && o.noisy) {
                    QPUTwinResult ideal = client.run(QPUTwinJob.of(backend, qasm).shots(task.getNumShots())
                            .seed(o.seed + task.getQTaskId()).ideal());
                    task.setAttribute(FIDELITY, result.hellingerFidelity(ideal));
                }
                double seconds = hardwareSeconds(result, task.getNumShots(), depthScale);
                if (!(seconds > 0)) {
                    task.setAttribute(ERROR, "QPUTwin returned no hardware-time estimate");
                    return clops.durationOf(task, node);
                }
                task.setAttribute(HARDWARE_SECONDS, seconds);
                return seconds;
            } catch (QPUTwinException e) {
                if (o.failOnError) {
                    throw e;
                }
                task.setAttribute(ERROR, e.getMessage());
                return clops.durationOf(task, node);
            }
        };
    }

    /**
     * The job's hardware time; for a truncated circuit the per-shot circuit time is scaled to the full depth
     * while the per-shot overhead is kept.
     */
    private static double hardwareSeconds(QPUTwinResult r, int shots, double depthScale) {
        if (depthScale == 1.0 || Double.isNaN(r.circuitDurationMicros())) {
            return r.estimatedJobSeconds();
        }
        double circuit = r.circuitDurationMicros() * 1e-6 * shots;
        double overhead = Math.max(0, r.estimatedJobSeconds() - circuit);
        return circuit * depthScale + overhead;
    }
}
