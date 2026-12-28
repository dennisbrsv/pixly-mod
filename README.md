# Pixly Mod

Modular Fabric client mod for Hypixel SkyBlock built with **Stonecutter** (`26.2`, `26.3`, `26.4.1`), **Java 25**, and official Mojang names.

## Modules
- `src/` — Shared mod source across `26.2`, `26.3`, and `26.4.1`:
  - **Modrinth Auto-Updater** (`dev.pixly.feature.updater`) — Off by default. Scans `mods/`, matches jars via SHA-512 hash (with `fabric.mod.json` metadata search fallback & manual mapping support), lets you select files in the **Mods** config tab, and stages SHA-512-verified updates for launch.
  - **Config UI** (`dev.pixly.ui.config`) — Flat Dark/Light interface using the standard Minecraft font (`Right Shift` or `/pixly`).
  - **Internal Parsing API** (`dev.pixly.parser`) — Reusable scoreboard, tablist/widgets, actionbar, entity/hologram, block, item, chat, and container readers for future features (not exposed as clutter overlays).
  - **HUD Editor** (`dev.pixly.ui.hud`) — Ready for future feature overlays (`Right Control` or `/pixly hud`).
- `loader/` — Standalone `pixly-loader` Fabric `preLaunch` jar that applies staged Modrinth updates and pulls the latest matching release from GitHub Releases automatically.

## Dependencies
- Fabric Loader `0.20.1+`
- Fabric API
- Hypixel Mod API (`1.0.3+build.1+mc26.1`)
- Placeholder API
- Mod Menu (optional)
- NEU Repo Parser (`compileOnly`, ready for item repo features)

## Build
```bash
# Build all Minecraft versions and the loader jar
./gradlew chiseledBuild :loader:build
```

## Contributing & Releases
All changes go through Pull Requests against `main`. GitHub Actions builds `26.2`, `26.3`, `26.4.1`, and `pixly-loader` on every PR, and automatically publishes a GitHub Release with all built jars (excluding `-sources.jar`) on every push to `main` and every `v*` tag (or manually via `workflow_dispatch`).
