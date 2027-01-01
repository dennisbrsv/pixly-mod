package dev.pixly.feature.sync;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Detached zero-dependency Java helper spawned when Minecraft shuts down.
 * Waits for the Minecraft JVM process to exit (releasing all Windows JAR locks!),
 * backs up existing mods/configs, and atomically applies staged Cloud Sync restores.
 *
 * <p>Uses ONLY standard JDK classes so it runs cleanly with {@code java -cp <pixly.jar>}.
 */
public final class CloudSyncApplier {
    private CloudSyncApplier() {
    }

    public static void main(String[] args) {
        if (args.length < 3) {
            return;
        }
        long parentPid;
        try {
            parentPid = Long.parseLong(args[0]);
        } catch (NumberFormatException e) {
            parentPid = -1L;
        }
        Path gameDir = Path.of(args[1]).toAbsolutePath().normalize();
        Path pixlyConfigDir = Path.of(args[2]).toAbsolutePath().normalize();
        Path logFile = pixlyConfigDir.resolve("sync-applier.log");

        try {
            waitForParentExit(parentPid, 30_000L);
            applyStagedRestore(gameDir, pixlyConfigDir, logFile);
        } catch (Throwable t) {
            log(logFile, "ERROR: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static void waitForParentExit(long pid, long maxWaitMs) {
        if (pid <= 0) {
            return;
        }
        long deadline = System.currentTimeMillis() + maxWaitMs;
        while (System.currentTimeMillis() < deadline) {
            boolean alive = ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
            if (!alive) {
                // Brief settle time for OS file handle cleanup
                try {
                    Thread.sleep(350L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            try {
                Thread.sleep(150L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public static void applyStagedRestore(Path gameDir, Path pixlyConfigDir, Path logFile) throws IOException {
        Path stagingDir = pixlyConfigDir.resolve("sync-staged");
        Path planFile = stagingDir.resolve("restore-plan.properties");
        if (!Files.isRegularFile(planFile)) {
            return;
        }

        Properties plan = new Properties();
        try (InputStream is = Files.newInputStream(planFile)) {
            plan.load(is);
        }

        boolean includeMods = Boolean.parseBoolean(plan.getProperty("includeMods", "true"));
        boolean includeConfigs = Boolean.parseBoolean(plan.getProperty("includeConfigs", "true"));
        boolean includeOptions = Boolean.parseBoolean(plan.getProperty("includeOptions", "false"));

        Path modsDir = gameDir.resolve("mods");
        Path configDir = gameDir.resolve("config");
        Path backupDir = gameDir.resolve(".pixly-sync-backup");
        deleteRecursive(backupDir);
        Files.createDirectories(backupDir);

        int modsApplied = 0;
        int configsApplied = 0;

        if (includeMods) {
            Files.createDirectories(modsDir);
            Path backupMods = backupDir.resolve("mods");
            Files.createDirectories(backupMods);

            // Move existing non-Pixly jars into backup so device matches snapshot 1:1
            try (Stream<Path> s = Files.list(modsDir)) {
                for (Path existing : s.toList()) {
                    if (!Files.isRegularFile(existing)) continue;
                    String fn = existing.getFileName().toString();
                    if (fn.toLowerCase(Locale.ROOT).endsWith(".jar") && !isPixlyJar(fn)) {
                        Files.move(existing, backupMods.resolve(fn), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }

            Path stagedMods = stagingDir.resolve("mods");
            if (Files.isDirectory(stagedMods)) {
                try (Stream<Path> s = Files.list(stagedMods)) {
                    for (Path jar : s.toList()) {
                        if (!Files.isRegularFile(jar)) continue;
                        String fn = jar.getFileName().toString();
                        if (fn.toLowerCase(Locale.ROOT).endsWith(".jar") && !isPixlyJar(fn)) {
                            Files.move(jar, modsDir.resolve(fn), StandardCopyOption.REPLACE_EXISTING);
                            modsApplied++;
                        }
                    }
                }
            }
        }

        if (includeConfigs) {
            Files.createDirectories(configDir);
            Path backupConfig = backupDir.resolve("config");
            Path stagedConfig = stagingDir.resolve("config");
            if (Files.isDirectory(stagedConfig)) {
                try (Stream<Path> walk = Files.walk(stagedConfig)) {
                    for (Path src : walk.toList()) {
                        if (!Files.isRegularFile(src)) continue;
                        Path rel = stagedConfig.relativize(src);
                        String norm = rel.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                        if (isProtectedConfigPath(norm)) {
                            continue;
                        }
                        Path dst = configDir.resolve(rel);
                        if (Files.isRegularFile(dst)) {
                            Path bak = backupConfig.resolve(rel);
                            Files.createDirectories(bak.getParent());
                            Files.copy(dst, bak, StandardCopyOption.REPLACE_EXISTING);
                        }
                        Files.createDirectories(dst.getParent());
                        Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
                        configsApplied++;
                    }
                }
            }
        }

        if (includeOptions) {
            Path stagedOpts = stagingDir.resolve("options.txt");
            if (Files.isRegularFile(stagedOpts)) {
                Path gameOpts = gameDir.resolve("options.txt");
                if (Files.isRegularFile(gameOpts)) {
                    Files.copy(gameOpts, backupDir.resolve("options.txt"), StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(stagedOpts, gameOpts, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        deleteRecursive(stagingDir);
        log(logFile, "Applied Cloud Sync restore: " + modsApplied + " mod(s), " + configsApplied + " config file(s).");
    }

    private static boolean isPixlyJar(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.startsWith("pixly-loader") || (lower.startsWith("pixly-") && lower.endsWith(".jar"));
    }

    private static boolean isProtectedConfigPath(String norm) {
        return norm.equals("pixly/cloud-auth.json")
                || norm.equals("pixly/auth.json")
                || norm.startsWith("pixly/loader/")
                || norm.startsWith("pixly/sync-staged/")
                || norm.startsWith("pixly/updater/");
    }

    private static void deleteRecursive(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> list = walk.sorted((a, b) -> b.compareTo(a)).toList();
            for (Path p : list) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static void log(Path logFile, String message) {
        try {
            Files.createDirectories(logFile.getParent());
            String line = Instant.now() + " [PixlySyncApplier] " + message + System.lineSeparator();
            Files.writeString(logFile, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }
}
