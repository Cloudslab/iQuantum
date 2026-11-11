/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The outcome of a QPUTwin job: measurement counts, what the native-gate compiler produced, the estimated
 * hardware run time, and the emulator's latency telemetry.
 *
 * @param jobId                    the QPUTwin job id
 * @param backend                  the backend id
 * @param shots                    the shots taken
 * @param seed                     the sampling seed QPUTwin used
 * @param counts                   bitstring counts (clbit 0 rightmost, as in OpenQASM)
 * @param nativeDepth              depth of the compiled native circuit
 * @param nativeTwoQubitGates      two-qubit gates after compilation (and routing)
 * @param estimatedJobSeconds      estimated wall-clock time of the whole job on the real device
 * @param circuitDurationMicros    estimated duration of one shot of the circuit
 * @param emulatorComputeMillis    time QPUTwin's engine spent simulating
 * @param roundtripMillis          time QPUTwin spent on the request, end to end
 * @param raw                      the complete response
 */
public record QPUTwinResult(String jobId, String backend, int shots, long seed, Map<String, Long> counts,
                            int nativeDepth, int nativeTwoQubitGates, double estimatedJobSeconds,
                            double circuitDurationMicros, double emulatorComputeMillis, double roundtripMillis,
                            JsonObject raw) {

    /**
     * Parses a {@code COMPLETED} job body (synchronous response or {@code GET /v1/jobs/{id}}).
     *
     * @param body the JSON body
     * @return the result
     */
    public static QPUTwinResult parse(JsonObject body) {
        JsonObject result = body.getAsJsonObject("result");
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : result.getAsJsonObject("counts").entrySet()) {
            counts.put(e.getKey(), e.getValue().getAsLong());
        }
        JsonObject compilation = body.has("compilation") && body.get("compilation").isJsonObject()
                ? body.getAsJsonObject("compilation") : new JsonObject();
        JsonObject hw = compilation.has("hardware_time_estimate") && compilation.get("hardware_time_estimate").isJsonObject()
                ? compilation.getAsJsonObject("hardware_time_estimate") : new JsonObject();
        JsonObject telemetry = body.has("telemetry") && body.get("telemetry").isJsonObject()
                ? body.getAsJsonObject("telemetry") : new JsonObject();
        return new QPUTwinResult(
                Json.string(body, "job_id", ""), Json.string(body, "backend", ""),
                result.get("shots").getAsInt(), result.get("seed").getAsLong(),
                Collections.unmodifiableMap(counts),
                Json.integer(compilation, "native_depth", 0), Json.integer(compilation, "native_two_qubit_count", 0),
                Json.number(hw, "estimated_job_duration_s", Double.NaN),
                Json.number(hw, "circuit_duration_us", Double.NaN),
                Json.number(telemetry, "qpu_compute_time_ms", Double.NaN),
                Json.number(telemetry, "total_roundtrip_ms", Double.NaN),
                body);
    }

    /**
     * @param bitstring a measured bitstring
     * @return its observed probability
     */
    public double probability(String bitstring) {
        return (double) counts.getOrDefault(bitstring, 0L) / shots;
    }

    /**
     * The Hellinger fidelity between this distribution and another one, {@code (Σ √(p_i q_i))²}: 1 for
     * identical distributions and 0 for disjoint ones. Comparing a noisy run with an ideal run of the same
     * circuit gives a measure of how much the device's noise degraded the result.
     *
     * @param other the other result
     * @return the Hellinger fidelity
     */
    public double hellingerFidelity(QPUTwinResult other) {
        Set<String> keys = new HashSet<>(counts.keySet());
        keys.addAll(other.counts.keySet());
        double bc = 0;
        for (String k : keys) {
            bc += Math.sqrt(probability(k) * other.probability(k));
        }
        return bc * bc;
    }

    /** @return the most frequent bitstring */
    public String mostFrequent() {
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
    }
}
