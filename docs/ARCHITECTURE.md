# MRS Architecture — Foundation

## Boundary rule
The DAW model must not depend on Minecraft, Fabric, UI classes, audio devices, or network APIs. Fabric entrypoints are adapters. The professional audio engine will be a separate subsystem, not Minecraft's sound system.

## First domain model
- `StudioProject`: identity, tempo, time signature and tracks.
- `Track`: identity, name, type, mute/solo state and clips.
- `Clip`: timeline placement and duration.
- `MusicalTime`: integer timeline at 960 PPQ.

## Audio boundary
The future engine owns device I/O, render scheduling, DSP and plugin hosting. The DAW core submits immutable snapshots or timestamped events. UI, network and file I/O must never block the real-time audio callback.
