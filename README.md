# Voxle 0.6.0 — Minecraft 26.2 (Fabric)

Client-side music player mod for **Minecraft 26.2 (Fabric)** with glowing 3D **Sky Lyrics**, built on a standalone Java 8 `core` module plus a thin `fabric-26.2` adapter.

## Modules

- `core/` — Audio engine & decoders (FLAC, MP3, M4A/AAC/ALAC, OGG via bundled JOrbis, WAV/AIFF/AU, ffmpeg/Windows fallback), library, lyrics/word-sync, online catalog/YouTube/Spotify/Discord integrations, procedural sky domes, 3D Sky Lyrics, and Java2D UI.
- `fabric-26.2/` — Fabric 26.2 client adapter using `RenderPipeline` / `GpuDevice` / `GpuTexture` (no raw `GL11` calls), Fabric API events, 19 keybindings, Bed Wars mode detection, `GuiGraphicsExtractor` screens, and 3 client mixins.

## Toolchain

| Component | Version |
|---|---|
| Minecraft | `26.2` (unobfuscated) |
| Loader | Fabric Loader `0.20.1` (`>=0.19.3`) |
| Fabric API | `0.161.2+26.2` |
| Fabric Loom | `1.20.2` |
| Gradle | `9.9.4` |
| Java | `25` (`core` targets Java 8 bytecode) |

## New in 0.6.0 (26.2)

- **Fabric 26.2 adapter (`fabric-26.2/`)** with Blaze3D `RenderPipeline`/`GpuDevice` quad rendering and `GuiGraphicsExtractor` screens.
- **Real 12-band audio spectrum analyzer (`Spectrum.java`)** — zero-allocation Goertzel filterbank (55 Hz → 10.5 kHz) running on the audio thread, powering real bass/mid/treble energy instead of simulated motion.
- **4 HUD audio visualizer styles** (`Bars` with falling peak-hold caps, `Mirror`, `Wave`, `Minimal`) selectable in **Settings → On screen**.
- **Sleep Timer + Stop after song** (`Off`, `After song`, `15 m`, `30 m`, `45 m`, `60 m`, `90 m`) with smooth 10-second fade-out, automatic pause, proper un-ducking on expiry/cancel, and an optional compact HUD countdown pill.
- **Effects & Queue upgrades** — added one-click `Bass boost`, `Studio`, `Dreamy`, and `Lo-fi` presets in Effects; added remaining queue duration (`songs · min`) and quick `Stop after song` / `Sleep timer` controls in Queue.
- **Smart drag-and-drop on Minecraft 26.2** — drop a **folder** to add it to your library, an **audio file** to play it immediately, or a **`.lrc` file** to import and reload lyrics right away.
- **Bed Wars mode** enabled on Fabric 26.2 (scoreboard title detection + damage ducking, toggleable with `N`).
- **New keybindings:** `KP_7` (seek −5 s), `KP_9` (seek +5 s), `KP_DECIMAL` (favorite current song), `KP_0` (cycle sleep timer), `N` (Bed Wars mode).
- **JOrbis bundled** via Fabric `include` for guaranteed OGG Vorbis playback.

## Bug Fixes in `core`

- Fixed `StringIndexOutOfBoundsException` in `LyricsService` when a local audio file has no file extension.
- Guarded `AudioEngine` RMS calculation against `used == 0` so `NaN` cannot permanently poison loudness `level`.
- Clamped `LocalProvider.repeat()` safely to valid `RepeatMode` enum bounds.
- Clamped `Settings.bedDuck` to `[0, 1]` and composed it with sleep timer fade-out in `Voxle.duckFactor()`.
- Guarded `Voxle.presence()` against non-positive `settings.speed` values.
- Allowed `Voxle.listenAndLookAhead()` to retry voice timing if analysis was cancelled mid-song.
- Guarded `JavaSoundSink.write()` / `queuedFrames()` against closed lines and improved the unsupported sample-rate error message.
- Null-guarded `Theme.skin` in `HudCards.drawVisualizer()`.

## Build

```sh
./gradlew :core:test :fabric-26.2:build
```

Ensure `JAVA_HOME` points to a JDK 25 installation (Fabric Loom `1.20.2` requires JVM 25).

## Verification Note

This 26.2 adapter was written directly against the workspace's `core` interfaces and Fabric 26.2 conventions **without running Gradle or tests in this pass**, so exact Minecraft 26.2 / Fabric API method signatures in `GlCanvas`, `Keys`, `PlayerScreen`, `PositionScreen`, `Client`, and the 3 mixins (especially `GuiMixin`, `LevelRendererMixin`, and `RenderPipeline` / `CommandEncoder` calls, plus `RenderSky` ordering and fog tinting) should be verified with a real `./gradlew :core:test :fabric-26.2:build` run.
