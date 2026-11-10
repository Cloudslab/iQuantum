/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A client for the QPUTwin REST API. QPUTwin runs as its own service (one orchestrator and a worker per digital
 * twin); this client only talks to its public endpoints, so QPUTwin itself stays untouched.
 * <p>
 * The service address comes from {@link #fromEnvironment()}: the system property {@code qputwin.url}, else the
 * environment variable {@code QPUTWIN_URL}, else {@value #DEFAULT_URL}. An API key, if the service requires one,
 * comes from {@code qputwin.apiKey} or {@code QPUTWIN_API_KEY} and is sent as a bearer token.
 */
public final class QPUTwinClient {

    /** Where a local QPUTwin orchestrator listens by default. */
    public static final String DEFAULT_URL = "http://localhost:8000";

    private static final Set<String> FINISHED = Set.of("COMPLETED", "FAILED", "REJECTED", "CANCELLED", "EXPIRED");

    private final URI base;
    private final String apiKey;
    private final String clientName;
    private final Duration timeout;
    private final HttpClient http;

    /**
     * @param baseUrl the orchestrator URL, for example {@code http://localhost:8000}
     */
    public QPUTwinClient(String baseUrl) {
        this(baseUrl, null, "iquantum2", Duration.ofMinutes(10));
    }

    /**
     * @param baseUrl    the orchestrator URL
     * @param apiKey     the API key, or {@code null} when authentication is off
     * @param clientName the name QPUTwin uses for fair-share scheduling
     * @param timeout    the timeout of one request
     */
    public QPUTwinClient(String baseUrl, String apiKey, String clientName, Duration timeout) {
        String url = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.base = URI.create(url);
        this.apiKey = apiKey == null || apiKey.isBlank() ? null : apiKey;
        this.clientName = clientName;
        this.timeout = timeout;
        // QPUTwin serves HTTP/1.1; an h2c upgrade attempt on a request with a body is rejected by its server
        this.http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    /**
     * @return a client configured from {@code qputwin.url} / {@code QPUTWIN_URL} and
     * {@code qputwin.apiKey} / {@code QPUTWIN_API_KEY}
     */
    public static QPUTwinClient fromEnvironment() {
        String url = setting("qputwin.url", "QPUTWIN_URL", DEFAULT_URL);
        String key = setting("qputwin.apiKey", "QPUTWIN_API_KEY", null);
        return new QPUTwinClient(url, key, "iquantum2", Duration.ofMinutes(10));
    }

    private static String setting(String property, String env, String fallback) {
        String v = System.getProperty(property);
        if (v == null || v.isBlank()) {
            v = System.getenv(env);
        }
        return v == null || v.isBlank() ? fallback : v;
    }

    /** @return the orchestrator URL */
    public String baseUrl() {
        return base.toString();
    }

    /**
     * @return whether the orchestrator answers its health check
     */
    public boolean isAvailable() {
        try {
            return "ok".equals(Json.string(get("/health"), "status", ""));
        } catch (QPUTwinException e) {
            return false;
        }
    }

    /** @return the body of {@code GET /health} */
    public JsonObject health() {
        return get("/health");
    }

    /** @return the digital twins the orchestrator serves ({@code GET /v1/backends}) */
    public List<QPUTwinDevice.Summary> listBackends() {
        List<QPUTwinDevice.Summary> out = new ArrayList<>();
        for (JsonElement e : Json.array(get("/v1/backends"), "backends")) {
            JsonObject b = e.getAsJsonObject();
            out.add(new QPUTwinDevice.Summary(b.get("id").getAsString(), Json.string(b, "status", "unknown"),
                    Json.string(b, "vendor", ""), Json.string(b, "name", ""), Json.string(b, "technology", ""),
                    Json.integer(b, "n_physical", 0), Json.string(b, "connectivity", ""),
                    Json.string(b, "description", "")));
        }
        return out;
    }

    /**
     * @param backendId the backend id
     * @return the twin's profile ({@code GET /v1/backends/{id}})
     */
    public QPUTwinDevice device(String backendId) {
        return QPUTwinDevice.parse(get("/v1/backends/" + backendId));
    }

    /**
     * Runs a job synchronously ({@code POST /v1/jobs}).
     *
     * @param job the job
     * @return the result
     * @throws QPUTwinException if QPUTwin rejects or fails the job, or cannot be reached
     */
    public QPUTwinResult run(QPUTwinJob job) {
        return QPUTwinResult.parse(send("POST", "/v1/jobs", job.toJson().toString()));
    }

    /**
     * Queues a job ({@code POST /v1/jobs?mode=async}).
     *
     * @param job the job
     * @return the job id, to pass to {@link #await(String, Duration)}
     */
    public String submit(QPUTwinJob job) {
        return send("POST", "/v1/jobs?mode=async", job.toJson().toString()).get("job_id").getAsString();
    }

    /**
     * Waits for a queued job, long-polling {@code GET /v1/jobs/{id}}.
     *
     * @param jobId   the job id
     * @param maxWait how long to wait at most
     * @return the result
     * @throws QPUTwinException if the job failed or did not finish in time
     */
    public QPUTwinResult await(String jobId, Duration maxWait) {
        long deadline = System.nanoTime() + maxWait.toNanos();
        while (true) {
            long left = Math.max(0, (deadline - System.nanoTime()) / 1_000_000_000L);
            JsonObject view = get("/v1/jobs/" + jobId + "?wait=" + Math.min(30, Math.max(1, left)));
            String status = Json.string(view, "status", "");
            if ("COMPLETED".equals(status)) {
                return QPUTwinResult.parse(view);
            }
            if (FINISHED.contains(status)) {
                throw errorOf(view, Json.integer(view, "http_status", 0));
            }
            if (System.nanoTime() > deadline) {
                throw new QPUTwinException("Timeout", "job " + jobId + " still " + status, 0, null);
            }
        }
    }

    /**
     * Cancels a queued job ({@code DELETE /v1/jobs/{id}}).
     *
     * @param jobId the job id
     * @return the job's state after cancellation
     */
    public JsonObject cancel(String jobId) {
        return send("DELETE", "/v1/jobs/" + jobId, null);
    }

    private JsonObject get(String path) {
        return send("GET", path, null);
    }

    private JsonObject send(String method, String path, String body) {
        HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(timeout)
                .header("accept", "application/json")
                .header("x-qputwin-client", clientName);
        if (apiKey != null) {
            rb.header("authorization", "Bearer " + apiKey);
        }
        if (body != null) {
            rb.header("content-type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            rb.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> resp;
        try {
            resp = http.send(rb.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new QPUTwinException("ConnectionError", "cannot reach QPUTwin at " + base + ": " + e.getMessage(),
                    0, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new QPUTwinException("Interrupted", "request to " + base + path + " interrupted", 0, e);
        }
        JsonObject json;
        try {
            JsonElement parsed = JsonParser.parseString(resp.body());
            json = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            throw new QPUTwinException("ProtocolError", "QPUTwin returned non-JSON (HTTP " + resp.statusCode() + ")",
                    resp.statusCode(), e);
        }
        if (resp.statusCode() >= 400 || Json.present(json, "error")) {
            throw errorOf(json, resp.statusCode());
        }
        return json;
    }

    private static QPUTwinException errorOf(JsonObject json, int status) {
        JsonObject error = Json.object(json, "error");
        String message = Json.string(error, "message", "HTTP " + status);
        JsonObject details = Json.object(error, "details");
        if (!details.isEmpty()) {
            message += " " + details;
        }
        return new QPUTwinException(Json.string(error, "type", "QPUTwinError"), message, status, null);
    }
}
