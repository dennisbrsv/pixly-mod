package dev.pixly.feature.updater;

import java.nio.file.Path;

/**
 * Represents one jar file discovered in the Minecraft {@code mods/} folder.
 */
public final class ManagedModEntry {
    public enum MappingSource {
        MODRINTH_HASH("SHA-512"),
        MODRINTH_MAPPED("Mapped"),
        MANUAL("Manual"),
        UNMATCHED("Local");

        public final String label;

        MappingSource(String label) {
            this.label = label;
        }
    }

    public enum Status {
        PENDING("Pending"),
        UP_TO_DATE("Up to date"),
        UPDATE_AVAILABLE("Update"),
        DOWNLOADING("Downloading"),
        STAGED("Staged"),
        UNMATCHED("Unmatched"),
        ERROR("Error");

        public final String label;

        Status(String label) {
            this.label = label;
        }
    }

    public final String fileName;
    public final Path jarPath;
    public final String sha512;
    public final String modId;
    public final String displayName;
    public final String currentVersion;

    public MappingSource source = MappingSource.UNMATCHED;
    public Status status = Status.PENDING;
    public String projectId = "";
    public String projectSlug = "";
    public String latestVersion = "";
    public String downloadUrl = "";
    public String downloadFileName = "";
    public String downloadSha512 = "";
    public String versionType = "release";
    public boolean selected = true;
    public String errorMessage = "";

    public ManagedModEntry(
            String fileName,
            Path jarPath,
            String sha512,
            String modId,
            String displayName,
            String currentVersion
    ) {
        this.fileName = fileName;
        this.jarPath = jarPath;
        this.sha512 = sha512;
        this.modId = modId == null ? "" : modId;
        this.displayName = (displayName == null || displayName.isBlank()) ? fileName : displayName;
        this.currentVersion = (currentVersion == null || currentVersion.isBlank()) ? "?" : currentVersion;
    }

    public boolean canUpdate() {
        return status == Status.UPDATE_AVAILABLE && !downloadUrl.isBlank();
    }
}
