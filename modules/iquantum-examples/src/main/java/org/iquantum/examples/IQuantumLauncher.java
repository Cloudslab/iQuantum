/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples;

import org.cloudbus.cloudsim.examples.CloudSimExample1;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.StandardCopyOption;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * One entry point for every simulation in iQuantum2: all CloudSim 7 examples (classical cloud, network,
 * container, power, web and multi-extension) and all iQuantum examples (quantum, hybrid, quantum network,
 * fault tolerance, error correction and QPUTwin), on the same engine and classpath.
 *
 * <pre>
 *   list [filter]                    list the examples (optionally only names containing the filter)
 *   run &lt;name&gt; [args...]             run one example in this JVM
 *   run-all [filter] [--timeout s]   run every matching example, each in its own JVM, and report
 * </pre>
 * A name is a simple class name ({@code CloudSimExample1}) or any dotted suffix of the fully qualified name that
 * makes it unique ({@code power.random.Dvfs}).
 */
public final class IQuantumLauncher {

    /** Log lines that mean an example failed although it exited normally. */
    private static final java.util.regex.Pattern FAILURE_IN_LOG = java.util.regex.Pattern.compile(
            "(?m)^(Exception in thread|java\\.lang\\.\\w+(Exception|Error)\\b|.*terminated due to an unexpected error)");

    /** Examples that wait for outside input, which {@code run-all} does not start. */
    private static final java.util.Map<String, String> INTERACTIVE = java.util.Map.of(
            "org.iquantum.examples.experimental.iQuantumExampleP4J", "a Py4J gateway that waits for a Python client");

    /** Packages searched for examples. */
    public static final List<String> PACKAGES = List.of("org.cloudbus.cloudsim.examples", "org.iquantum.examples");

