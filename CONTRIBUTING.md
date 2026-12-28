# Contributing

1. Keep DAW domain code independent of Fabric, Minecraft, UI and audio-device APIs.
2. Prefer immutable domain objects and stable UUID identifiers.
3. Use integer musical ticks for timeline positions; do not use floating-point seconds as the canonical project timeline.
4. Add unit tests for validation and musical-time behavior.
5. Keep real-time audio callbacks free from disk, network and UI work.
6. Do not commit generated audio, user projects, credentials or plugin binaries.
7. Describe compatibility and migration impact in pull requests.
