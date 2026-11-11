/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The profile of one QPUTwin digital twin, as served by {@code GET /v1/backends/{id}}: qubits, coupling map,
 * native gates and calibration (gate fidelities and durations, readout errors, coherence times).
 *
 * @param id             backend id, for example {@code "ibm_heron"}
 * @param vendor         the vendor
 * @param name           the processor name
 * @param technology     {@code trapped_ion} or {@code superconducting}
 * @param numQubits      physical qubits
 * @param connectivity   coupling-map kind ({@code all_to_all}, {@code grid} or {@code graph})
 * @param edges          coupled qubit pairs, each listed once
 * @param oneQubitGates  native single-qubit gates
 * @param twoQubitGates  native two-qubit gates
 * @param virtualGates   native virtual (zero-duration) gates
 * @param gateFidelity   average gate fidelity per native gate
 * @param gateDurationNs duration per native gate
 * @param readoutP01     probability of reading 1 after preparing 0
 * @param readoutP10     probability of reading 0 after preparing 1
 * @param readoutNs      readout duration
 * @param t1Us           T1 ({@code NaN} if not published)
 * @param t2Us           T2 ({@code NaN} if not published)
 * @param shotOverheadUs per-shot overhead such as the repetition delay ({@code NaN} if unknown)
 * @param maxSimQubits   widest circuit the twin will simulate
 * @param disabledQubits qubits the calibration marks unusable
 */
public record QPUTwinDevice(String id, String vendor, String name, String technology, int numQubits,
                            String connectivity, List<int[]> edges, List<String> oneQubitGates,
                            List<String> twoQubitGates, List<String> virtualGates,
                            Map<String, Double> gateFidelity, Map<String, Double> gateDurationNs,
                            double readoutP01, double readoutP10, double readoutNs, double t1Us, double t2Us,
                            double shotOverheadUs, int maxSimQubits, Set<Integer> disabledQubits) {

    /**
     * One row of {@code GET /v1/backends}.
     *
     * @param id           backend id
     * @param status       {@code online} or {@code offline}
     * @param vendor       vendor
     * @param name         processor name
     * @param technology   technology
     * @param numQubits    physical qubits
     * @param connectivity connectivity summary
     * @param description  description
     */
    public record Summary(String id, String status, String vendor, String name, String technology, int numQubits,
                          String connectivity, String description) {

        /** @return whether the twin answered its health check */
        public boolean online() {
            return "online".equals(status);
        }
    }

    /**
     * @param d the JSON body of {@code GET /v1/backends/{id}}
     * @return the device profile
     */
    public static QPUTwinDevice parse(JsonObject d) {
        int n = d.get("n_physical").getAsInt();
        JsonObject coupling = Json.object(d, "coupling_map");
        String kind = Json.string(coupling, "kind", Json.string(d, "connectivity", "graph"));
        List<int[]> edges = new ArrayList<>();
        JsonArray list = Json.array(coupling, "edges");
        if (!list.isEmpty()) {
            for (JsonElement e : list) {
                JsonArray pair = e.getAsJsonArray();
                edges.add(new int[]{pair.get(0).getAsInt(), pair.get(1).getAsInt()});
            }
        } else if ("all_to_all".equals(kind)) {
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    edges.add(new int[]{i, j});
                }
            }
        }
        JsonObject gates = Json.object(d, "native_gates");
        JsonObject cal = Json.object(d, "calibration");
        Map<String, Double> fidelity = new LinkedHashMap<>();
        Map<String, Double> duration = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> g : Json.object(cal, "gates").entrySet()) {
            JsonObject spec = g.getValue().getAsJsonObject();
            fidelity.put(g.getKey(), Json.number(spec, "fidelity", Double.NaN));
            duration.put(g.getKey(), Json.number(spec, "duration_ns", Double.NaN));
        }
        JsonObject readout = Json.object(cal, "readout");
        JsonObject coherence = Json.object(cal, "coherence");
        Set<Integer> disabled = new TreeSet<>();
        for (JsonElement e : Json.array(coupling, "disabled_qubits")) {
            disabled.add(e.getAsInt());
        }
        return new QPUTwinDevice(
                d.get("id").getAsString(), Json.string(d, "vendor", ""), Json.string(d, "name", ""),
                Json.string(d, "technology", ""), n, kind, Collections.unmodifiableList(edges),
                Json.strings(gates, "one_qubit"), Json.strings(gates, "two_qubit"), Json.strings(gates, "virtual"),
                Collections.unmodifiableMap(fidelity), Collections.unmodifiableMap(duration),
                Json.number(readout, "p01", 0), Json.number(readout, "p10", 0),
                Json.number(readout, "duration_ns", Double.NaN),
                Json.number(coherence, "t1_us", Double.NaN), Json.number(coherence, "t2_us", Double.NaN),
                Json.number(cal, "shot_overhead_us", Double.NaN),
                Json.integer(Json.object(d, "emulator"), "max_sim_qubits", n),
                Collections.unmodifiableSet(disabled));
    }

    /** @return the mean error (1 - fidelity) of the native two-qubit gates */
    public double twoQubitError() {
        return 1 - mean(twoQubitGates, gateFidelity, Double.NaN);
    }

    /** @return the mean error of the physical (non-virtual) native single-qubit gates */
    public double oneQubitError() {
        return 1 - mean(physical(oneQubitGates), gateFidelity, Double.NaN);
    }

    /** @return the mean duration of the native two-qubit gates, in ns */
    public double twoQubitDurationNs() {
        return mean(twoQubitGates, gateDurationNs, Double.NaN);
    }

    /** @return the mean duration of the physical native single-qubit gates, in ns */
    public double oneQubitDurationNs() {
        return mean(physical(oneQubitGates), gateDurationNs, Double.NaN);
    }

    /** @return the mean readout assignment error */
    public double readoutError() {
        return (readoutP01 + readoutP10) / 2;
    }

    private List<String> physical(List<String> gates) {
        List<String> out = new ArrayList<>(gates);
        out.removeAll(virtualGates);
        return out.isEmpty() ? gates : out;
    }

    private static double mean(List<String> gates, Map<String, Double> values, double fallback) {
        double sum = 0;
        int count = 0;
        for (String g : gates) {
            Double v = values.get(g);
            if (v != null && !v.isNaN()) {
                sum += v;
                count++;
            }
        }
        return count == 0 ? fallback : sum / count;
    }
}