    private IQuantumLauncher() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0 && System.console() == null && !java.awt.GraphicsEnvironment.isHeadless()) {
            // opened from a file manager (double-click on the jar): start the desktop application
            org.iquantum.gui.Studio.main(args);
            return;
        }
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help")) {
            usage();
            return;
        }
        switch (args[0]) {
            case "list" -> list(args.length > 1 ? args[1] : "");
            case "simulate" -> org.iquantum.report.Simulate.main(Arrays.copyOfRange(args, 1, args.length));
            case "gui", "studio" -> org.iquantum.gui.Studio.main(Arrays.copyOfRange(args, 1, args.length));
            case "setup" -> setup();
            case "qputwin" -> qputwin(Arrays.copyOfRange(args, 1, args.length));
            case "run" -> {
                if (args.length < 2) {
                    usage();
                    return;
                }
                run(args[1], Arrays.copyOfRange(args, 2, args.length));
            }
            case "run-all" -> {
                String filter = "";
                long timeout = 300;
                for (int i = 1; i < args.length; i++) {
                    if (args[i].equals("--timeout") && i + 1 < args.length) {
                        timeout = Long.parseLong(args[++i]);
                    } else {
                        filter = args[i];
                    }
                }
                int failed = runAll(filter, timeout);
                if (failed > 0) {
                    System.exit(1);
                }
            }
            default -> run(args[0], Arrays.copyOfRange(args, 1, args.length));
        }
    }

    private static void setup() {
        System.out.println("Java " + Runtime.version() + " (" + System.getProperty("java.home") + ")");
        try {
            java.nio.file.Path home = org.iquantum.qputwin.QPUTwinService.install();
            System.out.println("QPUTwin: installed in " + home);
            System.out.println("Ready. QPUTwin starts by itself when a QPUTwin example, a scenario with twins or the");
            System.out.println("desktop application needs it; '" + command() + " qputwin start' keeps one running.");
        } catch (org.iquantum.qputwin.QPUTwinException e) {
            System.out.println("QPUTwin: " + e.getMessage());
            System.out.println("Install uv (https://docs.astral.sh/uv/getting-started/installation/):");
            System.out.println("  curl -LsSf https://astral.sh/uv/install.sh | sh                      # Linux, macOS, WSL");
            System.out.println("  powershell -c \"irm https://astral.sh/uv/install.ps1 | iex\"          # Windows");
            System.out.println("then run '" + command() + " setup' again.");
            System.exit(1);
        }
    }

    private static void qputwin(String[] args) throws InterruptedException {
        String cmd = args.length == 0 ? "status" : args[0];
        switch (cmd) {
            case "status" -> {
                org.iquantum.qputwin.QPUTwinClient c = org.iquantum.qputwin.QPUTwinClient.fromEnvironment();
                if (!c.isAvailable()) {
                    System.out.println("No QPUTwin answers at " + c.baseUrl() + ". iQuantum2 starts the bundled one "
                            + "when it is needed, or run '" + command() + " qputwin start'.");
                    return;
                }
                System.out.println("QPUTwin at " + c.baseUrl() + ":");
                for (org.iquantum.qputwin.QPUTwinDevice.Summary b : c.listBackends()) {
                    System.out.printf("  %-18s %-8s%n", b.id(), b.online() ? "online" : "offline");
                }
            }
            case "start" -> {
                org.iquantum.qputwin.QPUTwinClient c = org.iquantum.qputwin.QPUTwinService.ensure(
                        Arrays.asList(Arrays.copyOfRange(args, 1, args.length)));
                if (!org.iquantum.qputwin.QPUTwinService.isManaged()) {
                    System.out.println("QPUTwin is already running at " + c.baseUrl() + "; nothing to start.");
                    return;
                }
                System.out.println("Use it from other terminals with QPUTWIN_URL=" + c.baseUrl()
                        + ". Press Ctrl+C to stop.");
                Thread.currentThread().join();
            }
            default -> {
                System.out.println("usage: qputwin status | qputwin start [twin...]");
                System.out.println("twins: " + String.join(", ", org.iquantum.qputwin.QPUTwinService.TWINS));
            }
        }
    }

    /** @return how the user starts the launcher: {@code bin/iquantum2} in a clone, {@code iquantum2} when installed */
    static String command() {
        return System.getProperty("iquantum.command", "bin/iquantum2");
    }

    private static void usage() {
        System.out.println("""
                iQuantum2 launcher: CloudSim 7 and iQuantum examples on one engine

                  list [filter]                    list the examples
                  run <name> [args...]             run one example
                  run-all [filter] [--timeout s]   run every matching example in its own JVM
                  gui [scenario]                   open iQuantum2 Studio, the desktop application
                  setup                            install the bundled QPUTwin (needs uv) and check the toolchain
                  qputwin status                   show the QPUTwin in use and its twins
                  qputwin start [twin...]          start the bundled QPUTwin and keep it running (Ctrl+C stops it)
                  simulate <file> [--out DIR] [--no-pdf]
                                                   run an environment described in a YAML or JSON scenario
                                                   file and write its vector PDF report, SVG figures and data

                A name is a simple class name (CloudSimExample1, iQuantumExample1, QuantumNetworkExample1)
                or a dotted suffix that makes it unique (power.random.Dvfs).""");
    }

    /**
     * @return the fully qualified names of every example class with a {@code main} method, sorted
     */
    public static List<String> examples() {
        TreeSet<String> names = new TreeSet<>(java.util.Comparator
                .comparing((String c) -> c.substring(0, c.lastIndexOf('.')))
                .thenComparing(c -> c.substring(c.lastIndexOf('.') + 1)));
        for (Class<?> anchor : List.of(CloudSimExample1.class, IQuantumLauncher.class)) {
            Path root;
            try {
                root = Path.of(anchor.getProtectionDomain().getCodeSource().getLocation().toURI());
            } catch (URISyntaxException e) {
                throw new IllegalStateException(e);
            }
            for (String cls : classesIn(root)) {
                if (PACKAGES.stream().anyMatch(cls::startsWith) && hasMain(cls)) {
                    names.add(cls);
                }
            }
        }
        names.remove(IQuantumLauncher.class.getName());
        names.remove(Installed.class.getName());
        return new ArrayList<>(names);
    }

    private static List<String> classesIn(Path root) {
        List<String> out = new ArrayList<>();
        if (Files.isDirectory(root)) {
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(p -> p.toString().endsWith(".class") && !p.toString().contains("$"))
                        .forEach(p -> out.add(root.relativize(p).toString()
                                .replace(File.separatorChar, '.').replaceAll("\\.class$", "")));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        } else {
            try (JarFile jar = new JarFile(root.toFile())) {
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    String n = entries.nextElement().getName();
                    if (n.endsWith(".class") && !n.contains("$")) {
                        out.add(n.replace('/', '.').replaceAll("\\.class$", ""));
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    private static boolean hasMain(String className) {
        try {
            Class<?> c = Class.forName(className, false, IQuantumLauncher.class.getClassLoader());
            Method m = c.getMethod("main", String[].class);
            return Modifier.isStatic(m.getModifiers()) && Modifier.isPublic(c.getModifiers());
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError e) {
            return false;
        }
    }

    /**
     * @param name a simple name or a dotted suffix of the fully qualified name
     * @return the matching example
     * @throws IllegalArgumentException if no example or more than one matches
     */
    public static String resolve(String name) {
        List<String> all = examples();
        if (all.contains(name)) {
            return name;
        }
        List<String> hits = all.stream().filter(c -> c.endsWith("." + name)).toList();
        if (hits.size() == 1) {
            return hits.get(0);
        }
        if (hits.isEmpty()) {
            hits = all.stream().filter(c -> c.toLowerCase(Locale.ROOT).endsWith("." + name.toLowerCase(Locale.ROOT)))
                    .toList();
            if (hits.size() == 1) {
                return hits.get(0);
            }
        }
        if (hits.isEmpty()) {
            throw new IllegalArgumentException("no example named '" + name + "' (try: list)");
        }
        throw new IllegalArgumentException("'" + name + "' is ambiguous: " + String.join(", ", hits));
    }

    private static void list(String filter) {
        String f = filter.toLowerCase(Locale.ROOT);
        String group = "";
        for (String c : examples()) {
            if (!c.toLowerCase(Locale.ROOT).contains(f)) {
                continue;
            }
            String g = c.substring(0, c.lastIndexOf('.'));
            if (!g.equals(group)) {
                System.out.println(g);
                group = g;
            }
            System.out.println("  " + c.substring(c.lastIndexOf('.') + 1));
        }
    }

    /**
     * Runs one example in this JVM.
     *
     * @param name the example
     * @param args its arguments
     * @throws Exception whatever the example throws
     */
    public static void run(String name, String[] args) throws Exception {
        String cls = resolve(name);
        String[] effective = args.length == 0 ? defaultArgs(cls) : args;
        Path resources = cls.startsWith(CLOUDSIM_EXAMPLES) ? cloudSimResources() : null;
        ClassLoader loader = IQuantumLauncher.class.getClassLoader();
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        URLClassLoader isolated = null;
        if (resources != null) {
            // load the example (and a fresh CloudSim) from a loader that sees the extracted traces first
            List<URL> urls = new ArrayList<>();
            urls.add(resources.toUri().toURL());
            for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
                urls.add(Path.of(entry).toUri().toURL());
            }
            isolated = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
            loader = isolated;
        }
        try {
            Thread.currentThread().setContextClassLoader(loader);
            Method main = Class.forName(cls, true, loader).getMethod("main", String[].class);
            main.invoke(null, (Object) effective);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception ex) {
                throw ex;
            }
            throw e;
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
            if (isolated != null) {
                isolated.close();
            }
        }
    }

    /** Package of CloudSim's examples. */
    private static final String CLOUDSIM_EXAMPLES = "org.cloudbus.cloudsim.examples";

    /** Where CloudSim's example traces are extracted when they are only available inside a jar. */
    private static final Path EXTRACTED = Path.of("output", ".cloudsim-resources");

    /**
     * CloudSim's power examples open their PlanetLab traces as a directory ({@code getResource("workload/planetlab")
     * .getPath()}), which only works when the examples are on the classpath as a folder. When they come from a jar,
     * the traces are extracted once to {@code output/.cloudsim-resources} and that folder is put first on the
     * example's classpath.
     *
     * @return the folder holding {@code workload/}, or {@code null} when the classpath already provides it as a
     * directory
     * @throws IOException if the traces cannot be extracted
     */
    public static Path cloudSimResources() throws IOException {
        URL url = CloudSimExample1.class.getClassLoader().getResource("workload/planetlab");
        if (url == null || !"jar".equals(url.getProtocol())) {
            return null;
        }
        Path marker = EXTRACTED.resolve(".complete");
        if (Files.exists(marker)) {
            return EXTRACTED.toAbsolutePath();
        }
        String spec = url.getPath();                                   // file:/...jar!/workload/planetlab
        Path jarPath;
        try {
            jarPath = Path.of(new URL(spec.substring(0, spec.indexOf("!/"))).toURI());
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (!entry.getName().startsWith("workload/")) {
                    continue;
                }
                Path target = EXTRACTED.resolve(entry.getName()).normalize();
                if (!target.startsWith(EXTRACTED)) {
                    continue;                                          // never write outside the folder
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    try (InputStream in = jar.getInputStream(entry)) {
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
        Files.writeString(marker, jarPath.toString());
        return EXTRACTED.toAbsolutePath();
    }

    /**
     * @param cls an example class
     * @return the arguments it is run with when none are given (most examples need none)
     * @throws IOException if CloudSim's traces cannot be located
     */
    static String[] defaultArgs(String cls) throws IOException {
        if (cls.equals(CLOUDSIM_EXAMPLES + ".power.planetlab.PlanetLabRunnerConsole")) {
            Path resources = cloudSimResources();
            String traces = resources != null ? resources.resolve("workload/planetlab").toString()
                    : CloudSimExample1.class.getClassLoader().getResource("workload/planetlab").getPath();
            // quiet output, PlanetLab traces, results to ./output, the 2011-03-03 workload, DVFS consolidation
            return new String[]{"0", traces, "output", "20110303", "dvfs"};
        }
        return new String[0];
    }

    /**
     * Runs every matching example in its own JVM (some CloudSim examples call {@code System.exit}).
     *
     * @param filter         a substring of the fully qualified names to run
     * @param timeoutSeconds the time limit of one example
     * @return the number of examples that failed or timed out
     * @throws IOException          if a JVM cannot be started
     * @throws InterruptedException if interrupted
     */
    public static int runAll(String filter, long timeoutSeconds) throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String cp = System.getProperty("java.class.path");
        Path resources = cloudSimResources();
        String cloudSimCp = resources == null ? cp : resources + File.pathSeparator + cp;
        Path logs = Files.createDirectories(Path.of("output", "run-all"));
        List<String> failed = new ArrayList<>();
        List<String> selected = examples().stream().filter(c -> c.contains(filter)).toList();
        int i = 0;
        for (String cls : selected) {
            i++;
            if (INTERACTIVE.containsKey(cls)) {
                System.out.printf("[%3d/%3d] %-6s %6s  %s (%s)%n", i, selected.size(), "skip", "", cls,
                        INTERACTIVE.get(cls));
                continue;
            }
            Path log = logs.resolve(cls + ".log");
            long start = System.nanoTime();
            List<String> command = new ArrayList<>(List.of(java, "-cp",
                    cls.startsWith(CLOUDSIM_EXAMPLES) ? cloudSimCp : cp, cls));
            command.addAll(List.of(defaultArgs(cls)));
            Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            boolean done = p.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            String status;
            if (!done) {
                p.destroyForcibly();
                status = "TIMEOUT";
            } else if (p.exitValue() != 0) {
                status = "FAILED (exit " + p.exitValue() + ")";
            } else if (FAILURE_IN_LOG.matcher(new String(Files.readAllBytes(log),     // any charset: the
                    StandardCharsets.ISO_8859_1)).find()) {                          // pattern is ASCII
                // several CloudSim examples catch their own exceptions and still exit with status 0
                status = "FAILED (error in log)";
            } else {
                status = "ok";
            }
            if (!status.equals("ok")) {
                failed.add(cls + " " + status);
            }
            System.out.printf("[%3d/%3d] %-6s %6.1fs  %s%n", i, selected.size(), status.equals("ok") ? "ok" : "FAIL",
                    (System.nanoTime() - start) / 1e9, cls);
        }
        long skipped = selected.stream().filter(INTERACTIVE::containsKey).count();
        System.out.printf("%n%d of %d examples ran successfully (%d interactive skipped); logs in %s%n",
                selected.size() - skipped - failed.size(), selected.size() - skipped, skipped, logs);
        failed.forEach(f -> System.out.println("  " + f));
        return failed.size();
    }
}
