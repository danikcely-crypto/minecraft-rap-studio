# MRS Roadmap

## Sprint 0 — Foundation
- [x] Fabric common/client entrypoints
- [x] Minecraft-independent project, track and clip models
- [x] Musical timeline base (960 PPQ)
- [x] MIDI note and pattern models
- [x] Step-sequencer data model
- [x] Playlist arrangement model, move/resize/trim/gain/mute/duplicate operations, source-offset preservation and clip identity validation
- [x] Automation lanes and interpolation
- [x] Bounded undo/redo command history
- [x] Audio API contracts
- [x] Initial unit tests
- [x] Add Gradle wrapper binaries and verify CI (successful run confirmed)

## Sprint 1 — DAW Core
- [x] Versioned `.mcrap` archive serializer and loader
- [ ] Project migration and recovery
- [x] Core Piano Roll note add/remove/move/resize, duplicate, velocity, transpose, inversion, deterministic humanize and quantization operations
- [ ] Command implementations for every editor operation
- [ ] Pattern/clip linking and arrangement model integration
- [x] Tempo map and time-signature changes (tempo map implemented; signature automation still pending)
- [ ] MIDI import/export

## Sprint 2 — Studio UI
- [x] Initial Studio screen shell and configurable open-studio keybinding
- [ ] Resizable panels and window docking
- [ ] Playlist
- [ ] Piano Roll
- [ ] Step Sequencer
- [ ] Mixer and browser panels

## Sprint 3 — Audio
- [x] MIDI-to-sample-frame event scheduler with tempo-map support
- [x] Step-sequencer event scheduling with probability and micro-timing
- [x] Step pattern editing operations (toggle, velocity, probability, micro-timing, rotate, deterministic velocity humanize, replace, clear)
- [x] Mixer routing model with send-cycle validation
- [ ] Native audio backend and device enumeration
- [ ] Audio callback and scheduler
- [ ] Sampler and built-in instruments
- [ ] Mixer graph and DSP effects
- [ ] Recording and export

## Later
VST3, multiplayer collaboration, Simple Voice Chat integration, Minecraft studio blocks, social features, marketplace, battles, radio and live events.
