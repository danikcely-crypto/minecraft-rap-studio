# MRS Roadmap

## Sprint 0 — Foundation
- [x] Fabric common/client entrypoints
- [x] Minecraft-independent project, track and clip models
- [x] Immutable project and track editing operations
- [x] Musical timeline base (960 PPQ)
- [x] MIDI note and pattern models
- [x] Step-sequencer data model
- [x] Playlist arrangement model and source-aware editing operations
- [x] Automation lane model, curve evaluation and immutable point editing
- [x] Mixer graph model with immutable channel editing and feedback-cycle validation
- [x] Tempo and time-signature maps
- [x] Bounded undo/redo command history
- [x] Audio API contracts
- [x] Initial unit tests
- [x] Gradle wrapper committed

## Sprint 1 — DAW Core
- [x] Versioned `.mcrap` archive serializer and loader
- [ ] Project migration and recovery
- [x] Core Piano Roll note editing, duplicate, velocity, transpose, inversion, deterministic humanize and quantization
- [x] Reversible document edit commands for MIDI pattern edits and Playlist clip creation
- [x] MIDI pattern/Playlist clip linking with source-range validation
- [ ] Command implementations for every editor operation
- [x] Tempo map
- [x] Time-signature map and bar-boundary lookup
- [x] Standard MIDI File import/export for MIDI patterns
- [x] Playlist-lane MIDI export with clip offsets/trims and mute handling
- [x] Full-session MIDI export with one track per Playlist lane
- [x] Shared tempo-map and time-signature conductor track
- [x] Per-Playlist sampler instrument assignment and persistence
- [x] Per-Playlist mixer insert assignment, validation and persistence
- [ ] Controller automation and audio-clip interchange

## Sprint 2 — Studio UI
- [x] Initial Studio screen shell and configurable open-studio keybinding
- [x] Basic Piano Roll screen: note creation, move, resize, velocity, deletion, zoom and undo/redo
- [x] Local project save and open-latest workflow
- [x] Basic interactive Playlist screen with MIDI clip creation, movement, duplication, deletion, zoom and undo/redo
- [x] Basic interactive 16-step sequencer with velocity editing and undo/redo
- [x] Project-backed Mixer UI with channel volume/pan, mute/solo, channel add/remove, Master send toggle and persistent `.mcrap` state
- [ ] Resizable panels and window docking
- [x] Import managed audio assets as Playlist clips with waveform display, move/duplicate/delete, edge trim, gain and mute
- [x] Multi-track Playlist UI: create/select independent lanes, drag clip edges to trim MIDI/audio clips, and apply non-destructive fade envelopes
- [ ] Extend clip source ranges with resize handles, lane reordering/renaming and direct recording into the arrangement
- [ ] Piano Roll advanced editing: snap controls, scale highlighting, multi-select, clipboard, note properties and signature-aware bar grid
- [ ] Step Sequencer advanced editing: configurable step count, multiple drum lanes, probability/microtiming controls and pattern chaining
- [x] Offline mixer effect chains: parametric EQ, feedback Delay and algorithmic Reverb on inserts and Master
- [x] Basic EQ / DLY / REV effect controls in Mixer UI with persistent channel state
- [x] Keyboard editing for effect wet amount, EQ frequency/gain, Delay time/feedback and Reverb room size
- [x] Reorder effects in an insert chain and bypass/remove selected effects
- [x] Basic send target cycling, send level adjustment and pre/post-fader toggle in Mixer UI
- [x] Studio Master stereo Peak/RMS metering, peak hold and clipping indication
- [ ] Mixer advanced: routing matrix, per-channel live metering, groups, sidechain and browser panels

## Sprint 3 — Audio
- [x] MIDI-to-sample-frame event scheduler with tempo-map support
- [x] Step-sequencer event scheduling with probability and micro-timing
- [x] Step pattern editing operations
- [x] Mixer channel graph editing and send-cycle validation
- [ ] Native audio backend and device enumeration
- [ ] Audio callback and scheduler
- [x] Polyphonic sampler instrument and offline MIDI/Playlist rendering
- [ ] Built-in synthesizer instruments
- [x] Tested stereo mixer channel DSP primitive (gain, pan, mute/solo, master gain)
- [x] Apply Playlist mixer routing, channel gain/pan/mute/solo and master gain/mute/solo to offline WAV/stem export
- [x] Sum rendered Playlist lanes into a stereo master-mix WAV with one final Master-bus stage
- [x] Execute pre-fader and post-fader insert sends in offline master-mix, lane WAV and stem export
- [x] Render the full arrangement for PLAY MIX with per-lane instruments, insert routing and pre/post-fader sends (offline pre-render)
- [ ] Real-time callback-safe mixer DSP and live send processing
- [x] Stereo 32-bit float WAV export for a Playlist lane
- [x] Playlist-lane Standard MIDI File export
- [x] Per-lane WAV stem export using the selected sampler instrument (muted/silent lanes skipped)
- [x] PCM16 and packed PCM24 integer WAV writer formats
- [x] Optional deterministic TPDF dither for PCM16 and packed PCM24 WAV export
- [x] Microphone capture to streaming PCM16 WAV files
- [x] Import recorded WAV takes as managed audio clips and play them in the arrangement
- [ ] Direct record-to-Playlist, microphone input monitoring and live mixer DSP execution

## Later
VST3, multiplayer collaboration, Simple Voice Chat, Minecraft studio blocks, social features, marketplace, battles, radio and live events.


### Sampler and sample library

