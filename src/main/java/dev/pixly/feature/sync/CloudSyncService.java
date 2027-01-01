package dev.pixly.feature.sync;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pixly.ui.render.ToastManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates Clerk browser sign-in, paid subscription checks, cryptographically signed
 * chunked snapshot uploads, auto-sync, and verified one-click Cloud Sync restores.
 */
public final class CloudSyncService {
    private static final Logger LOGGER = LoggerFactory.getLogger("PixlyCloudSync");
    private static final Gson GSON = new Gson();
    private static final String EMPTY_SHA256 = CloudSyncSigner.sha256(new byte[0]);
    private static final long AUTO_UPLOAD_COOLDOWN_MS = 60_000L;

    private final Path gameDir;
    private final Path pixlyConfigDir;
    private final Path stagingDir;
    private final CloudAuthStore authStore;
    private final HttpClient http;
    private final String mcVersion;

    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final AtomicBoolean loginPolling = new AtomicBoolean(false);
    private final AtomicBoolean applierSpawned = new AtomicBoolean(false);

    private volatile String statusMessage = "";
    private volatile float progress = 0f;
    private volatile String pendingAuthUrl = "";
    private volatile SnapshotMeta snapshot = SnapshotMeta.EMPTY;
    private volatile boolean hasStagedRestore = false;
    private volatile String stagedSummary = "";
    private volatile long lastAutoUploadMs = 0L;

    public CloudSyncService(Path pixlyConfigDir) {
        this.gameDir = FabricLoader.getInstance().getGameDir();
        this.pixlyConfigDir = pixlyConfigDir;
        this.stagingDir = pixlyConfigDir.resolve("sync-staged");
        this.authStore = new CloudAuthStore(pixlyConfigDir.resolve("cloud-auth.json"));
        this.authStore.load();
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.mcVersion = FabricLoader.getInstance()
                .getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("26.4.1");

        detectExistingStagedRestore();
        if (authStore.isLoggedIn()) {
            refreshStatusAsync(false, true);
        }
    }

    public CloudAuthStore auth() {
        return authStore;
    }

    public boolean isLoggedIn() {
        return authStore.isLoggedIn();
    }

    public boolean hasCloudSyncAccess() {
        return authStore.isLoggedIn() && authStore.hasCloudSync();
    }

    public boolean isBusy() {
        return busy.get();
    }

    public boolean isLoggingIn() {
        return loginPolling.get();
    }

    public String pendingAuthUrl() {
        return pendingAuthUrl;
    }

    public String statusMessage() {
        return statusMessage;
    }

    public float progress() {
        return progress;
    }

    public SnapshotMeta snapshot() {
        return snapshot;
    }

    public boolean hasStagedRestore() {
        return hasStagedRestore;
    }

    public String stagedSummary() {
        return stagedSummary;
    }

    public String serverUrl() {
        return CloudSyncSigner.resolveServerUrl();
    }

    public String dashboardUrl() {
        return serverUrl() + "/dashboard";
    }

    public String billingUrl() {
        return serverUrl() + "/dashboard#billing";
    }

    private void detectExistingStagedRestore() {
        Path planFile = stagingDir.resolve("restore-plan.properties");
        if (!Files.isRegularFile(planFile)) {
            hasStagedRestore = false;
            stagedSummary = "";
            return;
        }
        try (InputStream is = Files.newInputStream(planFile)) {
            Properties props = new Properties();
            props.load(is);
            int mods = Integer.parseInt(props.getProperty("modCount", "0"));
            int cfgs = Integer.parseInt(props.getProperty("configCount", "0"));
            hasStagedRestore = true;
            stagedSummary = mods + " mod(s), " + cfgs + " config file(s) staged — restart to apply";
        } catch (Exception ignored) {
            hasStagedRestore = true;
            stagedSummary = "Snapshot staged — restart to apply";
        }
    }

    // -------------------------------------------------------------------------
    // Clerk Browser Sign-In
    // -------------------------------------------------------------------------

