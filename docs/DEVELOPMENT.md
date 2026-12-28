# Development Notes

## Current state
The repository contains a Fabric mod shell and a Minecraft-independent DAW domain layer. Project and track editing operations are immutable and validate stable IDs. MIDI/Piano Roll editing and quantization, Standard MIDI File pattern import/export, Step Sequencer editing and scheduling, source-aware Playlist operations, MIDI and managed audio-asset clip linking with source-range validation, multi-lane selection/creation, waveform rendering, mouse edge trimming, non-destructive linear fade-in/fade-out envelopes rendered for MIDI and audio clips, audio clip move/gain/mute/duplicate editing, reversible document edit commands for MIDI and clip creation, automation interpolation and immutable point editing, mixer graph editing and feedback-cycle validation, tempo and time-signature maps, command-history, event scheduling, version 1 project persistence and an initial Studio screen are present.

## Local setup
- JDK 25
- Gradle 9.9+ compatible with the selected Fabric Loom release
- Minecraft 26.4.1 development dependencies resolved by Loom

Run `./gradlew clean build` (Windows: `gradlew.bat clean build`). The GitHub Actions workflow runs the build and unit tests on pushes and pull requests.

## MIDI interchange
- `MidiFileIO` reads and writes Standard MIDI File type 1.
- Imported PPQ timing is converted into the DAW's 960-PPQ tick domain.
- Pattern export preserves note velocity, channel, pitch, start and duration.
- Full-session export writes a conductor track with tempo-map changes and time signature, plus one MIDI track per Playlist lane.
- Arrangement export applies clip offsets, source trims and mute state; note-off events sort before note-on events at equal ticks.
- SMPTE-timed MIDI files are rejected because their timebase is not musical PPQ.
- Controllers, pitch bend, program changes, markers, plugin state and audio clip interchange remain unsupported.

## WAV export
- `DawAudioExporter` renders MIDI and imported audio-asset clips in one Playlist lane to stereo 44.1 kHz WAV; audio-only lanes do not require a sampler instrument. The exporter supports 32-bit float, signed PCM16, packed PCM24 and optional dithered integer formats.
- Stem export writes one WAV per audible Playlist lane plus `stems_manifest.csv` with lane, instrument, filename, sample rate and format metadata; muted and silent lanes are skipped.
- Each Playlist can store a sampler instrument UUID and an optional mixer insert UUID; the Playlist editor cycles instrument assignment with `I` and mixer routing with `M` (null routes directly to Master). Mixer references are validated and saved in `.mcrap` archives. The Playlist editor cycles assignments with the `I` key; assignments survive immutable clip edits and `.mcrap` save/load.
- Playback and WAV export use each lane's assigned instrument, falling back to the first project instrument when no assignment is set. The Studio PLAY MIX action renders the complete arrangement and applies the same offline mixer graph used by WAV exports.
- `WavFileWriter` supports optional deterministic TPDF dither for PCM16 and packed PCM24; `DawAudioExporter.WavFormat` exposes `PCM16_DITHERED` and `PCM24_DITHERED`. Existing integer formats remain undithered for compatibility.
- Export runs asynchronously from the Studio screen for lane WAV, stems and summed `EXPORT MIX`. The offline mixer graph applies insert gain/pan/mute/solo, pre- and post-fader sends, implicit insert-to-Master routing, ordered EQ/Delay/Reverb effect chains and the Master bus once after summing. The Mixer UI selects effects and edits wet/primary/secondary parameters from the keyboard, supports bypass/removal and moves effects up/down in the chain. Send controls can cycle targets, adjust linear level and switch pre/post-fader taps. The graph renderer is also used for individual lane/stem exports. Imported audio clips are rendered by the same offline Playlist renderer; live callback-safe mixer DSP and send automation remain future work.

## Studio transport and metering
- `PcmTransport` analyzes rendered output blocks and publishes immutable stereo Peak/RMS snapshots, peak-hold values and clipping state.
- The Studio screen polls the controller asynchronously at a throttled cadence; the controller coalesces pending refresh requests so a long offline render cannot accumulate an unbounded UI polling queue.
- The Studio transport shows current/total time, a progress line and separate left/right Peak and RMS bars. Clicking the line seeks the pre-rendered transport.
- The transport can loop the full rendered arrangement; the PCM core also accepts explicit half-open loop frame ranges and wraps across the loop boundary without ending the output worker.
- Metering currently observes the final Master output only. Per-insert meters, loop regions, live MIDI scheduling and streaming playback remain future work.

## Known incomplete areas
- `MicrophoneRecorder` captures the default Java Sound input to a streaming mono 44.1 kHz / 16-bit PCM WAV in `mrs/recordings`. The Studio `RECORD MIC` button toggles capture/stop; capture is performed off the UI thread and the RIFF header is patched with the final data length. Use Playlist `IMPORT AUDIO` to copy a take into the managed project sample library and place it on the timeline. Native low-latency playback, direct record-to-Playlist, microphone monitoring and VST3 hosting remain unimplemented; desktop playback still pre-renders the arrangement.
- Mixer graph is a validated immutable domain model. Offline WAV rendering executes insert routing, sends, EQ, Delay and Reverb. Live mixer processing and real-time-safe DSP are not implemented.
- Automation currently supports STEP, LINEAR, EXPONENTIAL and LOGARITHMIC curves plus immutable point insertion/replacement/removal/movement. Bezier handles, automation recording and lane UI remain future work.
- Version 1 .mcrap ZIP/JSON save/load exists with SHA-256 validation and embedded sample assets; schema migrations and recovery remain future work.
- Studio screen is an early shell; Playlist, Piano Roll, Mixer and Sampler have initial interactive editors, but advanced editing and complete DAW workflows remain incomplete.
- The current Fabric entrypoints only log initialization.

Do not describe these systems as implemented until code and tests exist.
