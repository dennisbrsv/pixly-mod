package dev.pixly.loader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Runs at Fabric {@code preLaunch} before Minecraft starts:
 * <ol>
 *   <li>Applies any staged Modrinth mod updates created by the in-game updater.</li>
 *   <li>Checks GitHub Releases for the latest mod jar matching the running Minecraft version
 *       and updates {@code mods/} automatically.</li>
 * </ol>
 */
public final class PixlyLoaderPreLaunch implements PreLaunchEntrypoint {
    private static final Logger LOGGER = LoggerFactory.getLogger("PixlyLoader");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DEFAULT_REPO = "dennisbrsv/pixly-mod";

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

        // 1. Apply any staged Modrinth updates before game loads mods
        applyStagedModrinthUpdates(modsDir, configDir);

        // 2. Check GitHub Releases for latest main mod jar matching current MC version
        LoaderConfig cfg = loadOrCreateConfig(configDir.resolve("loader.json"));
        if (!cfg.enabled) {
            return;
        }
        String mcVersion = loader.getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("");
        if (mcVersion.isBlank()) {
            return;
        }
        updateMainModFromGitHub(modsDir, configDir, cfg, mcVersion);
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
                LOGGER.info("Applied {} staged mod update(s).", applied);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed applying staged Modrinth updates", e);
        }
    }

    private void updateMainModFromGitHub(Path modsDir, Path configDir, LoaderConfig cfg, String mcVersion) {
        try {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();

            String apiUrl = cfg.includePrereleases
                    ? "https://api.github.com/repos/" + cfg.repo + "/releases?per_page=10"
                    : "https://api.github.com/repos/" + cfg.repo + "/releases/latest";

            HttpRequest req = HttpRequest.newBuilder(URI.create(apiUrl))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "pixly-loader/1.0")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return;
            }

            JsonObject release;
            if (cfg.includePrereleases) {
                JsonArray arr = JsonParser.parseString(resp.body()).getAsJsonArray();
                if (arr.isEmpty()) {
                    return;
                }
                release = arr.get(0).getAsJsonObject();
            } else {
                release = JsonParser.parseString(resp.body()).getAsJsonObject();
            }

            if (!release.has("assets") || !release.get("assets").isJsonArray()) {
                return;
            }
            String tag = release.has("tag_name") ? release.get("tag_name").getAsString() : "";
            String majorMinor = mcVersion.split("\\.")[0] + "." + (mcVersion.contains(".") ? mcVersion.split("\\.")[1] : "");

            JsonObject matchedAsset = null;
            for (JsonElement elem : release.getAsJsonArray("assets")) {
                JsonObject asset = elem.getAsJsonObject();
                String name = asset.get("name").getAsString().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".jar") || name.contains("sources") || name.contains("loader")) {
                    continue;
                }
                if (name.contains("+" + mcVersion.toLowerCase(Locale.ROOT))
                        || name.contains("+" + majorMinor.toLowerCase(Locale.ROOT))) {
                    matchedAsset = asset;
                    break;
                }
            }
            if (matchedAsset == null) {
                return;
            }

            String assetName = matchedAsset.get("name").getAsString();
            String downloadUrl = matchedAsset.get("browser_download_url").getAsString();
            Path targetJar = modsDir.resolve(assetName);
            if (Files.exists(targetJar) && tag.equals(cfg.lastInstalledTag)) {
                return;
            }

            Path tmp = configDir.resolve(assetName + ".tmp");
            HttpRequest dlReq = HttpRequest.newBuilder(URI.create(downloadUrl))
                    .header("User-Agent", "pixly-loader/1.0")
                    .timeout(Duration.ofSeconds(45))
                    .GET()
                    .build();
            HttpResponse<Path> dlResp = http.send(dlReq, HttpResponse.BodyHandlers.ofFile(tmp));
            if (dlResp.statusCode() < 200 || dlResp.statusCode() >= 300) {
                Files.deleteIfExists(tmp);
                return;
            }

            // Remove older main mod jars before moving newest jar into place
            try (Stream<Path> stream = Files.list(modsDir)) {
                for (Path p : stream.toList()) {
                    String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (fn.startsWith("pixly-") && fn.endsWith(".jar") && !fn.startsWith("pixly-loader") && !fn.equalsIgnoreCase(assetName)) {
                        Files.deleteIfExists(p);
                    }
                }
            }
            Files.move(tmp, targetJar, StandardCopyOption.REPLACE_EXISTING);
            cfg.lastInstalledTag = tag;
            saveConfig(configDir.resolve("loader.json"), cfg);
            LOGGER.info("Updated mod jar to {} ({}).", assetName, tag);
        } catch (Exception e) {
            LOGGER.debug("Loader update check skipped: {}", e.getMessage());
        }
    }

    private LoaderConfig loadOrCreateConfig(Path file) {
        LoaderConfig cfg = new LoaderConfig();
        if (Files.exists(file)) {
            try {
                JsonObject obj = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                if (obj.has("enabled")) cfg.enabled = obj.get("enabled").getAsBoolean();
                if (obj.has("repo")) cfg.repo = obj.get("repo").getAsString();
                if (obj.has("includePrereleases")) cfg.includePrereleases = obj.get("includePrereleases").getAsBoolean();
                if (obj.has("lastInstalledTag")) cfg.lastInstalledTag = obj.get("lastInstalledTag").getAsString();
                return cfg;
            } catch (Exception ignored) {
            }
        }
        saveConfig(file, cfg);
        return cfg;
    }

    private void saveConfig(Path file, LoaderConfig cfg) {
        try {
            JsonObject obj = new JsonObject();
            obj.addProperty("enabled", cfg.enabled);
            obj.addProperty("repo", cfg.repo);
            obj.addProperty("includePrereleases", cfg.includePrereleases);
            obj.addProperty("lastInstalledTag", cfg.lastInstalledTag);
            Files.writeString(file, GSON.toJson(obj), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static final class LoaderConfig {
        boolean enabled = true;
        String repo = DEFAULT_REPO;
        boolean includePrereleases = false;
        String lastInstalledTag = "";
    }
}