    public CompletableFuture<Boolean> startClerkLoginAsync() {
        if (!loginPolling.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(false);
        }
        pendingAuthUrl = "";
        statusMessage = "Contacting Pixly server...";

        return CompletableFuture.supplyAsync(() -> {
            try {
                URI startUri = URI.create(serverUrl() + "/api/mod/auth/start");
                byte[] emptyBody = "{}".getBytes(StandardCharsets.UTF_8);
                HttpRequest.Builder req = HttpRequest.newBuilder(startUri)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(15))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(emptyBody));
                CloudSyncSigner.applySignedHeaders(
                        req, "POST", startUri, CloudSyncSigner.sha256(emptyBody), mcVersion, "", ""
                );

                HttpResponse<String> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    statusMessage = "Sign-in failed: " + extractError(resp.body(), "HTTP " + resp.statusCode());
                    ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
                    return false;
                }

                JsonObject startJson = JsonParser.parseString(resp.body()).getAsJsonObject();
                String loginId = getStr(startJson, "loginId");
                String pollSecret = getStr(startJson, "pollSecret");
                String authorizeUrl = getStr(startJson, "authorizeUrl");
                int expiresIn = startJson.has("expiresIn") ? startJson.get("expiresIn").getAsInt() : 240;

                if (loginId.isBlank() || pollSecret.isBlank() || authorizeUrl.isBlank()) {
                    statusMessage = "Invalid login response from server.";
                    return false;
                }

                pendingAuthUrl = authorizeUrl;
                openBrowserUrl(authorizeUrl);
                statusMessage = "Sign in on pixly.noemt.dev/dashboard & click Authorize...";
                ToastManager.push("Opened Pixly sign-in in browser", ToastManager.Kind.INFO);

                long deadline = System.currentTimeMillis() + Math.min(expiresIn, 300) * 1000L;
                URI pollUri = URI.create(serverUrl() + "/api/mod/auth/poll");

                while (loginPolling.get() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(2000L);
                    if (!loginPolling.get()) {
                        statusMessage = "Sign-in cancelled.";
                        return false;
                    }

                    JsonObject pollBody = new JsonObject();
                    pollBody.addProperty("loginId", loginId);
                    pollBody.addProperty("pollSecret", pollSecret);
                    byte[] pollBytes = GSON.toJson(pollBody).getBytes(StandardCharsets.UTF_8);

                    HttpRequest.Builder pollReq = HttpRequest.newBuilder(pollUri)
                            .header("Content-Type", "application/json")
                            .timeout(Duration.ofSeconds(12))
                            .POST(HttpRequest.BodyPublishers.ofByteArray(pollBytes));
                    CloudSyncSigner.applySignedHeaders(
                            pollReq, "POST", pollUri, CloudSyncSigner.sha256(pollBytes), mcVersion, "", ""
                    );

                    HttpResponse<String> pollResp = http.send(pollReq.build(), HttpResponse.BodyHandlers.ofString());
                    if (pollResp.statusCode() < 200 || pollResp.statusCode() >= 300) {
                        continue;
                    }
                    JsonObject pollJson = JsonParser.parseString(pollResp.body()).getAsJsonObject();
                    String state = getStr(pollJson, "status");
                    if ("complete".equals(state)) {
                        String token = getStr(pollJson, "token");
                        JsonObject user = pollJson.getAsJsonObject("user");
                        String id = getStr(user, "id");
                        String username = getStr(user, "username");
                        String globalName = getStr(user, "globalName");
                        String email = getStr(user, "email");
                        String avatar = getStr(user, "avatar");
                        String plan = getStr(user, "plan");
                        boolean hasCloud = user.has("hasCloudSync") && user.get("hasCloudSync").getAsBoolean();
                        authStore.setSession(token, id, username, globalName, email, avatar, plan, hasCloud);
                        pendingAuthUrl = "";
                        statusMessage = "Signed in as " + authStore.globalName();
                        ToastManager.push("Signed in to Pixly Cloud!", ToastManager.Kind.SUCCESS);
                        refreshStatusInternal(true, false);
                        return true;
                    } else if ("error".equals(state)) {
                        statusMessage = getStr(pollJson, "error");
                        ToastManager.push("Sign-in failed", ToastManager.Kind.ERROR);
                        return false;
                    } else if ("expired".equals(state)) {
                        statusMessage = "Sign-in session expired. Try again.";
                        ToastManager.push("Sign-in expired", ToastManager.Kind.WARNING);
                        return false;
                    }
                }

                if (loginPolling.get()) {
                    statusMessage = "Sign-in timed out. Try again.";
                }
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                statusMessage = "Sign-in cancelled.";
                return false;
            } catch (Exception e) {
                LOGGER.warn("Clerk sign-in failed", e);
                statusMessage = "Sign-in error: " + e.getMessage();
                ToastManager.push("Could not connect to Pixly server", ToastManager.Kind.ERROR);
                return false;
            } finally {
                loginPolling.set(false);
                pendingAuthUrl = "";
            }
        });
    }

    public void cancelLogin() {
        loginPolling.set(false);
        pendingAuthUrl = "";
        statusMessage = "Sign-in cancelled.";
    }

    public CompletableFuture<Void> logoutAsync() {
        String token = authStore.token();
        authStore.clearSession();
        snapshot = SnapshotMeta.EMPTY;
        statusMessage = "Signed out.";
        ToastManager.push("Signed out of Pixly Cloud", ToastManager.Kind.INFO);

        return CompletableFuture.runAsync(() -> {
            if (token.isBlank()) {
                return;
            }
            try {
                URI uri = URI.create(serverUrl() + "/api/mod/auth/logout");
                HttpRequest req = HttpRequest.newBuilder(uri)
                        .header("Authorization", "Bearer " + token)
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();
                http.send(req, HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
            }
        });
    }

    public CompletableFuture<Void> refreshStatusAsync() {
        return refreshStatusAsync(true, false);
    }

    public CompletableFuture<Void> refreshStatusAsync(boolean forceRefresh, boolean allowAutoPull) {
        if (!authStore.isLoggedIn()) {
            snapshot = SnapshotMeta.EMPTY;
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> refreshStatusInternal(forceRefresh, allowAutoPull));
    }

    private void refreshStatusInternal(boolean forceRefresh, boolean allowAutoPull) {
        String token = authStore.token();
        if (token.isBlank()) {
            return;
        }
        try {
            URI uri = URI.create(serverUrl() + "/api/mod/auth/me" + (forceRefresh ? "?refresh=1" : ""));
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .header("Authorization", "Bearer " + token)
                    .header("User-Agent", "pixly-mod/" + CloudSyncSigner.resolveModVersion())
                    .timeout(Duration.ofSeconds(12))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 401) {
                authStore.clearSession();
                snapshot = SnapshotMeta.EMPTY;
                statusMessage = "Session expired or revoked. Please sign in again.";
                return;
            }
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (obj.has("user") && obj.get("user").isJsonObject()) {
                    JsonObject u = obj.getAsJsonObject("user");
                    boolean hasCloud = u.has("hasCloudSync") && u.get("hasCloudSync").getAsBoolean();
                    String plan = getStr(u, "plan");
                    authStore.setSession(
                            token,
                            getStr(u, "id"),
                            getStr(u, "username"),
                            getStr(u, "globalName"),
                            getStr(u, "email"),
                            getStr(u, "avatar"),
                            plan,
                            hasCloud
                    );
                }
                if (obj.has("snapshot") && obj.get("snapshot").isJsonObject()) {
                    snapshot = SnapshotMeta.fromJson(obj.getAsJsonObject("snapshot"));
                }

                // Auto-Sync on startup: if a newer cloud snapshot exists from another PC, stage it automatically
                if (allowAutoPull
                        && authStore.autoSyncEnabled()
                        && authStore.hasCloudSync()
                        && snapshot.exists()
                        && !snapshot.sha256().isBlank()
                        && !snapshot.sha256().equalsIgnoreCase(authStore.lastSyncedSha256())
                        && !hasStagedRestore) {
                    LOGGER.info("Auto-Sync detected newer cloud snapshot ({}); staging restore...",
                            snapshot.sha256().substring(0, Math.min(12, snapshot.sha256().length())));
                    restoreSnapshotAsync();
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Could not refresh cloud status: {}", e.getMessage());
        }
    }

    /**
     * Triggered when user closes settings after modifying config: if Auto-Sync is enabled
     * and the user has an active paid plan, silently syncs the updated mods/configs in the background.
     */
    public void triggerAutoUploadIfEnabled() {
        if (!authStore.isLoggedIn() || !authStore.hasCloudSync() || !authStore.autoSyncEnabled()) {
            return;
        }
        if (hasStagedRestore || busy.get()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAutoUploadMs < AUTO_UPLOAD_COOLDOWN_MS) {
            return;
        }
        lastAutoUploadMs = now;
        uploadSnapshotAsync();
    }

    // -------------------------------------------------------------------------
    // Upload Snapshot (Chunked, Signed, Mod-Attested, Paid-Gated)
    // -------------------------------------------------------------------------

    public CompletableFuture<Boolean> uploadSnapshotAsync() {
        if (!authStore.isLoggedIn()) {
            ToastManager.push("Sign in first", ToastManager.Kind.WARNING);
            return CompletableFuture.completedFuture(false);
        }
        if (!authStore.hasCloudSync()) {
            statusMessage = "Cloud Sync requires a paid plan. Upgrade on Dashboard.";
            ToastManager.push("Upgrade on Dashboard to use Cloud Sync", ToastManager.Kind.WARNING);
            return CompletableFuture.completedFuture(false);
        }
        if (!busy.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(false);
        }
        progress = 0.02f;
        statusMessage = "Requesting secure sync challenge...";

        return CompletableFuture.supplyAsync(() -> {
            Path tempConfigsZip = pixlyConfigDir.resolve("cloud-configs-temp.zip");
            try {
                boolean incMods = authStore.includeMods();
                boolean incConfigs = authStore.includeConfigs();
                boolean incOptions = authStore.includeOptions();
                if (!incMods && !incConfigs && !incOptions) {
                    statusMessage = "Select at least one item (Mods or Configs) to sync.";
                    return false;
                }

                String token = authStore.token();
                URI challengeUri = URI.create(serverUrl() + "/api/mod/sync/challenge");
                HttpRequest.Builder chReq = HttpRequest.newBuilder(challengeUri)
                        .header("Authorization", "Bearer " + token)
                        .timeout(Duration.ofSeconds(15))
                        .POST(HttpRequest.BodyPublishers.noBody());
                CloudSyncSigner.applySignedHeaders(chReq, "POST", challengeUri, EMPTY_SHA256, mcVersion, "", "");
                HttpResponse<String> chResp = http.send(chReq.build(), HttpResponse.BodyHandlers.ofString());
                if (handleAuthOrBillingError(chResp.statusCode(), chResp.body())) {
                    return false;
                }
                if (chResp.statusCode() < 200 || chResp.statusCode() >= 300) {
                    statusMessage = "Challenge failed: " + extractError(chResp.body(), "HTTP " + chResp.statusCode());
                    ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
                    return false;
                }

                JsonObject chJson = JsonParser.parseString(chResp.body()).getAsJsonObject();
                String challengeId = getStr(chJson, "challengeId");
                String nonce = getStr(chJson, "nonce");
                String mojangServerId = getStr(chJson, "mojangServerId");

                progress = 0.06f;
                statusMessage = "Hashing mods & packing configs...";

                List<CloudSnapshotPacker.LocalModEntry> localMods = incMods
                        ? CloudSnapshotPacker.scanLocalMods(gameDir, nonce)
                        : List.of();
                java.util.Map<String, CloudSnapshotPacker.LocalModEntry> modsBySha = new java.util.LinkedHashMap<>();
                for (CloudSnapshotPacker.LocalModEntry m : localMods) {
                    modsBySha.putIfAbsent(m.sha256().toLowerCase(Locale.ROOT), m);
                }

                CloudSnapshotPacker.PackResult packedCfg = CloudSnapshotPacker.packConfigsOnly(
                        gameDir, tempConfigsZip, mcVersion, CloudSyncSigner.resolveModVersion(),
                        incConfigs, incOptions
                );

                MojangAttestation mojang = attemptMojangAttestation(mojangServerId);

                progress = 0.14f;
                statusMessage = "Checking global hash store (" + localMods.size() + " mods)...";

                JsonObject planBody = new JsonObject();
                planBody.addProperty("challengeId", challengeId);
                planBody.addProperty("nonce", nonce);
                planBody.addProperty("deviceName", resolveDeviceName());
                planBody.addProperty("includesMods", incMods);
                planBody.addProperty("includesConfigs", incConfigs);
                planBody.addProperty("includesOptions", incOptions);
                if (!mojang.username.isBlank()) {
                    planBody.addProperty("mojangUsername", mojang.username);
                }
                JsonArray modsArr = new JsonArray();
                for (CloudSnapshotPacker.LocalModEntry m : localMods) {
                    JsonObject mo = new JsonObject();
                    mo.addProperty("fileName", m.fileName());
                    mo.addProperty("sha256", m.sha256());
                    mo.addProperty("size", m.size());
                    mo.addProperty("pop", m.pop());
                    modsArr.add(mo);
                }
                planBody.add("mods", modsArr);
                planBody.addProperty("configsSha256", packedCfg.sha256());
                planBody.addProperty("configsSize", packedCfg.totalBytes());

                byte[] planBytes = GSON.toJson(planBody).getBytes(StandardCharsets.UTF_8);
                URI planUri = URI.create(serverUrl() + "/api/mod/sync/v2/plan");
                HttpRequest.Builder planReq = HttpRequest.newBuilder(planUri)
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(30))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(planBytes));
                CloudSyncSigner.applySignedHeaders(
                        planReq, "POST", planUri, CloudSyncSigner.sha256(planBytes), mcVersion, challengeId, nonce
                );

                HttpResponse<String> planResp = http.send(planReq.build(), HttpResponse.BodyHandlers.ofString());
                if (handleAuthOrBillingError(planResp.statusCode(), planResp.body())) {
                    return false;
                }
                if (planResp.statusCode() < 200 || planResp.statusCode() >= 300) {
                    statusMessage = "Sync plan rejected: " + extractError(planResp.body(), "HTTP " + planResp.statusCode());
                    ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
                    return false;
                }

                JsonObject planJson = JsonParser.parseString(planResp.body()).getAsJsonObject();
                String uploadId = getStr(planJson, "uploadId");
                int chunkSize = planJson.has("chunkSize") ? planJson.get("chunkSize").getAsInt() : (768 * 1024);
                boolean needConfigs = planJson.has("needConfigsUpload") && planJson.get("needConfigsUpload").getAsBoolean();
                int dedupedCount = planJson.has("deduplicatedModCount") ? planJson.get("deduplicatedModCount").getAsInt() : 0;

                List<String> missingHashes = new java.util.ArrayList<>();
                if (planJson.has("missingModBlobs") && planJson.get("missingModBlobs").isJsonArray()) {
                    for (JsonElement el : planJson.getAsJsonArray("missingModBlobs")) {
                        missingHashes.add(el.getAsString().toLowerCase(Locale.ROOT));
                    }
                }

                long totalBytesToUpload = (needConfigs ? packedCfg.totalBytes() : 0L);
                for (String sha : missingHashes) {
                    CloudSnapshotPacker.LocalModEntry m = modsBySha.get(sha);
                    if (m != null) totalBytesToUpload += m.size();
                }
                long uploadedSoFar = 0L;

                // Upload only missing mod JARs to the global store
                for (int mi = 0; mi < missingHashes.size(); mi++) {
                    String sha = missingHashes.get(mi);
                    CloudSnapshotPacker.LocalModEntry mod = modsBySha.get(sha);
                    if (mod == null) {
                        throw new IOException("Missing local mod for hash " + sha);
                    }
                    int totalChunks = (int) Math.max(1L, (mod.size() + chunkSize - 1L) / chunkSize);
                    try (RandomAccessFile raf = new RandomAccessFile(mod.path().toFile(), "r")) {
                        for (int idx = 0; idx < totalChunks; idx++) {
                            long offset = (long) idx * chunkSize;
                            int len = (int) Math.min(chunkSize, mod.size() - offset);
                            byte[] chunk = new byte[len];
                            raf.seek(offset);
                            raf.readFully(chunk);

                            String chunkSha = CloudSyncSigner.sha256(chunk);
                            URI chunkUri = URI.create(serverUrl() + "/api/mod/sync/v2/blob/" + uploadId
                                    + "/" + sha + "/chunk/" + idx + "?total=" + totalChunks);
                            HttpRequest.Builder chunkReq = HttpRequest.newBuilder(chunkUri)
                                    .header("Authorization", "Bearer " + token)
                                    .header("Content-Type", "application/octet-stream")
                                    .timeout(Duration.ofSeconds(30))
                                    .PUT(HttpRequest.BodyPublishers.ofByteArray(chunk));
                            CloudSyncSigner.applySignedHeaders(
                                    chunkReq, "PUT", chunkUri, chunkSha, mcVersion, uploadId + ":" + sha, String.valueOf(idx)
                            );
                            HttpResponse<String> chunkResp = http.send(chunkReq.build(), HttpResponse.BodyHandlers.ofString());
                            if (chunkResp.statusCode() < 200 || chunkResp.statusCode() >= 300) {
                                statusMessage = "Failed uploading " + mod.fileName() + ": "
                                        + extractError(chunkResp.body(), "HTTP " + chunkResp.statusCode());
                                ToastManager.push("Cloud upload failed", ToastManager.Kind.ERROR);
                                return false;
                            }
                            uploadedSoFar += len;
                            float frac = totalBytesToUpload > 0 ? Math.min(1f, (float) uploadedSoFar / totalBytesToUpload) : 1f;
                            progress = 0.16f + frac * 0.74f;
                            statusMessage = String.format(
                                    Locale.ROOT,
                                    "Uploading new mod %d/%d (%d deduped) %s / %s...",
                                    mi + 1, missingHashes.size(), dedupedCount,
                                    formatBytes(uploadedSoFar), formatBytes(totalBytesToUpload)
                            );
                        }
                    }
                }

                // Upload per-user configs archive only if changed
                if (needConfigs && packedCfg.totalBytes() > 0) {
                    int totalChunks = (int) Math.max(1L, (packedCfg.totalBytes() + chunkSize - 1L) / chunkSize);
                    try (RandomAccessFile raf = new RandomAccessFile(tempConfigsZip.toFile(), "r")) {
                        for (int idx = 0; idx < totalChunks; idx++) {
                            long offset = (long) idx * chunkSize;
                            int len = (int) Math.min(chunkSize, packedCfg.totalBytes() - offset);
                            byte[] chunk = new byte[len];
                            raf.seek(offset);
                            raf.readFully(chunk);

                            String chunkSha = CloudSyncSigner.sha256(chunk);
                            URI chunkUri = URI.create(serverUrl() + "/api/mod/sync/v2/configs/" + uploadId
                                    + "/chunk/" + idx + "?total=" + totalChunks);
                            HttpRequest.Builder chunkReq = HttpRequest.newBuilder(chunkUri)
                                    .header("Authorization", "Bearer " + token)
                                    .header("Content-Type", "application/octet-stream")
                                    .timeout(Duration.ofSeconds(30))
                                    .PUT(HttpRequest.BodyPublishers.ofByteArray(chunk));
                            CloudSyncSigner.applySignedHeaders(
                                    chunkReq, "PUT", chunkUri, chunkSha, mcVersion, uploadId + ":configs", String.valueOf(idx)
                            );
                            HttpResponse<String> chunkResp = http.send(chunkReq.build(), HttpResponse.BodyHandlers.ofString());
                            if (chunkResp.statusCode() < 200 || chunkResp.statusCode() >= 300) {
                                statusMessage = "Configs upload failed: "
                                        + extractError(chunkResp.body(), "HTTP " + chunkResp.statusCode());
                                ToastManager.push("Cloud upload failed", ToastManager.Kind.ERROR);
                                return false;
                            }
                            uploadedSoFar += len;
                            float frac = totalBytesToUpload > 0 ? Math.min(1f, (float) uploadedSoFar / totalBytesToUpload) : 1f;
                            progress = 0.16f + frac * 0.74f;
                            statusMessage = "Uploading configs (" + formatBytes(packedCfg.totalBytes()) + ")...";
                        }
                    }
                }

                progress = 0.94f;
                statusMessage = "Committing snapshot...";

                URI commitUri = URI.create(serverUrl() + "/api/mod/sync/v2/commit/" + uploadId);
                HttpRequest.Builder commitReq = HttpRequest.newBuilder(commitUri)
                        .header("Authorization", "Bearer " + token)
                        .timeout(Duration.ofSeconds(60))
                        .POST(HttpRequest.BodyPublishers.noBody());
                CloudSyncSigner.applySignedHeaders(
                        commitReq, "POST", commitUri, EMPTY_SHA256, mcVersion, uploadId, "commit"
                );
                HttpResponse<String> commitResp = http.send(commitReq.build(), HttpResponse.BodyHandlers.ofString());
                if (handleAuthOrBillingError(commitResp.statusCode(), commitResp.body())) {
                    return false;
                }
                if (commitResp.statusCode() < 200 || commitResp.statusCode() >= 300) {
                    statusMessage = "Commit failed: " + extractError(commitResp.body(), "HTTP " + commitResp.statusCode());
                    ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
                    return false;
                }

                JsonObject compJson = JsonParser.parseString(commitResp.body()).getAsJsonObject();
                if (compJson.has("snapshot") && compJson.get("snapshot").isJsonObject()) {
                    snapshot = SnapshotMeta.fromJson(compJson.getAsJsonObject("snapshot"));
                    authStore.setLastSyncedSha256(snapshot.sha256());
                }
                int uploadedMods = compJson.has("uploadedMods") ? compJson.get("uploadedMods").getAsInt() : missingHashes.size();
                int dedupedMods = compJson.has("deduplicatedMods") ? compJson.get("deduplicatedMods").getAsInt() : dedupedCount;
                progress = 1.0f;
                statusMessage = "Synced " + localMods.size() + " mod(s) (" + dedupedMods + " deduped, "
                        + uploadedMods + " new) & " + packedCfg.configCount() + " config(s)";
                ToastManager.push("Cloud snapshot synced!", ToastManager.Kind.SUCCESS);
                return true;
            } catch (Exception e) {
                LOGGER.warn("Cloud upload failed", e);
                statusMessage = "Upload failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                ToastManager.push("Cloud upload failed", ToastManager.Kind.ERROR);
                return false;
            } finally {
                try {
                    Files.deleteIfExists(tempConfigsZip);
                } catch (IOException ignored) {
                }
                busy.set(false);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Download & Stage Snapshot Restore (Incremental CAS v2 + Legacy Fallback)
    // -------------------------------------------------------------------------

    public CompletableFuture<Boolean> restoreSnapshotAsync() {
        if (!authStore.isLoggedIn()) {
            ToastManager.push("Sign in first", ToastManager.Kind.WARNING);
            return CompletableFuture.completedFuture(false);
        }
        if (!authStore.hasCloudSync()) {
            statusMessage = "Cloud Sync requires a paid plan. Upgrade on Dashboard.";
            ToastManager.push("Upgrade on Dashboard to use Cloud Sync", ToastManager.Kind.WARNING);
            return CompletableFuture.completedFuture(false);
        }
        if (!busy.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(false);
        }
        progress = 0.04f;
        statusMessage = "Fetching cloud snapshot manifest...";

        return CompletableFuture.supplyAsync(() -> {
            Path tempZip = pixlyConfigDir.resolve("cloud-download-temp.zip");
            try {
                String token = authStore.token();
                URI manifestUri = URI.create(serverUrl() + "/api/mod/sync/v2/manifest");
                HttpRequest.Builder mReq = HttpRequest.newBuilder(manifestUri)
                        .header("Authorization", "Bearer " + token)
                        .timeout(Duration.ofSeconds(20))
                        .GET();
                CloudSyncSigner.applySignedHeaders(mReq, "GET", manifestUri, EMPTY_SHA256, mcVersion, "", "");
                HttpResponse<String> mResp = http.send(mReq.build(), HttpResponse.BodyHandlers.ofString());
                if (handleAuthOrBillingError(mResp.statusCode(), mResp.body())) {
                    return false;
                }
                if (mResp.statusCode() < 200 || mResp.statusCode() >= 300) {
                    statusMessage = "Manifest failed: " + extractError(mResp.body(), "HTTP " + mResp.statusCode());
                    ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
                    return false;
                }

                JsonObject manifest = JsonParser.parseString(mResp.body()).getAsJsonObject();
                String format = getStr(manifest, "format");
                if (!"cas_v2".equals(format)) {
                    return restoreLegacyZip(token, tempZip);
                }

                String snapshotSha = getStr(manifest, "sha256");
                boolean manifestMods = !manifest.has("includesMods") || manifest.get("includesMods").getAsBoolean();
                boolean manifestConfigs = !manifest.has("includesConfigs") || manifest.get("includesConfigs").getAsBoolean();
                boolean manifestOptions = manifest.has("includesOptions") && manifest.get("includesOptions").getAsBoolean();

                boolean restoreMods = authStore.includeMods() && manifestMods;
                boolean restoreConfigs = authStore.includeConfigs() && manifestConfigs;
                boolean restoreOptions = authStore.includeOptions() && manifestOptions;

                CloudSnapshotPacker.deleteRecursive(stagingDir);
                Files.createDirectories(stagingDir);

                int modCount = 0;
                int reusedLocalMods = 0;
                int downloadedMods = 0;

                if (restoreMods && manifest.has("mods") && manifest.get("mods").isJsonArray()) {
                    JsonArray modsArr = manifest.getAsJsonArray("mods");
                    java.util.Map<String, Path> localBySha = CloudSnapshotPacker.indexLocalModsBySha256(gameDir);
                    Path stagedModsDir = stagingDir.resolve("mods");
                    Files.createDirectories(stagedModsDir);

                    int totalMods = modsArr.size();
                    for (int i = 0; i < totalMods; i++) {
                        JsonObject mo = modsArr.get(i).getAsJsonObject();
                        String fileName = getStr(mo, "fileName");
                        String expectedSha = getStr(mo, "sha256").toLowerCase(Locale.ROOT);
                        if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\")
                                || fileName.contains("..") || !fileName.toLowerCase(Locale.ROOT).endsWith(".jar")
                                || CloudSnapshotPacker.isPixlyManagedJar(fileName)) {
                            throw new IOException("Disallowed mod filename in manifest: " + fileName);
                        }

                        Path dest = stagedModsDir.resolve(fileName).normalize();
                        if (!dest.startsWith(stagedModsDir)) {
                            throw new IOException("Path traversal in mod filename: " + fileName);
                        }

                        Path existingLocal = localBySha.get(expectedSha);
                        if (existingLocal != null && Files.isRegularFile(existingLocal)) {
                            Files.copy(existingLocal, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            reusedLocalMods++;
                        } else {
                            statusMessage = "Downloading mod " + (i + 1) + "/" + totalMods + ": " + fileName;
                            URI blobUri = URI.create(serverUrl() + "/api/mod/sync/v2/blob/" + expectedSha);
                            HttpRequest.Builder bReq = HttpRequest.newBuilder(blobUri)
                                    .header("Authorization", "Bearer " + token)
                                    .timeout(Duration.ofSeconds(60))
                                    .GET();
                            CloudSyncSigner.applySignedHeaders(bReq, "GET", blobUri, EMPTY_SHA256, mcVersion, "", "");
                            HttpResponse<InputStream> bResp = http.send(bReq.build(), HttpResponse.BodyHandlers.ofInputStream());
                            if (bResp.statusCode() < 200 || bResp.statusCode() >= 300) {
                                String errBody;
                                try (InputStream is = bResp.body()) {
                                    errBody = new String(is.readNBytes(2048), StandardCharsets.UTF_8);
                                }
                                throw new IOException("Failed downloading " + fileName + ": "
                                        + extractError(errBody, "HTTP " + bResp.statusCode()));
                            }
                            try (InputStream is = bResp.body();
                                 OutputStream os = new BufferedOutputStream(Files.newOutputStream(dest))) {
                                is.transferTo(os);
                            }
                            String actualSha = CloudSyncSigner.sha256(dest);
                            if (!actualSha.equalsIgnoreCase(expectedSha)) {
                                CloudSnapshotPacker.deleteRecursive(stagingDir);
                                throw new IOException("SHA-256 verification failed for " + fileName);
                            }
                            downloadedMods++;
                        }
                        modCount++;
                        progress = 0.08f + ((i + 1f) / Math.max(1, totalMods)) * 0.68f;
                    }
                }

                int configCount = 0;
                boolean stagedOptions = false;
                String cfgSha = getStr(manifest, "configsArchiveSha256");
                if ((restoreConfigs || restoreOptions) && !cfgSha.isBlank()) {
                    progress = 0.78f;
                    statusMessage = "Downloading & verifying configs...";
                    URI cfgUri = URI.create(serverUrl() + "/api/mod/sync/v2/configs");
                    HttpRequest.Builder cReq = HttpRequest.newBuilder(cfgUri)
                            .header("Authorization", "Bearer " + token)
                            .timeout(Duration.ofSeconds(60))
                            .GET();
                    CloudSyncSigner.applySignedHeaders(cReq, "GET", cfgUri, EMPTY_SHA256, mcVersion, "", "");
                    HttpResponse<InputStream> cResp = http.send(cReq.build(), HttpResponse.BodyHandlers.ofInputStream());
                    if (cResp.statusCode() < 200 || cResp.statusCode() >= 300) {
                        String errBody;
                        try (InputStream is = cResp.body()) {
                            errBody = new String(is.readNBytes(2048), StandardCharsets.UTF_8);
                        }
                        throw new IOException("Configs download failed: "
                                + extractError(errBody, "HTTP " + cResp.statusCode()));
                    }
                    Files.createDirectories(tempZip.getParent());
                    try (InputStream is = cResp.body();
                         OutputStream os = new BufferedOutputStream(Files.newOutputStream(tempZip))) {
                        is.transferTo(os);
                    }
                    CloudSnapshotPacker.StageResult cfgStaged = CloudSnapshotPacker.unpackConfigsIntoStage(
                            tempZip, cfgSha, stagingDir, restoreConfigs, restoreOptions
                    );
                    configCount = cfgStaged.configCount();
                    stagedOptions = cfgStaged.includesOptions();
                }

                CloudSnapshotPacker.writeRestorePlan(
                        stagingDir, restoreMods, restoreConfigs, restoreOptions && stagedOptions, modCount, configCount
                );

                if (!snapshotSha.isBlank()) {
                    authStore.setLastSyncedSha256(snapshotSha);
                }
                hasStagedRestore = true;
                stagedSummary = modCount + " mod(s) (" + reusedLocalMods + " local, " + downloadedMods
                        + " fetched), " + configCount + " config(s) staged — restart to apply";
                progress = 1.0f;
                statusMessage = "Snapshot staged! Restart Minecraft to apply.";
                ToastManager.push("Snapshot ready! Restart Minecraft to apply.", ToastManager.Kind.SUCCESS, 4.0);
                return true;
            } catch (Exception e) {
                LOGGER.warn("Cloud restore failed", e);
                statusMessage = "Restore failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                ToastManager.push("Cloud restore failed", ToastManager.Kind.ERROR);
                return false;
            } finally {
                try {
                    Files.deleteIfExists(tempZip);
                } catch (IOException ignored) {
                }
                busy.set(false);
            }
        });
    }

    private boolean restoreLegacyZip(String token, Path tempZip) throws Exception {
        URI uri = URI.create(serverUrl() + "/api/mod/sync/download");
        HttpRequest.Builder req = HttpRequest.newBuilder(uri)
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(120))
                .GET();
        CloudSyncSigner.applySignedHeaders(req, "GET", uri, EMPTY_SHA256, mcVersion, "", "");

        HttpResponse<InputStream> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            String errBody;
            try (InputStream is = resp.body()) {
                errBody = new String(is.readNBytes(2048), StandardCharsets.UTF_8);
            }
            if (handleAuthOrBillingError(resp.statusCode(), errBody)) {
                return false;
            }
            statusMessage = "Download failed: " + extractError(errBody, "HTTP " + resp.statusCode());
            ToastManager.push(statusMessage, ToastManager.Kind.ERROR);
            return false;
        }

        String expectedSha = resp.headers().firstValue("X-Pixly-Snapshot-SHA256").orElse("");
        long expectedLen = resp.headers().firstValueAsLong("Content-Length").orElse(snapshot.sizeBytes());

        Files.createDirectories(tempZip.getParent());
        long downloaded = 0;
        try (InputStream is = resp.body();
             OutputStream os = new BufferedOutputStream(Files.newOutputStream(tempZip))) {
            byte[] buf = new byte[65536];
            int read;
            while ((read = is.read(buf)) != -1) {
                os.write(buf, 0, read);
                downloaded += read;
                if (expectedLen > 0) {
                    float frac = Math.min(1f, (float) downloaded / expectedLen);
                    progress = 0.05f + frac * 0.70f;
                    statusMessage = String.format(
                            Locale.ROOT,
                            "Downloading %d%% (%s / %s)...",
                            Math.round(frac * 100f),
                            formatBytes(downloaded),
                            formatBytes(expectedLen)
                    );
                }
            }
        }

        progress = 0.80f;
        statusMessage = "Verifying checksums & staging files...";

        CloudSnapshotPacker.StageResult staged = CloudSnapshotPacker.unpackAndVerifySnapshot(
                tempZip,
                expectedSha,
                stagingDir,
                authStore.includeMods(),
                authStore.includeConfigs(),
                authStore.includeOptions()
        );

        if (!expectedSha.isBlank()) {
            authStore.setLastSyncedSha256(expectedSha);
        }
        hasStagedRestore = true;
        stagedSummary = staged.modCount() + " mod(s), " + staged.configCount()
                + " config file(s) staged — restart to apply";
        progress = 1.0f;
        statusMessage = "Snapshot staged! Restart Minecraft to apply.";
        ToastManager.push("Snapshot ready! Restart Minecraft to apply.", ToastManager.Kind.SUCCESS, 4.0);
        return true;
    }

    public CompletableFuture<Boolean> deleteSnapshotAsync() {
        if (!authStore.isLoggedIn() || !busy.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(false);
        }
        statusMessage = "Deleting cloud snapshot...";
        return CompletableFuture.supplyAsync(() -> {
            try {
                URI uri = URI.create(serverUrl() + "/api/mod/sync/snapshot");
                HttpRequest.Builder req = HttpRequest.newBuilder(uri)
                        .header("Authorization", "Bearer " + authStore.token())
                        .timeout(Duration.ofSeconds(15))
                        .DELETE();
                CloudSyncSigner.applySignedHeaders(req, "DELETE", uri, EMPTY_SHA256, mcVersion, "", "");
                HttpResponse<String> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    snapshot = SnapshotMeta.EMPTY;
                    statusMessage = "Cloud snapshot deleted.";
                    ToastManager.push("Deleted cloud snapshot", ToastManager.Kind.INFO);
                    return true;
                }
                statusMessage = "Delete failed: " + extractError(resp.body(), "HTTP " + resp.statusCode());
                return false;
            } catch (Exception e) {
                statusMessage = "Delete error: " + e.getMessage();
                return false;
            } finally {
                busy.set(false);
            }
        });
    }

    private boolean handleAuthOrBillingError(int statusCode, String body) {
        if (statusCode == 401) {
            authStore.clearSession();
            statusMessage = "Session expired or revoked. Please sign in again.";
            ToastManager.push("Session expired — please sign in again", ToastManager.Kind.ERROR);
            return true;
        }
        if (statusCode == 402) {
            authStore.setEntitlement("free", false);
            statusMessage = "Paid Cloud Sync plan required. Upgrade on pixly.noemt.dev/dashboard";
            ToastManager.push("Paid plan required — upgrade on Dashboard", ToastManager.Kind.WARNING, 4.0);
            return true;
        }
        return false;
    }

    public void spawnShutdownApplierIfNeeded() {
        Path planFile = stagingDir.resolve("restore-plan.properties");
        if (!Files.isRegularFile(planFile)) {
            return;
        }
        if (!applierSpawned.compareAndSet(false, true)) {
            return;
        }
        try {
            String javaBin = ProcessHandle.current().info().command().orElse("");
            if (javaBin.isBlank()) {
                Path binDir = Path.of(System.getProperty("java.home"), "bin");
                Path javaw = binDir.resolve("javaw.exe");
                Path javaExe = binDir.resolve("java.exe");
                Path javaUnix = binDir.resolve("java");
                if (Files.isRegularFile(javaw)) javaBin = javaw.toString();
                else if (Files.isRegularFile(javaExe)) javaBin = javaExe.toString();
                else javaBin = javaUnix.toString();
            }

            Path jarPath = CloudSyncSigner.resolveCurrentJarPath();
            String classpath = jarPath != null
                    ? jarPath.toAbsolutePath().toString()
                    : System.getProperty("java.class.path", "");

            long pid = ProcessHandle.current().pid();
            ProcessBuilder pb = new ProcessBuilder(
                    javaBin,
                    "-cp", classpath,
                    CloudSyncApplier.class.getName(),
                    String.valueOf(pid),
                    gameDir.toAbsolutePath().toString(),
                    pixlyConfigDir.toAbsolutePath().toString()
            );
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            pb.start();
            LOGGER.info("Spawned detached CloudSyncApplier (waiting for PID {})", pid);
        } catch (Exception e) {
            LOGGER.warn("Could not spawn detached CloudSyncApplier; preLaunch fallback will apply on next start.", e);
        }
    }

    public void quitMinecraftToApply() {
        spawnShutdownApplierIfNeeded();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(mc::stop);
    }

    public static void openBrowserUrl(String url) {
        if (url == null || !url.startsWith("https://")) {
            return;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("win")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (Exception e) {
            LOGGER.warn("Failed opening browser URL {}", url, e);
        }
    }

    private MojangAttestation attemptMojangAttestation(String mojangServerId) {
        if (mojangServerId == null || mojangServerId.isBlank()) {
            return new MojangAttestation("", false);
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getUser() == null || mc.services() == null || mc.services().sessionService() == null) {
                return new MojangAttestation("", false);
            }
            User user = mc.getUser();
            String username = user.getName();
            UUID uuid = user.getProfileId();
            String accessToken = user.getAccessToken();
            if (username == null || username.isBlank() || uuid == null || accessToken == null || accessToken.isBlank()) {
                return new MojangAttestation(username == null ? "" : username, false);
            }
            mc.services().sessionService().joinServer(uuid, accessToken, mojangServerId);
            return new MojangAttestation(username, true);
        } catch (Throwable t) {
            LOGGER.debug("Mojang session attestation skipped: {}", t.getMessage());
            return new MojangAttestation("", false);
        }
    }

    private static String resolveDeviceName() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank()) {
                return host.length() > 48 ? host.substring(0, 48) : host;
            }
        } catch (Exception ignored) {
        }
        return System.getProperty("os.name", "Minecraft Client");
    }

    private static String extractError(String body, String fallback) {
        try {
            JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
            if (obj.has("error") && obj.get("error").isJsonPrimitive()) {
                return obj.get("error").getAsString();
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static String getStr(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : "";
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private record MojangAttestation(String username, boolean joined) {
    }

    public record SnapshotMeta(
            boolean exists,
            String sha256,
            long sizeBytes,
            int modCount,
            int configCount,
            String mcVersion,
            String modVersion,
            String deviceName,
            boolean includesMods,
            boolean includesConfigs,
            boolean includesOptions,
            boolean mojangVerified,
            long updatedAt
    ) {
        public static final SnapshotMeta EMPTY = new SnapshotMeta(
                false, "", 0L, 0, 0, "", "", "", false, false, false, false, 0L
        );

        public static SnapshotMeta fromJson(JsonObject obj) {
            if (obj == null || !obj.has("exists") || !obj.get("exists").getAsBoolean()) {
                return EMPTY;
            }
            return new SnapshotMeta(
                    true,
                    getStr(obj, "sha256"),
                    obj.has("sizeBytes") ? obj.get("sizeBytes").getAsLong() : 0L,
                    obj.has("modCount") ? obj.get("modCount").getAsInt() : 0,
                    obj.has("configCount") ? obj.get("configCount").getAsInt() : 0,
                    getStr(obj, "mcVersion"),
                    getStr(obj, "modVersion"),
                    getStr(obj, "deviceName"),
                    !obj.has("includesMods") || obj.get("includesMods").getAsBoolean(),
                    !obj.has("includesConfigs") || obj.get("includesConfigs").getAsBoolean(),
                    obj.has("includesOptions") && obj.get("includesOptions").getAsBoolean(),
                    obj.has("mojangVerified") && obj.get("mojangVerified").getAsBoolean(),
                    obj.has("updatedAt") ? obj.get("updatedAt").getAsLong() : 0L
            );
        }
    }
}
