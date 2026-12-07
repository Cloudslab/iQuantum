/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Entry point of the installed iQuantum2 (the Windows installer, the Debian package and the AppImage).
 * <p>
 * The installation folder is read-only, while examples, scenarios and QPUTwin write next to themselves. So the
 * installed launchers keep a per-user iQuantum2 home ({@code IQUANTUM2_HOME}, else {@code %LOCALAPPDATA%\iQuantum2}
 * on Windows, {@code ~/Library/Application Support/iQuantum2} on macOS and {@code ~/.local/share/iquantum2} on
 * Linux) that holds {@code output/}, editable copies of the scenarios, the datasets and a copy of the bundled QPUTwin
 * with its Python environment. The launcher then runs in a new JVM of the bundled runtime with that home as its
 * working folder, exactly as {@code bin/iquantum2} runs it from a clone.
 */
public final class Installed {

    private Installed() {
    }

    /**
     * @param args the launcher's arguments; the Studio launcher ({@code -Diquantum.launcher=studio}) opens Studio
     * @throws Exception if the home cannot be prepared or the launcher cannot start
     */
    public static void main(String[] args) throws Exception {
        Path dist = dist();
        Path home = userHome();
        prepare(dist, home);
        boolean studio = "studio".equals(System.getProperty("iquantum.launcher"));

        List<String> cmd = new ArrayList<>();
        // Studio on Windows has no console, so its JVM is the windowless javaw
        String java = windows() ? (studio ? "javaw.exe" : "java.exe") : "java";
        cmd.add(Path.of(System.getProperty("java.home"), "bin", java).toString());
        cmd.add("-Diquantum.home=" + home);
        cmd.add("-Diquantum.cwd=" + System.getProperty("user.dir"));
        cmd.add("-Diquantum.command=iquantum2");
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
            // the Dock shows the application's name and icon, not those of the java process
            cmd.add("-Xdock:name=iQuantum2 Studio");
            cmd.add("-Dapple.awt.application.name=iQuantum2 Studio");
            Path resources = dist.getParent() == null ? null : dist.getParent().resolve("Resources");
            if (resources != null && Files.isDirectory(resources)) {
                try (Stream<Path> files = Files.list(resources)) {
                    files.filter(f -> f.toString().endsWith(".icns")).findFirst()
                            .ifPresent(icon -> cmd.add("-Xdock:icon=" + icon));
                }
            }
        }
        if (System.getenv("QPUTWIN_HOME") == null && Files.isDirectory(home.resolve("qputwin"))) {
            cmd.add("-Dqputwin.home=" + home.resolve("qputwin"));
        }
        Path uv = dist.resolve("uv").resolve(windows() ? "uv.exe" : "uv");
        if (System.getenv("QPUTWIN_UV") == null && Files.isRegularFile(uv)) {
            cmd.add("-Dqputwin.uv=" + uv);
        }
        String opts = System.getenv("JAVA_OPTS");                     // after the defaults, so they can be changed
        if (opts != null) {
            for (String o : opts.trim().split("\\s+")) {
                if (!o.isEmpty()) {
                    cmd.add(o);
                }
            }
        }
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        cmd.add(IQuantumLauncher.class.getName());
        if (studio) {
            cmd.add("gui");
            for (String a : args) {                                    // a scenario given by path
                Path p = Path.of(a);
                cmd.add(p.isAbsolute() ? a : Path.of(System.getProperty("user.dir")).resolve(p).toString());
            }
        } else {
            cmd.addAll(List.of(args));
        }

