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
import java.util.List;

/** Null-safe reads from QPUTwin's JSON responses, where optional fields are absent or {@code null}. */
final class Json {

    private Json() {
    }

    static boolean present(JsonObject o, String key) {
        return o != null && o.has(key) && !o.get(key).isJsonNull();
    }

    static String string(JsonObject o, String key, String fallback) {
        return present(o, key) ? o.get(key).getAsString() : fallback;
    }

    static double number(JsonObject o, String key, double fallback) {
        return present(o, key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsDouble() : fallback;
    }

    static int integer(JsonObject o, String key, int fallback) {
        return present(o, key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : fallback;
    }

    static JsonObject object(JsonObject o, String key) {
        return present(o, key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : new JsonObject();
    }

    static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (present(o, key) && o.get(key).isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray(key)) {
                out.add(e.getAsString());
            }
        }
        return out;
    }

    static JsonArray array(JsonObject o, String key) {
        return present(o, key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }
}
