# Development Notes

## Current state
The repository contains a Fabric mod shell and a Minecraft-independent DAW domain layer. MIDI, step-sequencer, playlist, automation, tempo-map, command-history and audio API contracts are present.

## Local setup
- JDK 25
- Gradle 9.9+ compatible with the selected Fabric Loom release
- Minecraft 26.4.1 development dependencies resolved by Loom

Run gradle clean build. The GitHub Actions workflow runs the same build on pushes and pull requests.

## Known incomplete areas
- No Gradle wrapper JAR/scripts committed yet.
- No successful build result has been confirmed in this environment.
- No native audio backend, actual playback, recording or VST3 host.
- No .mcrap serializer, ZIP archive loader or migration implementation.
- No functional Studio/Playlist/Piano Roll GUI yet.
- The current Fabric entrypoints only log initialization.

Do not describe these systems as implemented until code and tests exist.