- [x] Sample asset metadata, codec identifiers, safe relative paths and checksum validation
- [x] Multi-region sampler instrument model with key/velocity zones and loop/tuning parameters
- [x] Sample library persistence in .mcrap documents and undoable document-level edits
- [x] Sample import pipeline, metadata probing and codec-backed preview playback
- [ ] Sampler voice allocation, envelopes, interpolation, looping and native audio rendering


### Sample import

- [x] Managed project sample import with metadata probing, checksum and source-size/path validation
- [x] Import tests using generated PCM WAV fixtures
- [ ] Import progress/cancellation and broad codec provider integration
- [ ] Waveform cache and destructive/non-destructive editing


### Waveform and preview

- [x] Streaming waveform peak analysis with bounded memory and normalized peak buckets
- [x] Defensive immutable waveform data and generated-WAV tests
- [ ] Cached waveform thumbnails and stereo-channel display modes
- [x] Sample preview playback and audition controls
- [x] Basic keyboard/velocity zone splitting from Sampler screen


### Portable project archives

- [x] Embed referenced sample files into .mcrap archives
- [x] Verify sample checksums on save and load
- [x] Restore validated sample files safely on project load
- [ ] Streaming archive I/O for very large projects and progress/cancellation
- [ ] Project archive migration/version upgrade tooling


### Sampler client UI

- [x] Studio navigation to Sampler and sample library screen
- [x] Native audio file import into project-managed storage
- [x] Sample metadata list and asynchronous waveform preview
- [x] Create a basic full-keyboard sampler instrument from a selected sample
- [ ] Sample preview playback, keyboard audition and editable key/velocity zones
- [ ] Envelope, tuning, loop and gain controls


### Sample audition and archive safety

- [x] Asynchronous streaming sample audition through Java Sound output
- [x] Stop/cleanup preview when leaving the Sampler screen
- [x] Reject symbolic-link sample directories in import and archive restore paths
- [ ] Native low-latency playback backend, device selection and audio callback integration
- [x] Polyphonic sampler voices and offline instrument rendering from MIDI events


### Polyphonic sampler

- [x] MIDI note-on/note-off voice lifecycle and configurable polyphony ceiling
- [x] Key-zone and velocity-zone sample selection
- [x] Root-key pitch tracking, tuning, velocity gain and linear interpolation
- [x] Reverse playback and loop playback
- [x] ADSR envelope settings persisted per sampler instrument
- [x] Sampler UI cycles and displays envelope presets
- [x] Bounded Java Sound PCM loader with generated-WAV tests
- [ ] Lock-free real-time command queue and native audio callback integration
- [ ] Editable key/velocity zone map, per-region envelope and modulation matrix
- [ ] Voice stealing policies, sustain pedal and MIDI controller support


### MIDI instrument rendering

- [x] Offline MIDI pattern renderer connected to polyphonic sampler voices
- [x] Tick-to-frame conversion across tempo-map changes
- [x] Note-on/note-off event ordering and stereo float output
- [x] Five-minute render safety limit and tempo-change tests
- [x] Full-arrangement offline playback render with per-lane instrument and mixer routing
- [ ] Real-time MIDI scheduling and streaming transport


### Sampler zone authoring

- [x] Immutable region edits for key/root range, velocity range, gain, tuning, reverse and loop
- [x] Split a full keyboard zone into two adjacent key zones from the Sampler screen
- [x] Split a full velocity layer into two adjacent velocity zones from the Sampler screen
- [ ] Drag-editable zone map and multi-region selection
- [ ] Per-region ADSR and modulation


### Audio file export

- [x] Write normalized stereo/mono float PCM as 32-bit IEEE-float WAV
- [x] Validate RIFF size, channel count, sample rate and finite PCM values
- [x] Atomic destination replacement where supported
- [x] Per-lane stem export service and Studio action
- [x] PCM16/PCM24 WAV writer formats
- [x] Per-Playlist instrument assignment in Playlist editor


### Playlist rendering

- [x] Offline render of MIDI-backed Playlist clips through a polyphonic sampler
- [x] Arrangement clip positions, source offsets, trim boundaries, gain and mute handling
- [x] Independent sampler voice pool per clip instance
- [x] Missing source and out-of-range clip validation with tests
- [x] Per-Playlist sampler instrument assignment used by playback and stem export
- [x] Render audio-asset clips with MIDI clips in Playlist playback, WAV export, master mix and stems
- [ ] Real-time mixer DSP/routing; current PLAY MIX uses bounded offline pre-render


### Desktop audio output

- [x] Audio render-source API separated from device output
- [x] Java Sound output-device discovery and PCM streaming worker
- [x] Signed 16/24/32-bit PCM conversion and output format validation
- [x] Unit tests for PCM encoding and format construction
- [ ] Lock-free real-time command queue and callback-safe DSP processing
- [x] Audio input recording to standalone WAV takes
- [ ] Microphone monitoring and direct recording into Playlist audio clips
- [ ] Native backend evaluation, ASIO strategy and cross-platform latency tests
- [x] PLAY MIX / PAUSE / STOP controls connected to asynchronous full-arrangement desktop playback transport
- [x] Studio playhead visualization, transport time readout and click-to-seek for pre-rendered PCM
- [x] PCM loop-region playback and Studio full-arrangement LOOP toggle
- [ ] Custom loop-range selection and live MIDI event scheduling


### PCM playback transport

- [x] Stereo float PCM transport implementing AudioRenderSource
- [x] Play, pause, stop-to-start, seek and playhead state
- [x] End-of-buffer handling and restart-from-beginning behavior
- [x] Unit tests for transport controls, output silence and boundaries
- [ ] Stream long projects without pre-rendering the entire arrangement
- [ ] Loop regions, count-in, metronome and transport synchronization with DAW UI
- [ ] Live MIDI event scheduling and real-time instrument rendering
