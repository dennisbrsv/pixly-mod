package dev.pixly.feature.updater;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pixly.core.config.PixlySettings;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Scans {@code mods/}, matches jars to Modrinth via SHA-512 hash (with metadata fallback mapping),
 * checks compatible Fabric updates for the current Minecraft version, and safely stages updates
 * with SHA-512 verification for installation at startup.
 */
public final class ModrinthUpdaterService {
    private static final Logger LOGGER = LoggerFactory.getLogger("ModUpdater");
    private static final String MODRINTH_API = "https://api.modrinth.com/v2";
    private static final String USER_AGENT = "mod-updater/1.0 (+https://github.com/dennisbrsv/pixly-mod)";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path modsDir;
    private final Path stagedDir;
    private final Path manifestFile;
    private final UpdaterConfig config;
    private final HttpClient http;
    private final AtomicBoolean busy = new AtomicBoolean(false);

    private volatile List<ManagedModEntry> entries = List.of();
    private volatile String statusMessage = "Not scanned yet";
    private volatile String currentMcVersion;

    public ModrinthUpdaterService(Path configDir) {
        this.modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        this.stagedDir = configDir.resolve("updater").resolve("staged");
        this.manifestFile = configDir.resolve("updater").resolve("staged-manifest.json");
        this.config = new UpdaterConfig(configDir.resolve("updater.json"));
        this.config.load();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.currentMcVersion = FabricLoader.getInstance()
                .getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("26.4.1");
    }

    public List<ManagedModEntry> entries() {
        return entries;
    }

    public boolean isBusy() {
        return busy.get();
    }

    public String statusMessage() {
        return statusMessage;
    }

    public UpdaterConfig config() {
        return config;
    }

    public String minecraftVersion() {
        return currentMcVersion;
    }

    public void setPreviewEntries(List<ManagedModEntry> preview, String message) {
        this.entries = List.copyOf(preview);
        this.statusMessage = message;
    }

    public void setSelected(ManagedModEntry entry, boolean selected) {
        entry.selected = selected;
        config.setSelected(entry.fileName, selected);
        config.save();
    }

    public void selectAll(boolean selected) {
        for (ManagedModEntry entry : entries) {
            if (entry.source != ManagedModEntry.MappingSource.UNMATCHED) {
                entry.selected = selected;
                config.setSelected(entry.fileName, selected);
            }
        }
        config.save();
    }

    public void setManualMapping(ManagedModEntry entry, String projectIdOrSlug) {
        config.setManualProject(entry.fileName, projectIdOrSlug);
        config.save();
    }

