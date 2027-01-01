package dev.pixly.feature.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Packs local {@code mods/} and {@code config/} folders into a verified Cloud Sync snapshot archive,
 * and safely unpacks/verifies downloaded snapshots into {@code config/pixly/sync-staged/}.
 */
public final class CloudSnapshotPacker {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long MAX_UNCOMPRESSED_BYTES = 1024L * 1024 * 1024; // 1 GB uncompressed
    private static final int MAX_FILES = 20_000;
    private static final int BLOB_POP_WINDOW_BYTES = 4096;

    private static final Set<String> BLOCKED_CONFIG_EXACT = Set.of(
            "pixly/cloud-auth.json",
            "pixly/auth.json",
            "pixly/session.json"
    );
    private static final List<String> BLOCKED_CONFIG_PREFIXES = List.of(
            "pixly/loader/",
            "pixly/sync-staged/",
            "pixly/updater/staged/",
            "pixly/.sync-backup/"
    );
    // Auto-downloaded SkyBlock item repos, caches, logs, and backups inside config/ that regenerate automatically
    private static final Set<String> SKIPPED_CONFIG_DIR_NAMES = Set.of(
            ".git",
            ".github",
            "repo",
            "item_repo",
            "neu-repo",
            "neurepo",
            "notenoughupdates-repo",
            "repo-cache",
            "cache",
            "caches",
            "cached",
            "image_cache",
            "skin_cache",
            "texture_cache",
            "head_cache",
            "logs",
            "crash-reports",
            "backups",
            "backup",
            "tmp",
            "temp",
            "downloads",
            "staging",
            "updater"
    );
    private static final List<String> SKIPPED_CONFIG_EXTENSIONS = List.of(
            ".log",
            ".log.gz",
            ".tmp",
            ".bak",
            ".old",
            ".hprof",
            ".dmp",
            ".sqlite-wal",
            ".sqlite-shm",
            ".lock"
    );
    private static final List<String> BLOCKED_FILENAME_TOKENS = List.of(
            "cloud-auth",
            "launcher_accounts",
            "accounts.json",
            "auth_token",
            "access_token",
            "refresh_token",
            "oauth_token",
            "id_rsa",
            "id_ed25519",
            ".pem",
            ".key",
            ".p12",
            ".pfx",
            ".env"
    );

    private CloudSnapshotPacker() {
    }

    public static boolean isBlockedConfigPath(String relPath) {
        String norm = relPath.replace('\\', '/').replaceAll("^/+", "").toLowerCase(Locale.ROOT);
        if (norm.isBlank() || BLOCKED_CONFIG_EXACT.contains(norm)) {
            return true;
        }
        for (String prefix : BLOCKED_CONFIG_PREFIXES) {
            if (norm.startsWith(prefix)) {
                return true;
            }
        }
        int slash = norm.lastIndexOf('/');
        String filename = slash >= 0 ? norm.substring(slash + 1) : norm;
        for (String tok : BLOCKED_FILENAME_TOKENS) {
            if (filename.contains(tok)) {
                return true;
            }
        }
        return ("/" + norm).contains("/auth/") || norm.endsWith("/auth.json") || norm.endsWith("/tokens.json");
    }

