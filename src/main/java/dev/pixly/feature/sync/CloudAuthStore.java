package dev.pixly.feature.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

/**
 * Local credential, Clerk entitlement cache, and sync preference store for Pixly Cloud Sync.
 * Stored in {@code config/pixly/cloud-auth.json} and strictly excluded from all cloud snapshots.
 */
public final class CloudAuthStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path authFile;
    private String token = "";
    private String userId = "";
    private String username = "";
    private String globalName = "";
    private String email = "";
    private String avatar = "";
    private String plan = "free";
    private boolean hasCloudSync = false;
    private boolean includeMods = true;
    private boolean includeConfigs = true;
    private boolean includeOptions = false;
    private boolean autoSyncEnabled = false;
    private String lastSyncedSha256 = "";

    public CloudAuthStore(Path authFile) {
        this.authFile = authFile;
    }

    public synchronized void load() {
        if (!Files.isRegularFile(authFile)) {
            return;
        }
        try {
            JsonObject obj = JsonParser.parseString(Files.readString(authFile, StandardCharsets.UTF_8)).getAsJsonObject();
            token = getStr(obj, "token");
            userId = getStr(obj, "userId");
            if (userId.isBlank()) {
                userId = getStr(obj, "discordId");
            }
            username = getStr(obj, "username");
            globalName = getStr(obj, "globalName");
            email = getStr(obj, "email");
            avatar = getStr(obj, "avatar");
            plan = getStr(obj, "plan");
            if (plan.isBlank()) plan = "free";
            if (obj.has("hasCloudSync")) hasCloudSync = obj.get("hasCloudSync").getAsBoolean();
            if (obj.has("includeMods")) includeMods = obj.get("includeMods").getAsBoolean();
            if (obj.has("includeConfigs")) includeConfigs = obj.get("includeConfigs").getAsBoolean();
            if (obj.has("includeOptions")) includeOptions = obj.get("includeOptions").getAsBoolean();
            if (obj.has("autoSyncEnabled")) autoSyncEnabled = obj.get("autoSyncEnabled").getAsBoolean();
            lastSyncedSha256 = getStr(obj, "lastSyncedSha256");
        } catch (Exception ignored) {
        }
    }

    public synchronized void save() {
        try {
            Files.createDirectories(authFile.getParent());
            JsonObject obj = new JsonObject();
            obj.addProperty("token", token);
            obj.addProperty("userId", userId);
            obj.addProperty("username", username);
            obj.addProperty("globalName", globalName);
            obj.addProperty("email", email);
            obj.addProperty("avatar", avatar);
            obj.addProperty("plan", plan);
            obj.addProperty("hasCloudSync", hasCloudSync);
            obj.addProperty("includeMods", includeMods);
            obj.addProperty("includeConfigs", includeConfigs);
            obj.addProperty("includeOptions", includeOptions);
            obj.addProperty("autoSyncEnabled", autoSyncEnabled);
            obj.addProperty("lastSyncedSha256", lastSyncedSha256);

            Path tmp = authFile.resolveSibling(authFile.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(obj), StandardCharsets.UTF_8);
            try {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE
                );
                Files.setPosixFilePermissions(tmp, perms);
            } catch (UnsupportedOperationException | IOException ignored) {
            }
            Files.move(tmp, authFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    public synchronized void setSession(
            String token,
            String userId,
            String username,
            String globalName,
            String email,
            String avatar,
            String plan,
            boolean hasCloudSync
    ) {
        this.token = token == null ? "" : token;
        this.userId = userId == null ? "" : userId;
        this.username = username == null ? "" : username;
        this.globalName = (globalName == null || globalName.isBlank()) ? this.username : globalName;
        this.email = email == null ? "" : email;
        this.avatar = avatar == null ? "" : avatar;
        this.plan = (plan == null || plan.isBlank()) ? "free" : plan;
        this.hasCloudSync = hasCloudSync;
        save();
    }

    public synchronized void setEntitlement(String plan, boolean hasCloudSync) {
        this.plan = (plan == null || plan.isBlank()) ? "free" : plan;
        this.hasCloudSync = hasCloudSync;
        save();
    }

    public synchronized void clearSession() {
        this.token = "";
        this.userId = "";
        this.username = "";
        this.globalName = "";
        this.email = "";
        this.avatar = "";
        this.plan = "free";
        this.hasCloudSync = false;
        save();
    }

    public synchronized boolean isLoggedIn() {
        return !token.isBlank() && !userId.isBlank();
    }

    public synchronized String token() {
        return token;
    }

    public synchronized String userId() {
        return userId;
    }

    public synchronized String username() {
        return username;
    }

    public synchronized String globalName() {
        return globalName.isBlank() ? username : globalName;
    }

    public synchronized String email() {
        return email;
    }

    public synchronized String avatar() {
        return avatar;
    }

    public synchronized String plan() {
        return plan;
    }

    public synchronized boolean hasCloudSync() {
        return hasCloudSync;
    }

    public synchronized boolean includeMods() {
        return includeMods;
    }

    public synchronized void setIncludeMods(boolean includeMods) {
        this.includeMods = includeMods;
        save();
    }

    public synchronized boolean includeConfigs() {
        return includeConfigs;
    }

    public synchronized void setIncludeConfigs(boolean includeConfigs) {
        this.includeConfigs = includeConfigs;
        save();
    }

    public synchronized boolean includeOptions() {
        return includeOptions;
    }

    public synchronized void setIncludeOptions(boolean includeOptions) {
        this.includeOptions = includeOptions;
        save();
    }

    public synchronized boolean autoSyncEnabled() {
        return autoSyncEnabled;
    }

    public synchronized void setAutoSyncEnabled(boolean autoSyncEnabled) {
        this.autoSyncEnabled = autoSyncEnabled;
        save();
    }

    public synchronized String lastSyncedSha256() {
        return lastSyncedSha256;
    }

    public synchronized void setLastSyncedSha256(String sha256) {
        this.lastSyncedSha256 = sha256 == null ? "" : sha256;
        save();
    }

    private static String getStr(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : "";
    }
}
