package dev.pixly.loader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixins;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Runs at Fabric {@code preLaunch} before Minecraft starts:
 * <ol>
 *   <li>Applies any leftover staged Modrinth updates or Cloud Sync restores if the shutdown applier did not run.</li>
 *   <li>Fetches the latest mod manifest directly from the Pixly server ({@code https://pixly.noemt.dev}) for the
 *       running Minecraft version, verifies SHA-256, and caches the jars under {@code config/pixly/loader/cache/}.</li>
 *   <li>Injects the downloaded jar(s) directly into Fabric's KnotClassLoader and registers their Mixins so the
 *       newest version runs immediately on this very launch (with automatic offline fallback to cached jars).</li>
 * </ol>
 */
public final class PixlyLoaderPreLaunch implements PreLaunchEntrypoint {
    private static final Logger LOGGER = LoggerFactory.getLogger("PixlyLoader");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String DEFAULT_SERVER_URL = "https://pixly.noemt.dev";

    @Override
    public void onPreLaunch() {
        FabricLoader loader = FabricLoader.getInstance();
        Path gameDir = loader.getGameDir();
        Path modsDir = gameDir.resolve("mods");
        Path configDir = loader.getConfigDir().resolve("pixly");

        try {
            Files.createDirectories(modsDir);
            Files.createDirectories(configDir);
        } catch (IOException e) {
            LOGGER.warn("Failed creating loader directories", e);
            return;
        }

        // 1. Apply any leftover staged Cloud Sync restore or Modrinth updates
        applyFallbackStagedSync(gameDir, modsDir, loader.getConfigDir(), configDir);
        applyStagedModrinthUpdates(modsDir, configDir);

        // 2. Load configuration
        LoaderConfig cfg = loadOrCreateConfig(configDir.resolve("loader.json"));
        System.setProperty("pixly.server.url", cfg.serverUrl);
        if (!cfg.enabled) {
            LOGGER.info("Pixly direct loader is disabled in config/pixly/loader.json.");
            return;
        }

        String mcVersion = loader.getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("");
        if (mcVersion.isBlank()) {
            LOGGER.warn("Could not detect Minecraft version; skipping direct server load.");
            return;
        }

        // 3. Fetch latest mod files directly from server (or fall back to local cache) and inject into Fabric
        Path versionCacheDir = configDir.resolve("loader").resolve("cache").resolve(sanitize(mcVersion));
        try {
            Files.createDirectories(versionCacheDir);
        } catch (IOException e) {
            LOGGER.warn("Failed creating loader cache dir {}", versionCacheDir, e);
            return;
        }

        loadLatestModsFromServer(loader, cfg, mcVersion, versionCacheDir);
    }

    private void loadLatestModsFromServer(
            FabricLoader loader,
            LoaderConfig cfg,
            String mcVersion,
            Path cacheDir
    ) {
        Path cachedManifestFile = cacheDir.resolve("manifest.json");
        JsonObject manifest = fetchRemoteManifest(cfg.serverUrl, mcVersion);
        boolean fromRemote = manifest != null;

        if (manifest != null) {
            try {
                Files.writeString(cachedManifestFile, GSON.toJson(manifest), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
        } else if (Files.isRegularFile(cachedManifestFile)) {
            LOGGER.warn("Pixly server unreachable; falling back to cached manifest for MC {}.", mcVersion);
            try {
                manifest = JsonParser.parseString(Files.readString(cachedManifestFile, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                LOGGER.warn("Failed reading cached manifest", e);
            }
        }

        if (manifest == null || !manifest.has("files") || !manifest.get("files").isJsonArray()) {
            // Final offline fallback: inspect any cached .jar files directly
            loadFallbackCachedJars(loader, cacheDir);
            return;
        }

        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        Set<String> keepFiles = new HashSet<>();
        keepFiles.add("manifest.json");

        JsonArray files = manifest.getAsJsonArray("files");
        for (JsonElement elem : files) {
            if (!elem.isJsonObject()) {
                continue;
            }
            JsonObject entry = elem.getAsJsonObject();
            String modId = getStr(entry, "id");
            String version = getStr(entry, "version");
            String fileName = sanitize(getStr(entry, "fileName"));
            String expectedSha256 = getStr(entry, "sha256").toLowerCase(Locale.ROOT);
            String downloadUrl = getStr(entry, "downloadUrl");

            if (modId.isBlank() || fileName.isBlank() || !fileName.endsWith(".jar")) {
                continue;
            }
            if (loader.isModLoaded(modId)) {
                LOGGER.info("Mod '{}' is already loaded from mods/; skipping dynamic server copy.", modId);
                continue;
            }

            keepFiles.add(fileName);
            Path cachedJar = cacheDir.resolve(fileName);
            boolean upToDate = false;
            if (Files.isRegularFile(cachedJar)) {
                try {
                    String localHash = sha256(cachedJar);
                    upToDate = expectedSha256.isBlank() || localHash.equalsIgnoreCase(expectedSha256);
                } catch (IOException ignored) {
                }
            }

            if (!upToDate && fromRemote && !downloadUrl.isBlank()) {
                if (!downloadJar(http, downloadUrl, cachedJar, expectedSha256)) {
                    LOGGER.warn("Failed downloading {} from {}; checking cached jar.", fileName, downloadUrl);
                }
            }

            if (!Files.isRegularFile(cachedJar)) {
                LOGGER.error("No valid jar available for {} ({}).", modId, fileName);
                continue;
            }

            String actualSha256 = "";
            try {
                actualSha256 = sha256(cachedJar);
                if (!expectedSha256.isBlank() && !actualSha256.equalsIgnoreCase(expectedSha256)) {
                    LOGGER.error("SHA-256 verification failed for {}; refusing to load.", fileName);
                    continue;
                }
            } catch (IOException e) {
                LOGGER.error("Could not hash {}", cachedJar, e);
                continue;
            }

            List<String> mixins = readStringList(entry, "mixins");
            List<String> clientEps = readStringList(entry, "clientEntrypoints");
            List<String> modmenuEps = readStringList(entry, "modmenuEntrypoints");

            injectJarIntoFabric(modId, version, cachedJar, actualSha256, mixins, clientEps, modmenuEps);
        }

        // Prune obsolete cached jars for this MC version
        if (fromRemote) {
            try (Stream<Path> stream = Files.list(cacheDir)) {
                for (Path p : stream.toList()) {
                    String fn = p.getFileName().toString();
                    if (fn.endsWith(".jar") && !keepFiles.contains(fn)) {
                        Files.deleteIfExists(p);
                    }
                }
            } catch (IOException ignored) {
            }
        }
    }

    private void loadFallbackCachedJars(FabricLoader loader, Path cacheDir) {
        try (Stream<Path> stream = Files.list(cacheDir)) {
            List<Path> jars = stream
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".jar"))
                    .toList();
            for (Path jar : jars) {
                JarMeta meta = inspectJar(jar);
                if (meta == null || meta.id.isBlank() || loader.isModLoaded(meta.id)) {
                    continue;
                }
                String hash = sha256(jar);
                injectJarIntoFabric(meta.id, meta.version, jar, hash, meta.mixins, meta.clientEps, meta.modmenuEps);
            }
        } catch (Exception e) {
            LOGGER.warn("Offline fallback scan failed", e);
        }
    }

    private void injectJarIntoFabric(
            String modId,
            String version,
            Path jarPath,
            String sha256,
            List<String> mixins,
            List<String> clientEntrypoints,
            List<String> modmenuEntrypoints
    ) {
        try {
            FabricLauncherBase.getLauncher().addToClassPath(jarPath);
            for (String mixinConfig : mixins) {
                if (!mixinConfig.isBlank()) {
                    Mixins.addConfiguration(mixinConfig);
                }
            }
            PixlyLoaderRuntime.register(new PixlyLoaderRuntime.LoadedMod(
                    modId, version, jarPath, sha256, clientEntrypoints, modmenuEntrypoints
            ));
            if ("pixly".equals(modId)) {
                System.setProperty("pixly.loaded.jar", jarPath.toAbsolutePath().toString());
                System.setProperty("pixly.loaded.sha256", sha256);
                System.setProperty("pixly.loaded.version", version);
            }
            LOGGER.info("Loaded {} ({}) directly into Fabric from {}", modId, version, jarPath.getFileName());
        } catch (Throwable t) {
            LOGGER.error("Failed injecting {} ({}) into Fabric classpath", modId, jarPath, t);
        }
    }

    private JsonObject fetchRemoteManifest(String serverUrl, String mcVersion) {
        try {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(6))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            String encodedMc = URLEncoder.encode(mcVersion, StandardCharsets.UTF_8);
            String url = serverUrl.replaceAll("/+$", "") + "/api/mod/manifest?mc=" + encodedMc;

            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Accept", "application/json")
                    .header("User-Agent", "pixly-loader/1.0")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                LOGGER.warn("Server manifest request failed with HTTP {} ({})", resp.statusCode(), url);
                return null;
            }
            JsonElement parsed = JsonParser.parseString(resp.body());
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception e) {
            LOGGER.warn("Could not reach Pixly server ({}): {}", serverUrl, e.getMessage());
            return null;
        }
    }

    private boolean downloadJar(HttpClient http, String url, Path dest, String expectedSha256) {
        Path tmp = dest.resolveSibling(dest.getFileName() + ".tmp");
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", "pixly-loader/1.0")
                    .timeout(Duration.ofSeconds(45))
                    .GET()
                    .build();
            HttpResponse<Path> resp = http.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                Files.deleteIfExists(tmp);
                LOGGER.warn("Download {} returned HTTP {}", url, resp.statusCode());
                return false;
            }
            if (!expectedSha256.isBlank()) {
                String actual = sha256(tmp);
                if (!actual.equalsIgnoreCase(expectedSha256)) {
                    Files.deleteIfExists(tmp);
                    LOGGER.error("Downloaded jar {} failed SHA-256 check (expected {}, got {})",
                            dest.getFileName(), expectedSha256, actual);
                    return false;
                }
            }
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
            LOGGER.warn("Error downloading {}: {}", url, e.getMessage());
            return false;
        }
    }

    private void applyFallbackStagedSync(Path gameDir, Path modsDir, Path rootConfigDir, Path pixlyConfigDir) {
        Path stagedRoot = pixlyConfigDir.resolve("sync-staged");
        Path planFile = stagedRoot.resolve("restore-plan.properties");
        if (!Files.isRegularFile(planFile)) {
            return;
        }
        try {
            Properties props = new Properties();
            try (InputStream is = Files.newInputStream(planFile)) {
                props.load(is);
            }
            boolean includeMods = Boolean.parseBoolean(props.getProperty("includeMods", "true"));
            boolean includeConfigs = Boolean.parseBoolean(props.getProperty("includeConfigs", "true"));
            boolean includeOptions = Boolean.parseBoolean(props.getProperty("includeOptions", "false"));

            if (includeConfigs) {
                Path stagedCfg = stagedRoot.resolve("config");
                if (Files.isDirectory(stagedCfg)) {
                    copyDirectoryMerge(stagedCfg, rootConfigDir);
                }
            }
            if (includeOptions) {
                Path stagedOpts = stagedRoot.resolve("options.txt");
                if (Files.isRegularFile(stagedOpts)) {
                    Files.copy(stagedOpts, gameDir.resolve("options.txt"), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (includeMods) {
                Path stagedMods = stagedRoot.resolve("mods");
                if (Files.isDirectory(stagedMods)) {
                    try (Stream<Path> s = Files.list(stagedMods)) {
                        for (Path jar : s.toList()) {
                            String fn = jar.getFileName().toString();
                            if (fn.endsWith(".jar") && !fn.toLowerCase(Locale.ROOT).startsWith("pixly-loader")) {
                                Files.copy(jar, modsDir.resolve(fn), StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                    }
                }
            }
            deleteRecursive(stagedRoot);
            LOGGER.info("Applied pending Cloud Sync restore during preLaunch fallback.");
        } catch (Exception e) {
            LOGGER.warn("Fallback Cloud Sync restore encountered an issue (some jars may be locked until restart)", e);
        }
    }

    private void applyStagedModrinthUpdates(Path modsDir, Path configDir) {
        Path stagedDir = configDir.resolve("updater").resolve("staged");
        Path manifestFile = configDir.resolve("updater").resolve("staged-manifest.json");
        if (!Files.exists(manifestFile)) {
            return;
        }
        try {
            JsonObject manifest = JsonParser.parseString(Files.readString(manifestFile, StandardCharsets.UTF_8)).getAsJsonObject();
            boolean backup = !manifest.has("backupOldJars") || manifest.get("backupOldJars").getAsBoolean();
            JsonObject replacements = manifest.has("replacements") && manifest.get("replacements").isJsonObject()
                    ? manifest.getAsJsonObject("replacements")
                    : new JsonObject();
            Path backupDir = modsDir.resolve(".update-backup");
            if (backup) {
                Files.createDirectories(backupDir);
            }

            int applied = 0;
            for (Map.Entry<String, JsonElement> e : replacements.entrySet()) {
                JsonObject item = e.getValue().getAsJsonObject();
                String oldName = item.get("oldFile").getAsString();
                String stagedName = item.get("stagedFile").getAsString();
                String newName = item.get("newFile").getAsString();

                Path stagedJar = stagedDir.resolve(stagedName);
                if (!Files.isRegularFile(stagedJar)) {
                    continue;
                }
                Path oldJar = modsDir.resolve(oldName);
                Path newJar = modsDir.resolve(newName);
                if (Files.exists(oldJar)) {
                    if (backup) {
                        Files.move(oldJar, backupDir.resolve(oldName), StandardCopyOption.REPLACE_EXISTING);
                    } else {
                        Files.deleteIfExists(oldJar);
                    }
                }
                Files.move(stagedJar, newJar, StandardCopyOption.REPLACE_EXISTING);
                applied++;
            }
            Files.deleteIfExists(manifestFile);
            if (applied > 0) {
                LOGGER.info("Applied {} staged Modrinth update(s).", applied);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed applying staged Modrinth updates", e);
        }
    }

    private static void copyDirectoryMerge(Path srcDir, Path dstDir) throws IOException {
        try (Stream<Path> walk = Files.walk(srcDir)) {
            for (Path p : walk.toList()) {
                Path rel = srcDir.relativize(p);
                String norm = rel.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                if (norm.equals("pixly/cloud-auth.json") || norm.startsWith("pixly/loader/") || norm.startsWith("pixly/sync-staged/")) {
                    continue;
                }
                Path target = dstDir.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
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

    private static JarMeta inspectJar(Path jar) {
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            ZipEntry entry = zf.getEntry("fabric.mod.json");
            if (entry == null) {
                return null;
            }
            try (InputStream is = zf.getInputStream(entry)) {
                JsonObject meta = JsonParser.parseString(new String(is.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                String id = getStr(meta, "id");
                String version = getStr(meta, "version");
                List<String> mixins = new ArrayList<>();
                if (meta.has("mixins") && meta.get("mixins").isJsonArray()) {
                    for (JsonElement m : meta.getAsJsonArray("mixins")) {
                        if (m.isJsonPrimitive()) mixins.add(m.getAsString());
                        else if (m.isJsonObject() && m.getAsJsonObject().has("config")) {
                            mixins.add(m.getAsJsonObject().get("config").getAsString());
                        }
                    }
                }
                List<String> clientEps = new ArrayList<>();
                List<String> modmenuEps = new ArrayList<>();
                if (meta.has("entrypoints") && meta.get("entrypoints").isJsonObject()) {
                    JsonObject eps = meta.getAsJsonObject("entrypoints");
                    extractEntrypoints(eps, "client", clientEps);
                    extractEntrypoints(eps, "modmenu", modmenuEps);
                }
                return new JarMeta(id, version, mixins, clientEps, modmenuEps);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void extractEntrypoints(JsonObject eps, String key, List<String> out) {
        if (!eps.has(key) || !eps.get(key).isJsonArray()) {
            return;
        }
        for (JsonElement el : eps.getAsJsonArray(key)) {
            if (el.isJsonPrimitive()) out.add(el.getAsString());
            else if (el.isJsonObject() && el.getAsJsonObject().has("value")) {
                out.add(el.getAsJsonObject().get("value").getAsString());
            }
        }
    }

    private LoaderConfig loadOrCreateConfig(Path file) {
        LoaderConfig cfg = new LoaderConfig();
        boolean needsSave = !Files.exists(file);
        if (Files.exists(file)) {
            try {
                JsonObject obj = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                if (obj.has("enabled")) cfg.enabled = obj.get("enabled").getAsBoolean();
                if (obj.has("serverUrl")) {
                    String s = obj.get("serverUrl").getAsString().trim();
                    if (!s.isBlank()) cfg.serverUrl = s;
                } else {
                    needsSave = true;
                }
            } catch (Exception ignored) {
                needsSave = true;
            }
        }
        if (needsSave) {
            saveConfig(file, cfg);
        }
        return cfg;
    }

    private void saveConfig(Path file, LoaderConfig cfg) {
        try {
            JsonObject obj = new JsonObject();
            obj.addProperty("enabled", cfg.enabled);
            obj.addProperty("serverUrl", cfg.serverUrl);
            Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static String getStr(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : "";
    }

    private static List<String> readStringList(JsonObject obj, String key) {
        List<String> out = new ArrayList<>();
        if (obj.has(key) && obj.get(key).isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray(key)) {
                if (el.isJsonPrimitive()) {
                    out.add(el.getAsString());
                }
            }
        }
        return out;
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buf = new byte[16384];
                int read;
                while ((read = is.read(buf)) != -1) {
                    md.update(buf, 0, read);
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("SHA-256 failed", e);
        }
    }

    private static String sanitize(String s) {
        return s.replaceAll("[^a-zA-Z0-9._+\\-]", "_");
    }

    private record JarMeta(
            String id,
            String version,
            List<String> mixins,
            List<String> clientEps,
            List<String> modmenuEps
    ) {
    }

    private static final class LoaderConfig {
        boolean enabled = true;
        String serverUrl = DEFAULT_SERVER_URL;
    }
}
