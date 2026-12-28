# Audio Engine Boundary

MRS separates music production audio from Minecraft's positional sound system.

## Planned layers
- DAW core: immutable project state, commands, musical scheduling.
- Audio API: device discovery, stream lifecycle, format negotiation.
- Native backend: low-latency device I/O, DSP graph, sample-accurate event scheduling.
- Plugin host: VST3 on the local client only.
- Export: offline rendering and format encoders.

The Java interface in `audio/api` is only a contract; it does not yet produce sound. The `audio/scheduling` package converts MIDI notes into sample-frame events and accounts for tempo-map changes. A native backend must be selected after licensing, OS support, device-driver and packaging evaluation.

## Real-time safety
The audio callback must not allocate unpredictably, wait on locks, access disk, call network APIs, or touch UI state. Project changes should be transferred as immutable snapshots or bounded real-time-safe events.
