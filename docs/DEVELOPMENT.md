# Development Notes

## Current state
The repository contains a Fabric mod shell and a Minecraft-independent DAW domain layer. MIDI, Piano Roll note editing (add/remove/move/resize/duplicate, velocity, transpose, inversion, deterministic humanize)/quantization, Step Sequencer editing (toggle/velocity/clear) and scheduling, playlist (move/resize/trim/gain/mute/duplicate with source-offset preservation), automation, tempo-map, command-history, MIDI and step event scheduling, mixer routing validation, version 1 project persistence and an initial Studio screen are present.

## Local setup
- JDK 25
- Gradle 9.9+ compatible with the selected Fabric Loom release
- Minecraft 26.4.1 development dependencies resolved by Loom

Run gradle clean build. The GitHub Actions workflow runs the same build on pushes and pull requests.

## Known incomplete areas
- Gradle 9.9.4 wrapper is committed.
- Build status is tracked by the GitHub Actions workflow.
- Step Sequencer core supports per-step velocity, probability, micro-timing, rotation and deterministic velocity humanization; the in-game editor UI is still pending.
- No native audio backend, actual playback, recording or VST3 host.
- Mixer routing is a validated domain model; DSP, effect chains and audio routing execution are not implemented.
- Version 1 .mcrap ZIP/JSON save/load exists with SHA-256 validation; embedded assets and schema migrations remain future work.
- Studio screen is only a shell; Playlist, Piano Roll, Mixer and editor interactions are not implemented yet.
- The current Fabric entrypoints only log initialization.

Do not describe these systems as implemented until code and tests exist.
