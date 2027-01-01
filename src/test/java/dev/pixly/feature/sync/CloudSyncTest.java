package dev.pixly.feature.sync;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class CloudSyncTest {
    private static void writeValidJar(Path dest, String content) throws IOException {
        Files.createDirectories(dest.getParent());
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(dest))) {
            zos.putNextEntry(new ZipEntry("fabric.mod.json"));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
    }

    @Test
    void signerMaskAndHmacAreDeterministic() {
        String key = "pixly-secret-key-123";
        String masked = CloudSyncSigner.maskKey(key);
        assertNotEquals(key, masked);
        assertEquals(key, CloudSyncSigner.unmaskKey(masked));

        String sig1 = CloudSyncSigner.computeSignature(
                key, "POST", "/api/mod/sync/upload/init", "ch1", "n1", "1700000000",
                "a".repeat(64), "26.4.1", "1.0.0+26.4.1", "b".repeat(64)
        );
        String sig2 = CloudSyncSigner.computeSignature(
                key, "post", "/api/mod/sync/upload/init", "ch1", "n1", "1700000000",
                "A".repeat(64), "26.4.1", "1.0.0+26.4.1", "B".repeat(64)
        );
        assertEquals(64, sig1.length());
        assertEquals(sig1, sig2);
    }

    @Test
    void packerExcludesSensitiveFilesAndAppliesCleanlyOnAnotherDevice(@TempDir Path tmp) throws Exception {
        // Device A setup
        Path deviceA = tmp.resolve("deviceA");
        Path modsA = deviceA.resolve("mods");
        Path cfgA = deviceA.resolve("config");
        Files.createDirectories(modsA);
        Files.createDirectories(cfgA.resolve("pixly/loader/cache"));
        Files.createDirectories(cfgA.resolve("skyhanni"));

        writeValidJar(modsA.resolve("sodium-0.6.jar"), "{\"id\":\"sodium\"}");
        writeValidJar(modsA.resolve("pixly-loader-1.0.0.jar"), "{\"id\":\"pixly-loader\"}");
        writeValidJar(modsA.resolve("pixly-1.0.0+26.4.1.jar"), "{\"id\":\"pixly\"}");
        Files.writeString(modsA.resolve("junk.jar"), "not a real zip");

        Files.writeString(cfgA.resolve("pixly/config.json"), "{\"theme\":\"LIGHT\"}");
        Files.writeString(cfgA.resolve("pixly/cloud-auth.json"), "{\"token\":\"TOP_SECRET\"}");
        Files.writeString(cfgA.resolve("pixly/loader/cache/cached.jar"), "cached");
        Files.writeString(cfgA.resolve("skyhanni/config.json"), "{\"garden\":true}");
        Files.writeString(cfgA.resolve("skyhanni/oauth_token.json"), "secret");

        Path archive = tmp.resolve("snapshot.zip");
        CloudSnapshotPacker.PackResult packed = CloudSnapshotPacker.packSnapshot(
                deviceA, archive, "26.4.1", "1.0.0+26.4.1", true, true, false
        );

        assertEquals(1, packed.modCount(), "Only non-Pixly valid jar should be packed");
        assertEquals(2, packed.configCount(), "Only non-sensitive config files should be packed");

        // Device B setup (has old mod + its own Discord login token + pixly-loader)
        Path deviceB = tmp.resolve("deviceB");
        Path modsB = deviceB.resolve("mods");
        Path cfgB = deviceB.resolve("config");
        Path pixlyCfgB = cfgB.resolve("pixly");
        Files.createDirectories(modsB);
        Files.createDirectories(pixlyCfgB);

        writeValidJar(modsB.resolve("old-mod-1.0.jar"), "{\"id\":\"old\"}");
        writeValidJar(modsB.resolve("pixly-loader-1.0.0.jar"), "{\"id\":\"pixly-loader\"}");
        Files.writeString(pixlyCfgB.resolve("cloud-auth.json"), "{\"token\":\"DEVICE_B_TOKEN\"}");

        Path stagingB = pixlyCfgB.resolve("sync-staged");
        CloudSnapshotPacker.StageResult staged = CloudSnapshotPacker.unpackAndVerifySnapshot(
                archive, packed.sha256(), stagingB, true, true, false
        );
        assertEquals(1, staged.modCount());
        assertEquals(2, staged.configCount());

        // Apply staged restore (as detached shutdown applier does)
        CloudSyncApplier.applyStagedRestore(deviceB, pixlyCfgB, pixlyCfgB.resolve("sync-applier.log"));

        assertTrue(Files.isRegularFile(modsB.resolve("sodium-0.6.jar")));
        assertTrue(Files.isRegularFile(modsB.resolve("pixly-loader-1.0.0.jar")), "Loader jar must stay untouched");
        assertFalse(Files.exists(modsB.resolve("old-mod-1.0.jar")), "Old mod replaced");
        assertTrue(Files.isRegularFile(deviceB.resolve(".pixly-sync-backup/mods/old-mod-1.0.jar")), "Old mod backed up");

        assertEquals("{\"theme\":\"LIGHT\"}", Files.readString(pixlyCfgB.resolve("config.json")));
        assertEquals("{\"garden\":true}", Files.readString(cfgB.resolve("skyhanni/config.json")));
        assertEquals("{\"token\":\"DEVICE_B_TOKEN\"}", Files.readString(pixlyCfgB.resolve("cloud-auth.json")),
                "Device B auth token must never be overwritten");
        assertFalse(Files.exists(stagingB), "Staging directory should be cleaned up");
    }

    @Test
    void unpackRejectsTamperedArchiveHash(@TempDir Path tmp) throws Exception {
        Path game = tmp.resolve("game");
        Files.createDirectories(game.resolve("config/pixly"));
        Files.writeString(game.resolve("config/pixly/config.json"), "{}");
        Path zip = tmp.resolve("snap.zip");
        CloudSnapshotPacker.packSnapshot(game, zip, "26.4.1", "1.0.0+26.4.1", false, true, false);

        assertThrows(IOException.class, () -> CloudSnapshotPacker.unpackAndVerifySnapshot(
                zip, "0".repeat(64), tmp.resolve("staged"), false, true, false
        ));
    }

    @Test
    void packerSkipsAutoDownloadedReposCachesAndLogs(@TempDir Path tmp) throws Exception {
        Path game = tmp.resolve("game");
        Files.createDirectories(game.resolve("config/firmament/repo/items"));
        Files.createDirectories(game.resolve("config/skyhanni/repo/constants"));
        Files.createDirectories(game.resolve("config/skyblocker/cache"));
        Files.createDirectories(game.resolve("config/skyblocker/backups"));

        Files.writeString(game.resolve("config/firmament/config.json"), "{\"ok\":true}");
        Files.writeString(game.resolve("config/firmament/repo/items/ASPECT_OF_THE_END.json"), "{}");
        Files.writeString(game.resolve("config/skyhanni/config.json"), "{\"ok\":true}");
        Files.writeString(game.resolve("config/skyhanni/repo/constants/garden.json"), "{}");
        Files.writeString(game.resolve("config/skyblocker/cache/skin.png"), "png");
        Files.writeString(game.resolve("config/skyblocker/backups/old.json"), "{}");
        Files.writeString(game.resolve("config/skyblocker/debug.log"), "log");

        Path zip = tmp.resolve("snap.zip");
        CloudSnapshotPacker.PackResult res = CloudSnapshotPacker.packSnapshot(
                game, zip, "26.3", "1.0.0+26.3", false, true, false
        );

        assertEquals(2, res.configCount(), "Should only pack real mod configs, skipping repo/cache/backups/logs");
    }

    @Test
    void casPopAndConfigsOnlyRoundTrip(@TempDir Path tmp) throws Exception {
        Path game = tmp.resolve("game");
        Files.createDirectories(game.resolve("mods"));
        Files.createDirectories(game.resolve("config/pixly"));
        writeValidJar(game.resolve("mods/sodium-0.6.jar"), "{\"id\":\"sodium\"}");
        Files.writeString(game.resolve("config/pixly/config.json"), "{\"theme\":\"DARK\"}");

        var mods = CloudSnapshotPacker.scanLocalMods(game, "test-nonce-123");
        assertEquals(1, mods.size());
        assertEquals(64, mods.get(0).sha256().length());
        assertEquals(64, mods.get(0).pop().length());
        assertNotEquals(mods.get(0).sha256(), mods.get(0).pop());

        var bySha = CloudSnapshotPacker.indexLocalModsBySha256(game);
        assertTrue(bySha.containsKey(mods.get(0).sha256()));

        Path cfgZip = tmp.resolve("configs.zip");
        CloudSnapshotPacker.PackResult cfgRes = CloudSnapshotPacker.packConfigsOnly(
                game, cfgZip, "26.3", "1.0.0+26.3", true, false
        );
        assertEquals(0, cfgRes.modCount());
        assertEquals(1, cfgRes.configCount());

        Path stage = tmp.resolve("staged");
        CloudSnapshotPacker.StageResult unpacked = CloudSnapshotPacker.unpackConfigsIntoStage(
                cfgZip, cfgRes.sha256(), stage, true, false
        );
        assertEquals(1, unpacked.configCount());
        assertEquals("{\"theme\":\"DARK\"}", Files.readString(stage.resolve("config/pixly/config.json")));
    }
}
