/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * QPUTwin comes with iQuantum2: this service makes sure a QPUTwin with the wanted twins is running and returns a
 * client for it.
 * <ol>
 *     <li>If a QPUTwin already answers at {@code QPUTWIN_URL} (default {@code http://localhost:8000}) with every
 *     wanted twin online, it is used as it is.</li>
 *     <li>Otherwise the bundled QPUTwin (the {@code qputwin/} folder of the repository, a git submodule) is installed
 *     with uv on first use and started: one worker per twin and an orchestrator, all on local ports. The processes
 *     stop when the JVM exits. {@code qputwin.url} is set to the new orchestrator, so every
 *     {@link QPUTwinClient#fromEnvironment()} afterwards talks to it.</li>
 * </ol>
 * Settings (system property or environment variable): {@code qputwin.autostart} / {@code QPUTWIN_AUTOSTART}
 * ({@code false} never starts QPUTwin), {@code qputwin.home} / {@code QPUTWIN_HOME} (another QPUTwin checkout),
 * {@code qputwin.twins} / {@code QPUTWIN_TWINS} (comma-separated twins to start, default all seven),
 * {@code qputwin.uv} / {@code QPUTWIN_UV} (the uv to install QPUTwin with, default the one on the {@code PATH}).
 */
public final class QPUTwinService {

    /** Every twin QPUTwin provides. */
    public static final List<String> TWINS = List.of("quantinuum_helios", "ionq_forte", "rigetti_ankaa_3",
            "iqm_emerald", "ibm_heron", "ibm_nighthawk", "google_willow");

    private static final Object LOCK = new Object();
    private static Managed managed;
    private static volatile Consumer<String> log = System.out::println;

    private QPUTwinService() {
    }

    /**
     * @param sink where progress messages go (default standard output)
     */
    public static void setLog(Consumer<String> sink) {
        log = sink == null ? s -> { } : sink;
    }

    /**
     * Ensures QPUTwin is running with every twin of the default set (all seven unless {@code qputwin.twins} says
     * otherwise).
     *
     * @return a client for it
     * @throws QPUTwinException if QPUTwin is not reachable and cannot be started
     */
    public static QPUTwinClient ensure() {
        return ensure(List.of());
    }

    /**
     * @param twins the twins that must be online (empty: any twin of the default set)
     * @return a client for a QPUTwin on which they are online
     * @throws QPUTwinException if QPUTwin is not reachable and cannot be started
     */
    public static QPUTwinClient ensure(Collection<String> twins) {
        Set<String> wanted = new LinkedHashSet<>();
        for (String t : twins) {
            String id = t.trim().toLowerCase(Locale.ROOT);
            if (!TWINS.contains(id)) {
                throw new QPUTwinException("unknown QPUTwin twin '" + t + "'; known: " + String.join(", ", TWINS));
            }
            wanted.add(id);
        }
        synchronized (LOCK) {
            if (managed != null && managed.alive() && managed.twins.containsAll(wanted)) {
                return managed.client;
            }
            QPUTwinClient external = QPUTwinClient.fromEnvironment();
            if (managed == null && external.isAvailable()) {
                Set<String> online = online(external);
                if (wanted.isEmpty() ? !online.isEmpty() : online.containsAll(wanted)) {
                    return external;
                }
                if (configured()) {
                    List<String> missing = wanted.stream().filter(t -> !online.contains(t)).toList();
                    throw new QPUTwinException("QPUTwin at " + external.baseUrl() + " does not run "
                            + (missing.isEmpty() ? "any twin" : String.join(", ", missing)) + "; start those workers "
                            + "or unset QPUTWIN_URL so iQuantum2 starts its own QPUTwin");
                }
            }
            if (!autostart()) {
                throw new QPUTwinException("QPUTwin is not reachable at " + external.baseUrl()
                        + " and starting it is turned off (qputwin.autostart=false)");
            }
            Set<String> start = new LinkedHashSet<>(defaultTwins());
            start.addAll(wanted);
            if (managed != null) {
                start.addAll(managed.twins);
                managed.stop();
                managed = null;
            }
            managed = Managed.start(home(), start);
            System.setProperty("qputwin.url", managed.client.baseUrl());
            return managed.client;
        }
    }

    /** @return whether this JVM started a QPUTwin that is still running */
    public static boolean isManaged() {
        synchronized (LOCK) {
            return managed != null && managed.alive();
        }
    }

    /** @return the twins of the QPUTwin this JVM started (empty if none) */
    public static Set<String> managedTwins() {
        synchronized (LOCK) {
            return managed == null ? Set.of() : Set.copyOf(managed.twins);
        }
    }

    /** Stops the QPUTwin this JVM started, if any. */
    public static void stop() {
        synchronized (LOCK) {
            if (managed != null) {
                String url = managed.client.baseUrl();
                managed.stop();
                managed = null;
                if (url.equals(System.getProperty("qputwin.url"))) {
                    System.clearProperty("qputwin.url");
                }
            }
        }
    }

    /**
     * Installs the bundled QPUTwin (uv sync) without starting it.
     *
     * @return the QPUTwin folder
     */
    public static Path install() {
        Path home = home();
        Managed.sync(home);
        return home;
    }

    /**
     * @param client a client
     * @return the twins online on that QPUTwin
     */
    public static Set<String> online(QPUTwinClient client) {
        Set<String> out = new LinkedHashSet<>();
        for (QPUTwinDevice.Summary s : client.listBackends()) {
            if (s.online()) {
                out.add(s.id());
            }
        }
        return out;
    }

    private static List<String> defaultTwins() {
        String v = setting("qputwin.twins", "QPUTWIN_TWINS");
        if (v == null) {
            return TWINS;
        }
        List<String> out = new ArrayList<>();
        for (String s : v.split(",")) {
            String id = s.trim().toLowerCase(Locale.ROOT);
            if (!id.isEmpty()) {
                if (!TWINS.contains(id)) {
                    throw new QPUTwinException("qputwin.twins: unknown twin '" + id + "'");
                }
                out.add(id);
            }
        }
        return out.isEmpty() ? TWINS : out;
    }

    private static boolean configured() {
        return setting("qputwin.url", "QPUTWIN_URL") != null;
    }

    private static boolean autostart() {
        String v = setting("qputwin.autostart", "QPUTWIN_AUTOSTART");
        return v == null || !v.equalsIgnoreCase("false") && !v.equals("0") && !v.equalsIgnoreCase("no");
    }

    private static String setting(String property, String env) {
        String v = System.getProperty(property);
        if (v == null || v.isBlank()) {
            v = System.getenv(env);
        }
        return v == null || v.isBlank() ? null : v.trim();
    }

    /**
     * @return the QPUTwin checkout: {@code qputwin.home}, else the {@code qputwin/} folder of the iQuantum2
     * repository (found from {@code iquantum.home}, the working directory or the jar's location)
     */
    public static Path home() {
        String explicit = setting("qputwin.home", "QPUTWIN_HOME");
        if (explicit != null) {
            Path p = Path.of(explicit).toAbsolutePath();
            if (!Files.isRegularFile(p.resolve("pyproject.toml"))) {
                throw new QPUTwinException("qputwin.home " + p + " is not a QPUTwin checkout (no pyproject.toml)");
            }
            return p;
        }
        List<Path> roots = new ArrayList<>();
        String ih = System.getProperty("iquantum.home");
        if (ih != null) {
            roots.add(Path.of(ih));
        }
        roots.add(Path.of("").toAbsolutePath());
        try {
            roots.add(Path.of(QPUTwinService.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        } catch (Exception ignored) {
            // no code source: rely on the other roots
        }
        for (Path start : roots) {
            for (Path p = start.toAbsolutePath(); p != null; p = p.getParent()) {
                Path q = p.resolve("qputwin");
                if (Files.isRegularFile(q.resolve("pyproject.toml"))) {
                    return q;
                }
                if (Files.isRegularFile(p.resolve(".gitmodules")) && Files.isDirectory(p.resolve("modules"))) {
                    initSubmodule(p);
                    if (Files.isRegularFile(q.resolve("pyproject.toml"))) {
                        return q;
                    }
                }
            }
        }
        throw new QPUTwinException("the bundled QPUTwin was not found; run ./setup.sh (setup.cmd on Windows) or "
                + "'git submodule update --init qputwin' in the iQuantum2 folder, or set QPUTWIN_HOME to a QPUTwin "
                + "checkout");
    }

    private static void initSubmodule(Path repo) {
        log.accept("Fetching the bundled QPUTwin (git submodule update --init qputwin) ...");
        try {
            Process p = new ProcessBuilder("git", "submodule", "update", "--init", "qputwin").directory(repo.toFile())
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes());
            if (p.waitFor() != 0) {
                log.accept(out.strip());
            }
        } catch (IOException e) {
            log.accept("git is not available: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** A QPUTwin started by this JVM. */
    private static final class Managed {
        private final Set<String> twins;
        private final List<Process> processes;
        private final QPUTwinClient client;
        private final Thread hook;

        private Managed(Set<String> twins, List<Process> processes, QPUTwinClient client) {
            this.twins = twins;
            this.processes = processes;
            this.client = client;
            this.hook = new Thread(this::destroy, "qputwin-stop");
            Runtime.getRuntime().addShutdownHook(hook);
        }

        static Managed start(Path home, Set<String> twins) {
            Path python = sync(home);
            Path logs = logDir();
            log.accept("Starting the bundled QPUTwin (" + twins.size() + " twin" + (twins.size() == 1 ? "" : "s")
                    + ") from " + home + " ...");
            // a port found free can be taken by another program (or another QPUTwin starting at the same time)
            // before QPUTwin binds it; such a process exits at once, and a second attempt uses other ports
            EarlyExit last = null;
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    return launch(home, python, logs, twins, attempt == 1);
                } catch (EarlyExit e) {
                    last = e;
                    log.accept("QPUTwin stopped while starting (" + e.getMessage() + "); trying other ports ...");
                }
            }
            throw last;
        }

        private static Managed launch(Path home, Path python, Path logs, Set<String> twins, boolean preferDefault) {
            List<Process> procs = new ArrayList<>();
            List<Path> files = new ArrayList<>();
            Map<String, String> orchestratorEnv = new LinkedHashMap<>();
            try {
                for (String t : twins) {
                    int port = freePort();
                    Map<String, String> env = Map.of("QPUTWIN_VENDOR", t, "QPUTWIN_PORT", Integer.toString(port),
                            "QPUTWIN_HOST", "127.0.0.1", "QPUTWIN_ACCESS_LOG", "false");
                    Path file = logs.resolve("worker-" + t + ".log");
                    procs.add(spawn(home, python, "qputwin_worker", env, file));
                    files.add(file);
                    orchestratorEnv.put("QPUTWIN_BACKEND_URL_" + t.toUpperCase(Locale.ROOT),
                            "http://127.0.0.1:" + port);
                }
                int port = preferDefault ? portOrFree(8000) : freePort();
                orchestratorEnv.put("QPUTWIN_PORT", Integer.toString(port));
                orchestratorEnv.put("QPUTWIN_HOST", "127.0.0.1");
                orchestratorEnv.put("QPUTWIN_ACCESS_LOG", "false");
                Path file = logs.resolve("orchestrator.log");
                procs.add(spawn(home, python, "qputwin_orchestrator", orchestratorEnv, file));
                files.add(file);
                String key = setting("qputwin.apiKey", "QPUTWIN_API_KEY");
                QPUTwinClient client = new QPUTwinClient("http://127.0.0.1:" + port, key, "iquantum2",
                        Duration.ofMinutes(10));
                Managed m = new Managed(twins, procs, client);
                m.await(Duration.ofSeconds(180), logs, files);
                log.accept("QPUTwin is running at " + client.baseUrl() + " (logs: " + logs + ")");
                return m;
            } catch (RuntimeException | IOException e) {
                procs.forEach(Managed::kill);
                throw e instanceof QPUTwinException q ? q
                        : new QPUTwinException("could not start QPUTwin: " + e.getMessage(), e);
            }
        }

        private void await(Duration limit, Path logs, List<Path> files) {
            long end = System.nanoTime() + limit.toNanos();
            Set<String> online = Set.of();
            while (System.nanoTime() < end) {
                for (int i = 0; i < processes.size(); i++) {
                    Process p = processes.get(i);
                    if (!p.isAlive()) {
                        stop();
                        throw new EarlyExit("a QPUTwin process exited with code " + p.exitValue() + " ("
                                + files.get(i).getFileName() + ": " + tail(files.get(i)) + "); see the logs in "
                                + logs);
                    }
                }
                if (client.isAvailable()) {
                    online = online(client);
                    if (online.containsAll(twins)) {
                        return;
                    }
                }
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    stop();
                    throw new QPUTwinException("interrupted while starting QPUTwin");
                }
            }
            stop();
            throw new QPUTwinException("QPUTwin did not come up within " + limit.toSeconds() + " s (online: "
                    + online + "); see the logs in " + logs);
        }

        /** @return the last non-empty line of a log, for error messages */
        private static String tail(Path file) {
            try {
                List<String> lines = Files.readAllLines(file, java.nio.charset.StandardCharsets.ISO_8859_1);
                for (int i = lines.size() - 1; i >= 0; i--) {
                    if (!lines.get(i).isBlank()) {
                        return lines.get(i).strip();
                    }
                }
                return "empty log";
            } catch (IOException e) {
                return "no log";
            }
        }

        /** A QPUTwin process that stopped before QPUTwin was up. */
        private static final class EarlyExit extends QPUTwinException {
            EarlyExit(String message) {
                super(message);
            }
        }

        boolean alive() {
            return processes.stream().allMatch(Process::isAlive);
        }

        void stop() {
            destroy();
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException ignored) {
                // already shutting down
            }
        }

        private void destroy() {
            processes.forEach(Managed::kill);
        }

        private static void kill(Process p) {
            p.descendants().forEach(ProcessHandle::destroy);
            p.destroy();
            try {
                if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    p.descendants().forEach(ProcessHandle::destroyForcibly);
                    p.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private static Process spawn(Path home, Path python, String module, Map<String, String> env, Path logFile)
                throws IOException {
            ProcessBuilder pb = new ProcessBuilder(python.toString(), "-m", module).directory(home.toFile())
                    .redirectErrorStream(true).redirectOutput(logFile.toFile());
            pb.environment().putAll(env);
            pb.environment().put("PYTHONUNBUFFERED", "1");
            return pb.start();
        }

        /**
         * Creates or refreshes the QPUTwin environment (uv sync) when its lock file changed or the checkout moved.
         *
         * @return the environment's Python
         */
        static Path sync(Path home) {
            Path venv = home.resolve(".venv");
            Path python = windows() ? venv.resolve("Scripts").resolve("python.exe")
                    : venv.resolve("bin").resolve("python");
            Path stamp = venv.resolve(".iquantum2-sync");
            // the editable install points at the checkout's absolute path, so a moved checkout needs a new sync
            String lock = sha256(home.resolve("uv.lock")) + " " + home.toAbsolutePath().normalize();
            try {
                if (Files.isExecutable(python) && Files.isRegularFile(stamp)
                        && Files.readString(stamp).strip().equals(lock)) {
                    return python;
                }
            } catch (IOException ignored) {
                // resync
            }
            String uv = findUv();
            if (uv == null) {
                if (Files.isExecutable(python)) {
                    return python;
                }
                throw new QPUTwinException("QPUTwin needs uv (https://docs.astral.sh/uv/) to install its Python "
                        + "environment: run ./setup.sh (setup.cmd on Windows), which installs it, or install uv "
                        + "and retry");
            }
            log.accept("Installing QPUTwin's Python environment (uv sync, first run only) ...");
            try {
                Process p = new ProcessBuilder(uv, "sync", "--frozen", "--no-dev", "--extra", "worker", "--extra",
                        "orchestrator").directory(home.toFile()).redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes());
                if (p.waitFor() != 0) {
                    throw new QPUTwinException("uv sync failed in " + home + ":\n" + out.strip());
                }
                Files.writeString(stamp, lock);
            } catch (IOException e) {
                throw new QPUTwinException("uv sync failed: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new QPUTwinException("interrupted while installing QPUTwin");
            }
            return python;
        }

        private static String findUv() {
            String bundled = setting("qputwin.uv", "QPUTWIN_UV");      // the uv shipped with the installers
            if (bundled != null && Files.isExecutable(Path.of(bundled))) {
                return bundled;
            }
            List<Path> candidates = new ArrayList<>();
            String exe = windows() ? "uv.exe" : "uv";
            String path = System.getenv("PATH");
            if (path != null) {
                for (String dir : path.split(java.io.File.pathSeparator)) {
                    if (!dir.isBlank()) {
                        candidates.add(Path.of(dir, exe));
                    }
                }
            }
            String userHome = System.getProperty("user.home");
            candidates.add(Path.of(userHome, ".local", "bin", exe));
            candidates.add(Path.of(userHome, ".cargo", "bin", exe));
            for (Path c : candidates) {
                if (Files.isRegularFile(c) && Files.isExecutable(c)) {
                    return c.toString();
                }
            }
            return null;
        }

        private static Path logDir() {
            String ih = System.getProperty("iquantum.home");
            Path base = ih != null ? Path.of(ih, "output", "qputwin")
                    : Path.of(System.getProperty("java.io.tmpdir"), "iquantum2-qputwin");
            try {
                return Files.createDirectories(base);
            } catch (IOException e) {
                throw new QPUTwinException("cannot create " + base + ": " + e.getMessage(), e);
            }
        }

        private static boolean windows() {
            return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        }

        private static int portOrFree(int preferred) throws IOException {
            try (ServerSocket ignored = new ServerSocket(preferred, 1, InetAddress.getLoopbackAddress())) {
                return preferred;
            } catch (IOException e) {
                return freePort();
            }
        }

        private static int freePort() throws IOException {
            try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                return s.getLocalPort();
            }
        }

        private static String sha256(Path file) {
            try (InputStream in = Files.newInputStream(file)) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) {
                    md.update(buf, 0, n);
                }
                return HexFormat.of().formatHex(md.digest());
            } catch (Exception e) {
                return "unknown";
            }
        }
    }
}