    public static boolean isSkippedCacheOrRepoDir(String relDirPath) {
        String norm = relDirPath.replace('\\', '/').replaceAll("^/+|/+$", "").toLowerCase(Locale.ROOT);
        if (norm.isBlank()) {
            return false;
        }
        String withSlash = norm + "/";
        for (String prefix : BLOCKED_CONFIG_PREFIXES) {
            if (withSlash.startsWith(prefix)) {
                return true;
            }
        }
        for (String part : norm.split("/")) {
            if (SKIPPED_CONFIG_DIR_NAMES.contains(part) || part.equals("auth")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSkippedConfigFile(String relPath) {
        String norm = relPath.replace('\\', '/').replaceAll("^/+", "").toLowerCase(Locale.ROOT);
        if (isBlockedConfigPath(norm)) {
            return true;
        }
        int slash = norm.lastIndexOf('/');
        if (slash > 0 && isSkippedCacheOrRepoDir(norm.substring(0, slash))) {
            return true;
        }
        String filename = slash >= 0 ? norm.substring(slash + 1) : norm;
        for (String ext : SKIPPED_CONFIG_EXTENSIONS) {
            if (filename.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isPixlyManagedJar(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.startsWith("pixly-loader") || (lower.startsWith("pixly-") && lower.endsWith(".jar"));
    }

    /**
     * Computes nonce-salted Proof-of-Possession matching the server's {@code compute_blob_pop}:
     * {@code SHA256(nonce + ":" + first4KB + last4KB)}.
     */
    public static String computeBlobPop(Path file, String nonce) throws IOException {
        long size = Files.size(file);
        int headLen = (int) Math.min(BLOB_POP_WINDOW_BYTES, size);
        byte[] head = new byte[headLen];
        byte[] tail;
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.readFully(head);
            if (size > BLOB_POP_WINDOW_BYTES) {
                tail = new byte[BLOB_POP_WINDOW_BYTES];
                raf.seek(size - BLOB_POP_WINDOW_BYTES);
                raf.readFully(tail);
            } else {
                tail = head;
            }
        }
        MessageDigest md = sha256Digest();
        md.update(nonce.getBytes(StandardCharsets.US_ASCII));
        md.update((byte) ':');
        md.update(head);
        md.update(tail);
        return HexFormat.of().formatHex(md.digest());
    }

    /**
     * Scans valid non-Pixly JARs in {@code mods/} and computes their SHA-256 and nonce-salted PoP hashes.
     */
    public static List<LocalModEntry> scanLocalMods(Path gameDir, String nonce) throws IOException {
        List<LocalModEntry> out = new ArrayList<>();
        Path modsDir = gameDir.resolve("mods");
        if (!Files.isDirectory(modsDir)) {
            return out;
        }
        long totalBytes = 0;
        try (Stream<Path> stream = Files.list(modsDir)) {
            List<Path> jars = stream
                    .filter(p -> Files.isRegularFile(p) && !Files.isSymbolicLink(p))
                    .sorted()
                    .toList();
            for (Path jar : jars) {
                String fn = jar.getFileName().toString();
                if (!fn.toLowerCase(Locale.ROOT).endsWith(".jar") || isPixlyManagedJar(fn)) {
                    continue;
                }
                if (!hasZipMagic(jar)) {
                    continue;
                }
                long size = Files.size(jar);
                totalBytes += size;
                if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                    throw new IOException("Mods folder exceeds " + (MAX_UNCOMPRESSED_BYTES / (1024 * 1024))
                            + " MB limit (at mods/" + fn + ").");
                }
                String sha = CloudSyncSigner.sha256(jar);
                String pop = (nonce != null && !nonce.isBlank()) ? computeBlobPop(jar, nonce) : "";
                out.add(new LocalModEntry(fn, jar, sha, size, pop));
            }
        }
        return out;
    }

    /**
     * Indexes existing local {@code mods/*.jar} files by SHA-256 so restores can reuse already-present JARs locally.
     */
    public static Map<String, Path> indexLocalModsBySha256(Path gameDir) {
        Map<String, Path> map = new LinkedHashMap<>();
        Path modsDir = gameDir.resolve("mods");
        if (!Files.isDirectory(modsDir)) {
            return map;
        }
        try (Stream<Path> stream = Files.list(modsDir)) {
            for (Path jar : stream.filter(p -> Files.isRegularFile(p) && !Files.isSymbolicLink(p)).toList()) {
                String fn = jar.getFileName().toString();
                if (!fn.toLowerCase(Locale.ROOT).endsWith(".jar") || isPixlyManagedJar(fn)) {
                    continue;
                }
                try {
                    if (!hasZipMagic(jar)) continue;
                    String sha = CloudSyncSigner.sha256(jar).toLowerCase(Locale.ROOT);
                    map.putIfAbsent(sha, jar);
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        return map;
    }

    /**
     * Packs ONLY per-user {@code config/} and/or {@code options.txt} into a compact configs archive for CAS v2.
     */
    public static PackResult packConfigsOnly(
            Path gameDir,
            Path outputZip,
            String mcVersion,
            String modVersion,
            boolean includeConfigs,
            boolean includeOptions
    ) throws IOException {
        if (!includeConfigs && !includeOptions) {
            Files.deleteIfExists(outputZip);
            return new PackResult(outputZip, "", 0L, 0, 0);
        }
        PackResult res = packSnapshot(gameDir, outputZip, mcVersion, modVersion, false, includeConfigs, includeOptions);
        if (res.configCount() == 0) {
            Files.deleteIfExists(outputZip);
            return new PackResult(outputZip, "", 0L, 0, 0);
        }
        return res;
    }

    /**
     * Verifies and extracts a per-user CAS v2 {@code configs.zip} into an existing staging directory
     * without clearing staged mods.
     */
    public static StageResult unpackConfigsIntoStage(
            Path configsZip,
            String expectedArchiveSha256,
            Path stagingDir,
            boolean restoreConfigs,
            boolean restoreOptions
    ) throws IOException {
        if (!Files.isRegularFile(configsZip)) {
            throw new IOException("Downloaded configs archive not found.");
        }
        if (expectedArchiveSha256 != null && !expectedArchiveSha256.isBlank()) {
            String actualSha = CloudSyncSigner.sha256(configsZip);
            if (!actualSha.equalsIgnoreCase(expectedArchiveSha256)) {
                throw new IOException("Configs archive SHA-256 verification failed.");
            }
        }

        Files.createDirectories(stagingDir);
        Path normStage = stagingDir.toAbsolutePath().normalize();
        int configCount = 0;
        boolean stagedOptions = false;

        try (ZipFile zf = new ZipFile(configsZip.toFile())) {
            ZipEntry manifestEntry = zf.getEntry("manifest.json");
            if (manifestEntry == null) {
                throw new IOException("Configs archive missing manifest.json.");
            }
            JsonObject manifest;
            try (InputStream is = zf.getInputStream(manifestEntry)) {
                manifest = JsonParser.parseString(new String(is.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            }
            if (!manifest.has("files") || !manifest.get("files").isJsonObject()) {
                throw new IOException("Configs manifest missing file checksums.");
            }
            JsonObject filesMap = manifest.getAsJsonObject("files");
            long totalExtracted = 0;
            int fileCounter = 0;

            for (Map.Entry<String, JsonElement> e : filesMap.entrySet()) {
                String entryName = e.getKey();
                validateEntryName(entryName);
                String expectedHash = e.getValue().getAsJsonObject().get("sha256").getAsString();

                boolean isCfg = entryName.startsWith("config/");
                boolean isOpt = entryName.equals("options.txt");
                if (isCfg && !restoreConfigs) continue;
                if (isOpt && !restoreOptions) continue;
                if (isCfg) {
                    if (isBlockedConfigPath(entryName.substring("config/".length()))) continue;
                } else if (!isOpt) {
                    throw new IOException("Disallowed entry in configs archive: " + entryName);
                }

                ZipEntry ze = zf.getEntry(entryName);
                if (ze == null || ze.isDirectory()) {
                    throw new IOException("Missing config entry referenced by manifest: " + entryName);
                }
                fileCounter++;
                if (fileCounter > MAX_FILES) {
                    throw new IOException("Configs archive contains too many files.");
                }

                Path dest = normStage.resolve(entryName).normalize();
                if (!dest.startsWith(normStage)) {
                    throw new IOException("Path traversal detected: " + entryName);
                }
                Files.createDirectories(dest.getParent());

                MessageDigest md = sha256Digest();
                try (InputStream is = zf.getInputStream(ze);
                     OutputStream os = new BufferedOutputStream(Files.newOutputStream(dest))) {
                    byte[] buf = new byte[65536];
                    int read;
                    while ((read = is.read(buf)) != -1) {
                        totalExtracted += read;
                        if (totalExtracted > MAX_UNCOMPRESSED_BYTES) {
                            throw new IOException("Extracted configs exceed size limit.");
                        }
                        md.update(buf, 0, read);
                        os.write(buf, 0, read);
                    }
                }
                String actualHash = HexFormat.of().formatHex(md.digest());
                if (!actualHash.equalsIgnoreCase(expectedHash)) {
                    throw new IOException("Config integrity check failed for " + entryName);
                }
                if (isCfg) configCount++;
                else if (isOpt) stagedOptions = true;
            }
        }
        return new StageResult(0, configCount, stagedOptions);
    }

    public static void writeRestorePlan(
            Path stagingDir,
            boolean includeMods,
            boolean includeConfigs,
            boolean includeOptions,
            int modCount,
            int configCount
    ) throws IOException {
        Files.createDirectories(stagingDir);
        Properties plan = new Properties();
        plan.setProperty("includeMods", String.valueOf(includeMods));
        plan.setProperty("includeConfigs", String.valueOf(includeConfigs));
        plan.setProperty("includeOptions", String.valueOf(includeOptions));
        plan.setProperty("modCount", String.valueOf(modCount));
        plan.setProperty("configCount", String.valueOf(configCount));
        plan.setProperty("stagedAt", String.valueOf(Instant.now().getEpochSecond()));
        try (OutputStream os = Files.newOutputStream(stagingDir.resolve("restore-plan.properties"))) {
            plan.store(os, "Pixly Cloud Sync Restore Plan");
        }
    }

    public static PackResult packSnapshot(
            Path gameDir,
            Path outputZip,
            String mcVersion,
            String modVersion,
            boolean includeMods,
            boolean includeConfigs,
            boolean includeOptions
    ) throws IOException {
        if (!includeMods && !includeConfigs && !includeOptions) {
            throw new IOException("Select at least one item (Mods or Configs) to sync.");
        }

        Files.createDirectories(outputZip.getParent());
        Map<String, FileMeta> fileMetas = new LinkedHashMap<>();
        int modCount = 0;
        int configCount = 0;
        long totalUncompressed = 0;

        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(outputZip)))) {
            zos.setLevel(Deflater.DEFAULT_COMPRESSION);

            if (includeMods) {
                Path modsDir = gameDir.resolve("mods");
                if (Files.isDirectory(modsDir)) {
                    try (Stream<Path> stream = Files.list(modsDir)) {
                        List<Path> jars = stream
                                .filter(p -> Files.isRegularFile(p) && !Files.isSymbolicLink(p))
                                .sorted()
                                .toList();
                        for (Path jar : jars) {
                            String fn = jar.getFileName().toString();
                            if (!fn.toLowerCase(Locale.ROOT).endsWith(".jar") || isPixlyManagedJar(fn)) {
                                continue;
                            }
                            if (!hasZipMagic(jar)) {
                                continue;
                            }
                            long size = Files.size(jar);
                            totalUncompressed += size;
                            if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                                throw new IOException("Snapshot exceeds " + (MAX_UNCOMPRESSED_BYTES / (1024 * 1024))
                                        + " MB uncompressed limit (at mods/" + fn + ").");
                            }
                            if (fileMetas.size() >= MAX_FILES - 2) {
                                throw new IOException("Snapshot exceeds " + MAX_FILES + " file limit (at mods/" + fn + ").");
                            }
                            String entryPath = "mods/" + fn;
                            // Store JARs uncompressed since JARs are already ZIP-compressed (much faster!)
                            String hash = writeStoredEntry(zos, entryPath, jar, size);
                            fileMetas.put(entryPath, new FileMeta(hash, size));
                            modCount++;
                        }
                    }
                }
            }

            if (includeConfigs) {
                Path configDir = gameDir.resolve("config");
                if (Files.isDirectory(configDir)) {
                    List<Path> files = new ArrayList<>();
                    Files.walkFileTree(configDir, new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                            if (dir.equals(configDir)) {
                                return FileVisitResult.CONTINUE;
                            }
                            if (attrs.isSymbolicLink()) {
                                return FileVisitResult.SKIP_SUBTREE;
                            }
                            String relDir = configDir.relativize(dir).toString().replace('\\', '/');
                            if (isSkippedCacheOrRepoDir(relDir)) {
                                return FileVisitResult.SKIP_SUBTREE;
                            }
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                            if (attrs.isRegularFile() && !attrs.isSymbolicLink()) {
                                String rel = configDir.relativize(file).toString().replace('\\', '/');
                                if (!isSkippedConfigFile(rel)) {
                                    files.add(file);
                                }
                            }
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFileFailed(Path file, IOException exc) {
                            return FileVisitResult.CONTINUE;
                        }
                    });
                    Collections.sort(files);
                    for (Path file : files) {
                        String rel = configDir.relativize(file).toString().replace('\\', '/');
                        long size = Files.size(file);
                        totalUncompressed += size;
                        if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                            throw new IOException("Snapshot exceeds " + (MAX_UNCOMPRESSED_BYTES / (1024 * 1024))
                                    + " MB uncompressed limit (at config/" + rel + ").");
                        }
                        if (fileMetas.size() >= MAX_FILES - 2) {
                            throw new IOException("Snapshot exceeds " + MAX_FILES + " file limit (at config/" + rel + ").");
                        }
                        String entryPath = "config/" + rel;
                        String hash = writeDeflatedEntry(zos, entryPath, file);
                        fileMetas.put(entryPath, new FileMeta(hash, size));
                        configCount++;
                    }
                }
            }

            if (includeOptions) {
                Path optionsFile = gameDir.resolve("options.txt");
                if (Files.isRegularFile(optionsFile) && !Files.isSymbolicLink(optionsFile)) {
                    long size = Files.size(optionsFile);
                    String hash = writeDeflatedEntry(zos, "options.txt", optionsFile);
                    fileMetas.put("options.txt", new FileMeta(hash, size));
                    configCount++;
                }
            }

            JsonObject manifest = new JsonObject();
            manifest.addProperty("schemaVersion", 1);
            manifest.addProperty("createdAt", Instant.now().getEpochSecond());
            manifest.addProperty("mcVersion", mcVersion);
            manifest.addProperty("modVersion", modVersion);
            manifest.addProperty("includesMods", includeMods);
            manifest.addProperty("includesConfigs", includeConfigs);
            manifest.addProperty("includesOptions", includeOptions);

            JsonObject filesObj = new JsonObject();
            for (Map.Entry<String, FileMeta> e : fileMetas.entrySet()) {
                JsonObject fm = new JsonObject();
                fm.addProperty("sha256", e.getValue().sha256);
                fm.addProperty("size", e.getValue().size);
                filesObj.add(e.getKey(), fm);
            }
            manifest.add("files", filesObj);

            byte[] manifestBytes = GSON.toJson(manifest).getBytes(StandardCharsets.UTF_8);
            ZipEntry me = new ZipEntry("manifest.json");
            zos.putNextEntry(me);
            zos.write(manifestBytes);
            zos.closeEntry();
        }

        String archiveSha = CloudSyncSigner.sha256(outputZip);
        long totalBytes = Files.size(outputZip);
        return new PackResult(outputZip, archiveSha, totalBytes, modCount, configCount);
    }

    public static StageResult unpackAndVerifySnapshot(
            Path zipPath,
            String expectedArchiveSha256,
            Path stagingDir,
            boolean restoreMods,
            boolean restoreConfigs,
            boolean restoreOptions
    ) throws IOException {
        if (!Files.isRegularFile(zipPath)) {
            throw new IOException("Downloaded snapshot file not found.");
        }
        if (expectedArchiveSha256 != null && !expectedArchiveSha256.isBlank()) {
            String actualSha = CloudSyncSigner.sha256(zipPath);
            if (!actualSha.equalsIgnoreCase(expectedArchiveSha256)) {
                throw new IOException("Snapshot SHA-256 verification failed.");
            }
        }

        deleteRecursive(stagingDir);
        Files.createDirectories(stagingDir);
        Path normStage = stagingDir.toAbsolutePath().normalize();

        int modCount = 0;
        int configCount = 0;
        boolean stagedOptions = false;
        boolean manifestHasMods = false;
        boolean manifestHasConfigs = false;
        boolean manifestHasOptions = false;

        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            ZipEntry manifestEntry = zf.getEntry("manifest.json");
            if (manifestEntry == null) {
                throw new IOException("Snapshot is missing manifest.json.");
            }
            JsonObject manifest;
            try (InputStream is = zf.getInputStream(manifestEntry)) {
                manifest = JsonParser.parseString(new String(is.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            }
            if (!manifest.has("files") || !manifest.get("files").isJsonObject()) {
                throw new IOException("Snapshot manifest is missing file checksums.");
            }
            manifestHasMods = !manifest.has("includesMods") || manifest.get("includesMods").getAsBoolean();
            manifestHasConfigs = !manifest.has("includesConfigs") || manifest.get("includesConfigs").getAsBoolean();
            manifestHasOptions = manifest.has("includesOptions") && manifest.get("includesOptions").getAsBoolean();

            JsonObject filesMap = manifest.getAsJsonObject("files");
            long totalExtracted = 0;
            int fileCounter = 0;

            for (Map.Entry<String, JsonElement> e : filesMap.entrySet()) {
                String entryName = e.getKey();
                validateEntryName(entryName);
                JsonObject meta = e.getValue().getAsJsonObject();
                String expectedHash = meta.get("sha256").getAsString();

                boolean isMod = entryName.startsWith("mods/");
                boolean isCfg = entryName.startsWith("config/");
                boolean isOpt = entryName.equals("options.txt");

                if (isMod && !restoreMods) continue;
                if (isCfg && !restoreConfigs) continue;
                if (isOpt && !restoreOptions) continue;

                if (isMod) {
                    String fn = entryName.substring("mods/".length());
                    if (fn.contains("/") || !fn.toLowerCase(Locale.ROOT).endsWith(".jar") || isPixlyManagedJar(fn)) {
                        throw new IOException("Disallowed mod entry in snapshot: " + entryName);
                    }
                } else if (isCfg) {
                    String rel = entryName.substring("config/".length());
                    if (isBlockedConfigPath(rel)) {
                        continue;
                    }
                } else if (!isOpt) {
                    throw new IOException("Disallowed path in snapshot: " + entryName);
                }

                ZipEntry ze = zf.getEntry(entryName);
                if (ze == null || ze.isDirectory()) {
                    throw new IOException("Missing file referenced by manifest: " + entryName);
                }

                fileCounter++;
                if (fileCounter > MAX_FILES) {
                    throw new IOException("Snapshot contains too many files.");
                }

                Path dest = normStage.resolve(entryName).normalize();
                if (!dest.startsWith(normStage)) {
                    throw new IOException("Path traversal detected: " + entryName);
                }
                Files.createDirectories(dest.getParent());

                MessageDigest md;
                try {
                    md = MessageDigest.getInstance("SHA-256");
                } catch (Exception ex) {
                    throw new IOException("SHA-256 unavailable", ex);
                }

                try (InputStream is = zf.getInputStream(ze);
                     OutputStream os = new BufferedOutputStream(Files.newOutputStream(dest))) {
                    byte[] buf = new byte[65536];
                    int read;
                    while ((read = is.read(buf)) != -1) {
                        totalExtracted += read;
                        if (totalExtracted > MAX_UNCOMPRESSED_BYTES) {
                            throw new IOException("Extracted snapshot exceeds size limit.");
                        }
                        md.update(buf, 0, read);
                        os.write(buf, 0, read);
                    }
                }

                String actualFileHash = HexFormat.of().formatHex(md.digest());
                if (!actualFileHash.equalsIgnoreCase(expectedHash)) {
                    deleteRecursive(stagingDir);
                    throw new IOException("File integrity check failed for " + entryName);
                }

                if (isMod) modCount++;
                else if (isCfg) configCount++;
                else if (isOpt) stagedOptions = true;
            }
        }

        // Write simple JDK Properties restore plan so CloudSyncApplier has zero external dependencies
        Properties plan = new Properties();
        plan.setProperty("includeMods", String.valueOf(restoreMods && manifestHasMods));
        plan.setProperty("includeConfigs", String.valueOf(restoreConfigs && manifestHasConfigs));
        plan.setProperty("includeOptions", String.valueOf(restoreOptions && manifestHasOptions && stagedOptions));
        plan.setProperty("modCount", String.valueOf(modCount));
        plan.setProperty("configCount", String.valueOf(configCount));
        plan.setProperty("stagedAt", String.valueOf(Instant.now().getEpochSecond()));

        try (OutputStream os = Files.newOutputStream(stagingDir.resolve("restore-plan.properties"))) {
            plan.store(os, "Pixly Cloud Sync Restore Plan");
        }

        return new StageResult(modCount, configCount, stagedOptions);
    }

    private static void validateEntryName(String name) throws IOException {
        if (name == null || name.isBlank() || name.startsWith("/") || name.contains("\\") || name.contains("\0")) {
            throw new IOException("Unsafe snapshot entry path: " + name);
        }
        for (String part : name.split("/")) {
            if (part.equals("..") || part.equals(".")) {
                throw new IOException("Path traversal in snapshot: " + name);
            }
        }
    }

    private static boolean hasZipMagic(Path file) {
        try (InputStream is = Files.newInputStream(file)) {
            byte[] header = is.readNBytes(4);
            return header.length == 4
                    && header[0] == 'P'
                    && header[1] == 'K'
                    && header[2] == 3
                    && header[3] == 4;
        } catch (IOException e) {
            return false;
        }
    }

    private static String writeStoredEntry(ZipOutputStream zos, String entryName, Path file, long size) throws IOException {
        CRC32 crc = new CRC32();
        MessageDigest md = sha256Digest();
        try (InputStream is = Files.newInputStream(file)) {
            byte[] buf = new byte[65536];
            int read;
            while ((read = is.read(buf)) != -1) {
                crc.update(buf, 0, read);
                md.update(buf, 0, read);
            }
        }
        ZipEntry entry = new ZipEntry(entryName);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(size);
        entry.setCompressedSize(size);
        entry.setCrc(crc.getValue());
        zos.putNextEntry(entry);
        Files.copy(file, zos);
        zos.closeEntry();
        return HexFormat.of().formatHex(md.digest());
    }

    private static String writeDeflatedEntry(ZipOutputStream zos, String entryName, Path file) throws IOException {
        MessageDigest md = sha256Digest();
        ZipEntry entry = new ZipEntry(entryName);
        zos.putNextEntry(entry);
        try (InputStream is = Files.newInputStream(file)) {
            byte[] buf = new byte[65536];
            int read;
            while ((read = is.read(buf)) != -1) {
                md.update(buf, 0, read);
                zos.write(buf, 0, read);
            }
        }
        zos.closeEntry();
        return HexFormat.of().formatHex(md.digest());
    }

    private static MessageDigest sha256Digest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }

    public static void deleteRecursive(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> paths = walk.sorted((a, b) -> b.compareTo(a)).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        }
    }

    private record FileMeta(String sha256, long size) {
    }

    public record LocalModEntry(String fileName, Path path, String sha256, long size, String pop) {
    }

    public record PackResult(Path zipPath, String sha256, long totalBytes, int modCount, int configCount) {
    }

    public record StageResult(int modCount, int configCount, boolean includesOptions) {
    }
}
