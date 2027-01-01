package dev.pixly.feature.sync;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Properties;

/**
 * Cryptographic request signer and binary attestation helper for Pixly Cloud Sync.
 * Matches the server's HMAC-SHA256 canonical signing format in {@code web/mod_service.py}.
 */
public final class CloudSyncSigner {
    public static final String DEFAULT_SERVER_URL = "https://pixly.noemt.dev";
    private static final String BUILD_PROPS_RESOURCE = "/pixly-sync-build.properties";
    private static final byte[] MASK_SALT = "px-mod-attest-v1".getBytes(StandardCharsets.UTF_8);

    private static volatile String cachedClientKey;
    private static volatile String cachedServerUrl;
    private static volatile String cachedModVersion;
    private static volatile String cachedJarSha256;

    private CloudSyncSigner() {
    }

    public static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buf = new byte[65536];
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

    public static String canonicalPayload(
            String method,
            String path,
            String challenge,
            String nonce,
            String timestamp,
            String contentSha256,
            String mcVersion,
            String modVersion,
            String jarSha256
    ) {
        return String.join("\n",
                method.toUpperCase(Locale.ROOT),
                path,
                challenge == null ? "" : challenge,
                nonce == null ? "" : nonce,
                timestamp,
                contentSha256 == null ? "" : contentSha256.toLowerCase(Locale.ROOT),
                mcVersion == null ? "" : mcVersion,
                modVersion == null ? "" : modVersion,
                jarSha256 == null ? "" : jarSha256.toLowerCase(Locale.ROOT)
        );
    }

    public static String computeSignature(
            String clientKey,
            String method,
            String path,
            String challenge,
            String nonce,
            String timestamp,
            String contentSha256,
            String mcVersion,
            String modVersion,
            String jarSha256
    ) {
        try {
            String canonical = canonicalPayload(
                    method, path, challenge, nonce, timestamp, contentSha256, mcVersion, modVersion, jarSha256
            );
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clientKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public static String unmaskKey(String maskedBase64) {
        if (maskedBase64 == null || maskedBase64.isBlank()) {
            return "";
        }
        try {
            byte[] raw = Base64.getDecoder().decode(maskedBase64.trim());
            byte[] out = new byte[raw.length];
            for (int i = 0; i < raw.length; i++) {
                out[i] = (byte) (raw[i] ^ MASK_SALT[i % MASK_SALT.length]);
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    public static String maskKey(String plainKey) {
        byte[] raw = plainKey.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[raw.length];
        for (int i = 0; i < raw.length; i++) {
            out[i] = (byte) (raw[i] ^ MASK_SALT[i % MASK_SALT.length]);
        }
        return Base64.getEncoder().encodeToString(out);
    }

    public static String resolveClientKey() {
        String override = System.getProperty("pixly.client.key");
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        if (cachedClientKey == null) {
            loadBuildProps();
        }
        return cachedClientKey == null ? "" : cachedClientKey;
    }

    public static String resolveServerUrl() {
        String override = System.getProperty("pixly.server.url");
        if (override != null && !override.isBlank()) {
            return override.trim().replaceAll("/+$", "");
        }
        if (cachedServerUrl == null) {
            loadBuildProps();
        }
        String url = (cachedServerUrl == null || cachedServerUrl.isBlank()) ? DEFAULT_SERVER_URL : cachedServerUrl;
        return url.replaceAll("/+$", "");
    }

    public static String resolveModVersion() {
        String loaded = System.getProperty("pixly.loaded.version");
        if (loaded != null && !loaded.isBlank()) {
            return loaded.trim();
        }
        if (cachedModVersion == null) {
            loadBuildProps();
        }
        return (cachedModVersion == null || cachedModVersion.isBlank()) ? "1.0.0" : cachedModVersion;
    }

    public static String resolveCurrentJarSha256() {
        if (cachedJarSha256 != null) {
            return cachedJarSha256;
        }
        String propHash = System.getProperty("pixly.loaded.sha256");
        if (propHash != null && propHash.length() == 64) {
            cachedJarSha256 = propHash.toLowerCase(Locale.ROOT);
            return cachedJarSha256;
        }
        Path jarPath = resolveCurrentJarPath();
        if (jarPath != null && Files.isRegularFile(jarPath)) {
            try {
                cachedJarSha256 = sha256(jarPath);
                return cachedJarSha256;
            } catch (IOException ignored) {
            }
        }
        cachedJarSha256 = "";
        return cachedJarSha256;
    }

    public static Path resolveCurrentJarPath() {
        String propPath = System.getProperty("pixly.loaded.jar");
        if (propPath != null && !propPath.isBlank()) {
            Path p = Path.of(propPath);
            if (Files.isRegularFile(p)) {
                return p;
            }
        }
        try {
            URL loc = CloudSyncSigner.class.getProtectionDomain().getCodeSource().getLocation();
            if (loc != null) {
                Path p = Path.of(loc.toURI());
                if (Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    return p;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static void applySignedHeaders(
            HttpRequest.Builder builder,
            String method,
            URI uri,
            String contentSha256,
            String mcVersion,
            String challenge,
            String nonce
    ) {
        String ts = String.valueOf(Instant.now().getEpochSecond());
        String modVer = resolveModVersion();
        String jarSha = resolveCurrentJarSha256();
        String key = resolveClientKey();
        String sig = computeSignature(
                key, method, uri.getRawPath(), challenge, nonce, ts, contentSha256, mcVersion, modVer, jarSha
        );

        builder.header("User-Agent", "pixly-mod/" + modVer);
        builder.header("X-Pixly-Client", "pixly-mod");
        builder.header("X-Pixly-Timestamp", ts);
        builder.header("X-Pixly-Mc-Version", mcVersion);
        builder.header("X-Pixly-Mod-Version", modVer);
        builder.header("X-Pixly-Jar-SHA256", jarSha);
        builder.header("X-Pixly-Content-SHA256", contentSha256);
        builder.header("X-Pixly-Signature", sig);
        if (challenge != null && !challenge.isBlank()) {
            builder.header("X-Pixly-Challenge", challenge);
        }
        if (nonce != null && !nonce.isBlank()) {
            builder.header("X-Pixly-Nonce", nonce);
        }
    }

    private static synchronized void loadBuildProps() {
        if (cachedClientKey != null) {
            return;
        }
        Properties props = new Properties();
        try (InputStream is = CloudSyncSigner.class.getResourceAsStream(BUILD_PROPS_RESOURCE)) {
            if (is != null) {
                props.load(is);
            }
        } catch (IOException ignored) {
        }
        cachedClientKey = unmaskKey(props.getProperty("client_key_masked", ""));
        cachedServerUrl = props.getProperty("server_url", DEFAULT_SERVER_URL);
        cachedModVersion = props.getProperty("mod_version", "1.0.0");
    }
}