        Process p = new ProcessBuilder(cmd).directory(home.toFile()).inheritIO().start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (p.isAlive()) {
                p.descendants().forEach(ProcessHandle::destroy);
                p.destroy();
            }
        }, "iquantum2-stop"));
        System.exit(p.waitFor());
    }

    /** @return the installed application folder: {@code iquantum.dist}, else the folder of the jar */
    static Path dist() throws Exception {
        String d = System.getProperty("iquantum.dist");
        if (d != null && !d.isBlank()) {
            return Path.of(d).toAbsolutePath();
        }
        return Path.of(Installed.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
    }

    /** @return the per-user iQuantum2 home */
    static Path userHome() {
        String explicit = System.getenv("IQUANTUM2_HOME");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit).toAbsolutePath();
        }
        String user = System.getProperty("user.home");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String local = System.getenv("LOCALAPPDATA");
            return Path.of(local != null ? local : Path.of(user, "AppData", "Local").toString(), "iQuantum2");
        }
        if (os.contains("mac")) {
            return Path.of(user, "Library", "Application Support", "iQuantum2");
        }
        String data = System.getenv("XDG_DATA_HOME");
        return Path.of(data != null && !data.isBlank() ? data : Path.of(user, ".local", "share").toString(),
                "iquantum2");
    }

    /**
     * Brings the per-user home up to date with the installation: the datasets and the bundled QPUTwin are refreshed
     * when the installation changed, the scenarios are copied only when missing, so edits are kept.
     */
    static void prepare(Path dist, Path home) throws IOException {
        Files.createDirectories(home.resolve("output"));
        Path logging = dist.resolve("custom_log.properties");        // read by some CloudSim examples
        if (Files.isRegularFile(logging) && !Files.exists(home.resolve("custom_log.properties"))) {
            Files.copy(logging, home.resolve("custom_log.properties"));
            home.resolve("custom_log.properties").toFile().setWritable(true, true);
        }
        sync(dist.resolve("dataset"), home.resolve("dataset"), null);
        sync(dist.resolve("qputwin"), home.resolve("qputwin"), ".venv");
        Path scenarios = dist.resolve("scenarios");
        if (Files.isDirectory(scenarios)) {
            Path target = Files.createDirectories(home.resolve("scenarios"));
            try (Stream<Path> files = Files.list(scenarios)) {
                for (Path f : files.toList()) {
                    Path t = target.resolve(f.getFileName().toString());
                    if (Files.isRegularFile(f) && !Files.exists(t)) {
                        Files.copy(f, t);
                        t.toFile().setWritable(true, true);
                    }
                }
            }
        }
    }

    /**
     * Copies {@code source} to {@code target} when the source's content changed since the last copy.
     *
     * @param keep a top-level entry of the target to keep (QPUTwin's environment), or {@code null}
     */
    private static void sync(Path source, Path target, String keep) throws IOException {
        if (!Files.isDirectory(source)) {
            return;
        }
        String stamp = digest(source);
        Path marker = target.resolve(".iquantum2-copy");
        if (Files.isRegularFile(marker) && Files.readString(marker).strip().equals(stamp)) {
            return;
        }
        if (Files.isSymbolicLink(target)) {
            Files.delete(target);
        }
        if (Files.isDirectory(target)) {
            try (Stream<Path> entries = Files.list(target)) {
                for (Path e : entries.toList()) {
                    if (!e.getFileName().toString().equals(keep)) {
                        delete(e);
                    }
                }
            }
        }
        Files.createDirectories(target);
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path t = target.resolve(source.relativize(file).toString());
                Files.copy(file, t, StandardCopyOption.REPLACE_EXISTING);
                t.toFile().setWritable(true, true);                    // the installed files are read-only
                return FileVisitResult.CONTINUE;
            }
        });
        Files.writeString(marker, stamp);
    }

    /** @return a digest of every file's name, size and modification time under {@code dir} */
    private static String digest(Path dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Path f : files.filter(Files::isRegularFile).sorted().toList()) {
                String entry = dir.relativize(f).toString().replace('\\', '/') + "|" + Files.size(f) + "|"
                        + Files.getLastModifiedTime(f).toMillis() + "\n";
                md.update(entry.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void delete(Path p) throws IOException {
        if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
            try (Stream<Path> entries = Files.list(p)) {
                for (Path e : entries.toList()) {
                    delete(e);
                }
            }
        }
        Files.delete(p);
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