    /**
     * Asynchronously scans {@code mods/} and checks Modrinth for updates.
     */
    public CompletableFuture<List<ManagedModEntry>> scanAsync(
            PixlySettings.UpdateChannel channel,
            boolean fallbackMapping,
            boolean autoStageUpdates,
            boolean backupOldJars
    ) {
        if (!busy.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(entries);
        }
        statusMessage = "Scanning mods...";
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<ManagedModEntry> found = scanLocalJars();
                if (found.isEmpty()) {
                    entries = List.of();
                    statusMessage = "No jar files found in mods/";
                    return entries;
                }

                statusMessage = "Matching " + found.size() + " files on Modrinth...";
                matchByHash(found);

                if (fallbackMapping) {
                    for (ManagedModEntry entry : found) {
                        String manual = config.manualProject(entry.fileName);
                        if (!manual.isBlank()) {
                            entry.projectId = manual;
                            entry.source = ManagedModEntry.MappingSource.MANUAL;
                        } else if (entry.source == ManagedModEntry.MappingSource.UNMATCHED) {
                            tryMapByMetadata(entry);
                        }
                    }
                }

                statusMessage = "Checking updates for MC " + currentMcVersion + "...";
                checkUpdates(found, channel);

                found.sort(Comparator
                        .comparingInt((ManagedModEntry e) -> switch (e.status) {
                            case UPDATE_AVAILABLE -> 0;
                            case STAGED -> 1;
                            case UP_TO_DATE -> 2;
                            case ERROR -> 3;
                            case UNMATCHED -> 4;
                            default -> 5;
                        })
                        .thenComparing(e -> e.displayName.toLowerCase(Locale.ROOT)));

                entries = List.copyOf(found);
                long updates = found.stream().filter(ManagedModEntry::canUpdate).count();
                long matched = found.stream().filter(e -> e.source != ManagedModEntry.MappingSource.UNMATCHED).count();
                statusMessage = found.size() + " files, " + matched + " mapped, " + updates + " update" + (updates == 1 ? "" : "s");

                if (autoStageUpdates && updates > 0) {
                    stageSelectedInternal(backupOldJars);
                }
                return entries;
            } catch (Exception e) {
                LOGGER.warn("Modrinth scan failed", e);
                statusMessage = "Scan failed: " + e.getMessage();
                return entries;
            } finally {
                busy.set(false);
            }
        });
    }

    /**
     * Downloads and stages all selected entries that have updates available.
     */
    public CompletableFuture<Integer> stageSelectedAsync(boolean backupOldJars) {
        if (!busy.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(0);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                return stageSelectedInternal(backupOldJars);
            } finally {
                busy.set(false);
            }
        });
    }

    private int stageSelectedInternal(boolean backupOldJars) {
        List<ManagedModEntry> targets = entries.stream()
                .filter(e -> e.selected && e.canUpdate())
                .toList();
        if (targets.isEmpty()) {
            statusMessage = "No selected updates to download";
            return 0;
        }
        int staged = 0;
        JsonObject manifest = loadManifest();
        manifest.addProperty("backupOldJars", backupOldJars);
        JsonObject replacements = manifest.has("replacements") && manifest.get("replacements").isJsonObject()
                ? manifest.getAsJsonObject("replacements")
                : new JsonObject();

        try {
            Files.createDirectories(stagedDir);
        } catch (IOException e) {
            statusMessage = "Failed to create staging folder";
            return 0;
        }

        for (ManagedModEntry entry : targets) {
            entry.status = ManagedModEntry.Status.DOWNLOADING;
            statusMessage = "Downloading " + entry.displayName + "...";
            try {
                String safeName = sanitizeFileName(entry.downloadFileName.isBlank()
                        ? entry.fileName
                        : entry.downloadFileName);
                Path dest = stagedDir.resolve(safeName);
                HttpRequest req = HttpRequest.newBuilder(URI.create(entry.downloadUrl))
                        .header("User-Agent", USER_AGENT)
                        .timeout(Duration.ofSeconds(60))
                        .GET()
                        .build();
                HttpResponse<Path> resp = http.send(req, HttpResponse.BodyHandlers.ofFile(dest));
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    throw new IOException("HTTP " + resp.statusCode());
                }
                if (!entry.downloadSha512.isBlank()) {
                    String actual = sha512(dest);
                    if (!actual.equalsIgnoreCase(entry.downloadSha512)) {
                        Files.deleteIfExists(dest);
                        throw new IOException("SHA-512 mismatch");
                    }
                }
                JsonObject item = new JsonObject();
                item.addProperty("oldFile", entry.fileName);
                item.addProperty("stagedFile", safeName);
                item.addProperty("newFile", safeName);
                item.addProperty("version", entry.latestVersion);
                replacements.add(entry.fileName, item);
                entry.status = ManagedModEntry.Status.STAGED;
                staged++;
            } catch (Exception e) {
                entry.status = ManagedModEntry.Status.ERROR;
                entry.errorMessage = e.getMessage() == null ? "Download failed" : e.getMessage();
                LOGGER.warn("Failed to stage update for {}", entry.fileName, e);
            }
        }

        manifest.add("replacements", replacements);
        saveManifest(manifest);
        statusMessage = staged + " update" + (staged == 1 ? "" : "s") + " staged for next launch";
        return staged;
    }

    private List<ManagedModEntry> scanLocalJars() throws IOException {
        if (!Files.isDirectory(modsDir)) {
            return List.of();
        }
        List<ManagedModEntry> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(modsDir)) {
            List<Path> jars = stream
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .toList();
            for (Path jar : jars) {
                String name = jar.getFileName().toString();
                if (name.startsWith("pixly-loader")) {
                    continue;
                }
                String hash = sha512(jar);
                ModMeta meta = readFabricMeta(jar);
                ManagedModEntry entry = new ManagedModEntry(name, jar, hash, meta.id, meta.name, meta.version);
                entry.selected = config.isSelected(name, true);
                result.add(entry);
            }
        }
        return result;
    }

    private void matchByHash(List<ManagedModEntry> found) {
        try {
            JsonArray hashes = new JsonArray();
            Map<String, ManagedModEntry> byHash = new LinkedHashMap<>();
            for (ManagedModEntry entry : found) {
                hashes.add(entry.sha512);
                byHash.put(entry.sha512.toLowerCase(Locale.ROOT), entry);
            }
            JsonObject body = new JsonObject();
            body.add("hashes", hashes);
            body.addProperty("algorithm", "sha512");

            JsonElement resp = postJson(MODRINTH_API + "/version_files", body);
            if (resp != null && resp.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : resp.getAsJsonObject().entrySet()) {
                    ManagedModEntry target = byHash.get(e.getKey().toLowerCase(Locale.ROOT));
                    if (target == null || !e.getValue().isJsonObject()) {
                        continue;
                    }
                    JsonObject ver = e.getValue().getAsJsonObject();
                    target.projectId = ver.has("project_id") ? ver.get("project_id").getAsString() : "";
                    target.source = ManagedModEntry.MappingSource.MODRINTH_HASH;
                    if (ver.has("version_number") && target.currentVersion.equals("?")) {
                        // keep existing metadata version if present
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Modrinth batch hash lookup failed", e);
        }
    }

    private void tryMapByMetadata(ManagedModEntry entry) {
        String query = !entry.modId.isBlank() ? entry.modId.replace('-', ' ').replace('_', ' ') : entry.displayName;
        if (query == null || query.isBlank()) {
            return;
        }
        try {
            String encodedQ = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String facets = URLEncoder.encode("[[\"project_type:mod\"],[\"categories:fabric\"]]", StandardCharsets.UTF_8);
            JsonElement resp = getJson(MODRINTH_API + "/search?limit=3&query=" + encodedQ + "&facets=" + facets);
            if (resp == null || !resp.isJsonObject()) {
                return;
            }
            JsonArray hits = resp.getAsJsonObject().getAsJsonArray("hits");
            if (hits == null) {
                return;
            }
            String normId = normalize(entry.modId);
            String normName = normalize(entry.displayName);
            for (JsonElement elem : hits) {
                JsonObject hit = elem.getAsJsonObject();
                String slug = hit.has("slug") ? hit.get("slug").getAsString() : "";
                String title = hit.has("title") ? hit.get("title").getAsString() : "";
                String normSlug = normalize(slug);
                String normTitle = normalize(title);
                if ((!normId.isEmpty() && (normSlug.equals(normId) || normTitle.equals(normId)))
                        || (!normName.isEmpty() && normTitle.equals(normName))) {
                    entry.projectId = hit.get("project_id").getAsString();
                    entry.projectSlug = slug;
                    entry.source = ManagedModEntry.MappingSource.MODRINTH_MAPPED;
                    return;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void checkUpdates(List<ManagedModEntry> found, PixlySettings.UpdateChannel channel) {
        // Batch update check for hash-matched entries
        List<ManagedModEntry> hashEntries = found.stream()
                .filter(e -> e.source == ManagedModEntry.MappingSource.MODRINTH_HASH)
                .toList();
        if (!hashEntries.isEmpty()) {
            try {
                JsonArray hashes = new JsonArray();
                Map<String, ManagedModEntry> byHash = new LinkedHashMap<>();
                for (ManagedModEntry e : hashEntries) {
                    hashes.add(e.sha512);
                    byHash.put(e.sha512.toLowerCase(Locale.ROOT), e);
                }
                JsonObject body = new JsonObject();
                body.add("hashes", hashes);
                body.addProperty("algorithm", "sha512");
                JsonArray loaders = new JsonArray();
                loaders.add("fabric");
                body.add("loaders", loaders);
                JsonArray gameVersions = new JsonArray();
                gameVersions.add(currentMcVersion);
                body.add("game_versions", gameVersions);

                JsonElement resp = postJson(MODRINTH_API + "/version_files/update", body);
                if (resp != null && resp.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> e : resp.getAsJsonObject().entrySet()) {
                        ManagedModEntry entry = byHash.get(e.getKey().toLowerCase(Locale.ROOT));
                        if (entry != null && e.getValue().isJsonObject()) {
                            applyVersionCandidate(entry, e.getValue().getAsJsonObject(), channel);
                        }
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Batch update check failed", e);
            }
        }

        // Fallback per-project check for mapped/manual entries
        for (ManagedModEntry entry : found) {
            if (entry.source == ManagedModEntry.MappingSource.UNMATCHED) {
                entry.status = ManagedModEntry.Status.UNMATCHED;
                continue;
            }
            if (entry.status != ManagedModEntry.Status.PENDING) {
                continue;
            }
            if (entry.source == ManagedModEntry.MappingSource.MODRINTH_HASH) {
                entry.status = ManagedModEntry.Status.UP_TO_DATE;
                continue;
            }
            try {
                String loaders = URLEncoder.encode("[\"fabric\"]", StandardCharsets.UTF_8);
                String versions = URLEncoder.encode("[\"" + currentMcVersion + "\"]", StandardCharsets.UTF_8);
                String url = MODRINTH_API + "/project/" + URLEncoder.encode(entry.projectId, StandardCharsets.UTF_8)
                        + "/version?loaders=" + loaders + "&game_versions=" + versions;
                JsonElement resp = getJson(url);
                if (resp == null || !resp.isJsonArray() || resp.getAsJsonArray().isEmpty()) {
                    entry.status = ManagedModEntry.Status.UP_TO_DATE;
                    continue;
                }
                for (JsonElement elem : resp.getAsJsonArray()) {
                    JsonObject ver = elem.getAsJsonObject();
                    if (channelAllows(ver.get("version_type").getAsString(), channel)) {
                        applyVersionCandidate(entry, ver, channel);
                        break;
                    }
                }
                if (entry.status == ManagedModEntry.Status.PENDING) {
                    entry.status = ManagedModEntry.Status.UP_TO_DATE;
                }
            } catch (Exception e) {
                entry.status = ManagedModEntry.Status.ERROR;
                entry.errorMessage = "Lookup failed";
            }
        }
    }

    private void applyVersionCandidate(ManagedModEntry entry, JsonObject ver, PixlySettings.UpdateChannel channel) {
        String verType = ver.has("version_type") ? ver.get("version_type").getAsString() : "release";
        if (!channelAllows(verType, channel)) {
            entry.status = ManagedModEntry.Status.UP_TO_DATE;
            return;
        }
        String newVer = ver.has("version_number") ? ver.get("version_number").getAsString() : "";
        JsonArray files = ver.getAsJsonArray("files");
        if (files == null || files.isEmpty()) {
            entry.status = ManagedModEntry.Status.UP_TO_DATE;
            return;
        }
        JsonObject file = files.get(0).getAsJsonObject();
        for (JsonElement fe : files) {
            JsonObject fo = fe.getAsJsonObject();
            if (fo.has("primary") && fo.get("primary").getAsBoolean()) {
                file = fo;
                break;
            }
        }
        String newHash = file.has("hashes") && file.getAsJsonObject("hashes").has("sha512")
                ? file.getAsJsonObject("hashes").get("sha512").getAsString()
                : "";
        if (!newHash.isBlank() && newHash.equalsIgnoreCase(entry.sha512)) {
            entry.status = ManagedModEntry.Status.UP_TO_DATE;
            entry.latestVersion = newVer;
            return;
        }
        if (newVer.equalsIgnoreCase(entry.currentVersion)) {
            entry.status = ManagedModEntry.Status.UP_TO_DATE;
            entry.latestVersion = newVer;
            return;
        }
        entry.latestVersion = newVer;
        entry.versionType = verType;
        entry.downloadUrl = file.has("url") ? file.get("url").getAsString() : "";
        entry.downloadFileName = file.has("filename") ? file.get("filename").getAsString() : entry.fileName;
        entry.downloadSha512 = newHash;
        entry.status = ManagedModEntry.Status.UPDATE_AVAILABLE;
    }

    private static boolean channelAllows(String versionType, PixlySettings.UpdateChannel channel) {
        String t = versionType == null ? "release" : versionType.toLowerCase(Locale.ROOT);
        return switch (channel) {
            case ALPHA -> true;
            case BETA -> t.equals("release") || t.equals("beta");
            case RELEASE -> t.equals("release");
        };
    }

    private JsonElement getJson(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            return null;
        }
        return JsonParser.parseString(resp.body());
    }

    private JsonElement postJson(String url, JsonObject body) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            return null;
        }
        return JsonParser.parseString(resp.body());
    }

    private JsonObject loadManifest() {
        try {
            if (Files.exists(manifestFile)) {
                JsonElement el = JsonParser.parseString(Files.readString(manifestFile, StandardCharsets.UTF_8));
                if (el.isJsonObject()) {
                    return el.getAsJsonObject();
                }
            }
        } catch (Exception ignored) {
        }
        return new JsonObject();
    }

    private void saveManifest(JsonObject manifest) {
        try {
            Files.createDirectories(manifestFile.getParent());
            Path tmp = manifestFile.resolveSibling(manifestFile.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(manifest), StandardCharsets.UTF_8);
            Files.move(tmp, manifestFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) {
        }
    }

    private static ModMeta readFabricMeta(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) {
                return new ModMeta("", "", "");
            }
            try (InputStream is = zip.getInputStream(entry)) {
                String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
                String id = obj.has("id") ? obj.get("id").getAsString() : "";
                String name = obj.has("name") ? obj.get("name").getAsString() : id;
                String version = obj.has("version") ? obj.get("version").getAsString() : "";
                return new ModMeta(id, name, version);
            }
        } catch (Exception ignored) {
            return new ModMeta("", "", "");
        }
    }

    private static String sha512(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-512");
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
            throw new IOException("SHA-512 failed", e);
        }
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String sanitizeFileName(String name) {
        return name.replaceAll("[^a-zA-Z0-9._+\\-]", "_");
    }

    private record ModMeta(String id, String name, String version) {
    }
}
