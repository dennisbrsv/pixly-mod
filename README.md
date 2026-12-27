# Pixly Mod

Modular Fabric client mod for Hypixel SkyBlock using **Stonecutter** (`26.2`, `26.3`, `26.4.1`), **Java 25**, and official Mojang names.

## Structure
- `src/` — Shared mod source (Stonecutter-preprocessed across `26.2`, `26.3`, `26.4.1`)
- `versions/` — Per-version Gradle properties & build outputs
- `loader/` — Lightweight `preLaunch` loader jar that keeps the mod up to date from GitHub Releases and applies staged Modrinth updates before mods lock

## Build
```bash
# Build main mod jars for all supported Minecraft versions
./gradlew chiseledBuild

# Build the loader jar
./gradlew :loader:build
```

## Notes
- Only PR-based changes are made against `main`.
- Auto-updating via Modrinth is **off by default** and configurable from the **Mods** tab in the config menu (`Right Shift` or `/pixly`).
