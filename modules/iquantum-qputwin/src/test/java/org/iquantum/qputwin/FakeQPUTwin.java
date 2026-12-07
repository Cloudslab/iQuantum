package org.iquantum.qputwin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A stand-in for the QPUTwin orchestrator, serving responses captured from the real API, so the client and the
 * scheduler can be tested without a running QPUTwin.
 */
final class FakeQPUTwin implements AutoCloseable {

    final List<JsonObject> jobsReceived = new ArrayList<>();
    final List<String> authHeaders = new ArrayList<>();
    private final HttpServer server;

    FakeQPUTwin() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    static JsonObject fixture(String name) {
        try (InputStream in = FakeQPUTwin.class.getResourceAsStream("/qputwin/" + name)) {
            return JsonParser.parseString(new String(Objects.requireNonNull(in).readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String query = ex.getRequestURI().getQuery();
        authHeaders.add(ex.getRequestHeaders().getFirst("authorization"));
        try {
            if (path.equals("/health")) {
                JsonObject h = new JsonObject();
                h.addProperty("status", "ok");
                reply(ex, 200, h);
            } else if (path.equals("/v1/backends")) {
                JsonArray list = new JsonArray();
                for (String id : List.of("ibm_heron", "ionq_forte")) {
                    JsonObject d = fixture("device-" + id + ".json");
                    JsonObject row = new JsonObject();
                    row.addProperty("id", id);
                    row.addProperty("status", "online");
                    row.addProperty("vendor", d.get("vendor").getAsString());
                    row.addProperty("name", d.get("name").getAsString());
                    row.addProperty("technology", d.get("technology").getAsString());
                    row.addProperty("n_physical", d.get("n_physical").getAsInt());
                    row.addProperty("connectivity", d.get("connectivity").getAsString());
                    list.add(row);
                }
                JsonObject body = new JsonObject();
                body.add("backends", list);
                reply(ex, 200, body);
            } else if (path.startsWith("/v1/backends/")) {
                String id = path.substring("/v1/backends/".length());
                if (id.equals("ibm_heron") || id.equals("ionq_forte")) {
                    reply(ex, 200, fixture("device-" + id + ".json"));
                } else {
                    reply(ex, 404, error("UnknownBackendError", "unknown backend '" + id + "'"));
                }
            } else if (path.equals("/v1/jobs") && ex.getRequestMethod().equals("POST")) {
                JsonObject job = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                synchronized (jobsReceived) {
                    jobsReceived.add(job);
                }
                String backend = job.get("backend").getAsString();
                if (!backend.equals("ibm_heron") && !backend.equals("ionq_forte")) {
                    reply(ex, 404, error("UnknownBackendError", "unknown backend '" + backend + "'"));
                    return;
                }
                if (job.get("qasm").getAsString().contains("cx q[0],q[2]")) {
                    reply(ex, 422, error("TopologicalCompilationError", "physical qubits 0 and 2 are not coupled"));
                    return;
                }
                if (query != null && query.contains("mode=async")) {
                    JsonObject accepted = new JsonObject();
                    accepted.addProperty("job_id", "async-1");
                    accepted.addProperty("status", "QUEUED");
                    reply(ex, 202, accepted);
                    return;
                }
                reply(ex, 200, completed(job.get("shots").getAsInt()));
            } else if (path.startsWith("/v1/jobs/")) {
                JsonObject view = completed(1024);
                view.addProperty("job_id", path.substring("/v1/jobs/".length()));
                reply(ex, 200, view);
            } else {
                reply(ex, 404, error("NotFound", path));
            }
        } catch (RuntimeException e) {
            reply(ex, 500, error("InternalError", e.toString()));
        }
    }

    /** The captured Bell-state job, rescaled to the requested number of shots. */
    private static JsonObject completed(int shots) {
        JsonObject body = fixture("job-bell-ibm_heron.json");
        JsonObject result = body.getAsJsonObject("result");
        result.addProperty("shots", shots);
        JsonObject counts = new JsonObject();
        counts.addProperty("00", shots / 2);
        counts.addProperty("11", shots - shots / 2);
        result.add("counts", counts);
        return body;
    }

    private static JsonObject error(String type, String message) {
        JsonObject err = new JsonObject();
        err.addProperty("type", type);
        err.addProperty("message", message);
        JsonObject body = new JsonObject();
        body.addProperty("status", "REJECTED");
        body.add("error", err);
        return body;
    }

    private static void reply(HttpExchange ex, int status, JsonObject body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("content-type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
