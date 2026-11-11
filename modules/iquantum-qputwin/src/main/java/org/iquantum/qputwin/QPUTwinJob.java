/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import com.google.gson.JsonObject;

/**
 * A job for the QPUTwin API ({@code POST /v1/jobs}): an OpenQASM circuit, a backend and execution options.
 */
public final class QPUTwinJob {

    /** How QPUTwin handles gates that are not native to the device. */
    public enum Compilation {
        /** Compile standard gates to the native gate set. */
        NATIVE,
        /** Reject non-native gates. */
        STRICT
    }

    private final String backend;
    private final String qasm;
    private int shots = 1024;
    private Long seed;
    private Compilation compilation = Compilation.NATIVE;
    private boolean noisy = true;
    private double noiseScale = 1.0;
    private boolean routing = true;
    private String engine = "auto";
    private int priority = 5;

    private QPUTwinJob(String backend, String qasm) {
        if (backend == null || backend.isBlank() || qasm == null || qasm.isBlank()) {
            throw new IllegalArgumentException("backend and qasm must not be blank");
        }
        this.backend = backend;
        this.qasm = qasm;
    }

    /**
     * A job with the defaults: 1024 shots, native compilation, the device's calibrated noise, SABRE routing.
     *
     * @param backend the backend id, for example {@code "ibm_heron"}
     * @param qasm    OpenQASM 2.0 or 3 source
     * @return the job
     */
    public static QPUTwinJob of(String backend, String qasm) {
        return new QPUTwinJob(backend, qasm);
    }

    /**
     * @param shots the number of shots
     * @return this job
     */
    public QPUTwinJob shots(int shots) {
        if (shots <= 0) {
            throw new IllegalArgumentException("shots must be positive");
        }
        this.shots = shots;
        return this;
    }

    /**
     * @param seed the sampling seed (reproducible results)
     * @return this job
     */
    public QPUTwinJob seed(long seed) {
        if (seed < 0) {
            throw new IllegalArgumentException("seed must be non-negative");
        }
        this.seed = seed;
        return this;
    }

    /**
     * @param compilation native or strict compilation
     * @return this job
     */
    public QPUTwinJob compilation(Compilation compilation) {
        this.compilation = compilation;
        return this;
    }

    /**
     * Runs the ideal emulator instead of the calibrated noise model.
     *
     * @return this job
     */
    public QPUTwinJob ideal() {
        this.noisy = false;
        return this;
    }

    /**
     * Uses the device's calibrated noise, every error rate multiplied by {@code scale}.
     *
     * @param scale the noise scale (1 = as calibrated)
     * @return this job
     */
    public QPUTwinJob noise(double scale) {
        if (scale < 0) {
            throw new IllegalArgumentException("noise scale must be non-negative");
        }
        this.noisy = true;
        this.noiseScale = scale;
        return this;
    }

    /**
     * @param enabled whether QPUTwin may insert SWAPs (SABRE) to fit the device's coupling map
     * @return this job
     */
    public QPUTwinJob routing(boolean enabled) {
        this.routing = enabled;
        return this;
    }

    /**
     * @param engine {@code auto}, {@code statevector}, {@code density_matrix} or {@code trajectory}
     * @return this job
     */
    public QPUTwinJob engine(String engine) {
        this.engine = engine;
        return this;
    }

    /**
     * @param priority asynchronous-queue priority, 0 to 9 (9 runs first)
     * @return this job
     */
    public QPUTwinJob priority(int priority) {
        if (priority < 0 || priority > 9) {
            throw new IllegalArgumentException("priority must be in [0, 9]");
        }
        this.priority = priority;
        return this;
    }

    /** @return the backend id */
    public String backend() {
        return backend;
    }

    /** @return the circuit */
    public String qasm() {
        return qasm;
    }

    /** @return the number of shots */
    public int shots() {
        return shots;
    }

    /** @return whether the calibrated noise model is used */
    public boolean isNoisy() {
        return noisy;
    }

    /**
     * @return the request body of {@code POST /v1/jobs}
     */
    public JsonObject toJson() {
        JsonObject body = new JsonObject();
        body.addProperty("backend", backend);
        body.addProperty("qasm", qasm);
        body.addProperty("shots", shots);
        if (seed != null) {
            body.addProperty("seed", seed);
        }
        body.addProperty("priority", priority);
        JsonObject options = new JsonObject();
        options.addProperty("compilation", compilation.name().toLowerCase());
        options.addProperty("engine", engine);
        if (noisy) {
            JsonObject noise = new JsonObject();
            noise.addProperty("model", "device");
            noise.addProperty("scale", noiseScale);
            options.add("noise", noise);
        }
        if (routing) {
            JsonObject r = new JsonObject();
            r.addProperty("method", "sabre");
            options.add("routing", r);
        }
        body.add("options", options);
        return body;
    }
}
