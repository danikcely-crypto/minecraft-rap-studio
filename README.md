# Minecraft Rap Studio (MRS)

A modular music production studio and hip-hop ecosystem inside Minecraft.

## Current milestone: DAW domain foundation

Implemented:
- Fabric common and client entrypoints.
- Immutable project, track and clip domain records.
- Musical timeline using integer ticks at 960 PPQ.
- MIDI note and pattern models with immutable Piano Roll edits: add/remove/move/resize, duplicate, velocity, transpose, pitch inversion, deterministic humanize and integer-safe quantization.
- Step-sequencer pattern model with velocity, probability, micro-timing, rotation and deterministic velocity humanization.
- Playlist arrangement clips with immutable move/resize/trim/gain/mute/duplicate operations, source offsets and unique clip identity.
- Automation lanes with step, linear, exponential and logarithmic interpolation.
- Bounded undo/redo command history.
- Tempo map with tick-to-seconds conversion across tempo changes.
- Version 1 .mcrap ZIP/JSON save/load with atomic replacement and archive safety limits.
- MIDI-to-sample-frame event scheduler that accounts for tempo changes.
- Step-sequencer scheduler with probability, micro-timing and deterministic playback seeds.
- Immutable Step Sequencer editing operations: toggle, set velocity, replace events and clear patterns.
- Mixer channel model with volume, pan, mute/solo and validated send routing.
- Audio-device/format API contracts (no native audio backend yet).
- Unit tests for core validation and behavior.
- Initial in-game Studio screen shell, opened with the configurable O key.
- English and Russian keybinding translations.
- Architecture, project-format, development and security documentation.

## Target toolchain

- Minecraft Java Edition: 26.4.1
- Java: 25
- Fabric Loader: 0.20.1
- Fabric API: 0.170.1+26.4.1
- Fabric Loom: 1.20-SNAPSHOT

These are the current Fabric development recommendations for this Minecraft release. Keep them aligned with the official Fabric develop page.

## Build

Install JDK 25, then build with the included Gradle 9.9.4 wrapper:

```bash
./gradlew clean build
```

Windows: `gradlew.bat build`.

GitHub Actions runs the build and unit tests on pushes and pull requests.

## Architecture rules

- DAW core must not depend on Minecraft, Fabric, UI, audio devices or networking.
- Minecraft sound is not the professional DAW audio engine.
- The audio API is only an interface boundary; a native low-latency backend is future work.
- Timeline positions use integer musical ticks, not floating-point seconds.
- Project files use a versioned ZIP container with a JSON manifest, SHA-256 integrity check and DAW document.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/AUDIO_ENGINE.md](docs/AUDIO_ENGINE.md), [docs/PROJECT_FORMAT.md](docs/PROJECT_FORMAT.md), [docs/SECURITY.md](docs/SECURITY.md) and [docs/ROADMAP.md](docs/ROADMAP.md).
