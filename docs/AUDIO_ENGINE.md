# Audio Engine Boundary

MRS separates music production audio from Minecraft's positional sound system.

## Planned layers
- DAW core: immutable project state, commands, musical scheduling.
- Audio API: device discovery, stream lifecycle, format negotiation.
- Native backend: low-latency device I/O, DSP graph, sample-accurate event scheduling.
- Plugin host: VST3 on the local client only.
- Export: offline rendering and format encoders.

The current Studio UI and Piano Roll are client-side editing prototypes; the Studio can save and load local `.mcrap` projects. The Java interface in `audio/api` is only a contract; it does not yet produce sound. The `audio/scheduling` package converts MIDI notes and step-sequencer hits into sample-frame events, accounting for tempo changes, hit probability and micro-timing. The core mixer model validates send targets and rejects feedback cycles; it does not yet process audio. A native backend must be selected after licensing, OS support, device-driver and packaging evaluation.

## Real-time safety
The audio callback must not allocate unpredictably, wait on locks, access disk, call network APIs, or touch UI state. Project changes should be transferred as immutable snapshots or bounded real-time-safe events.
