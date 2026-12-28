# Minecraft Rap Studio (MRS)

A modular music production studio and hip-hop ecosystem inside Minecraft.

## Current milestone: playable DAW prototype

Implemented:
- Fabric common and client entrypoints.
- Immutable project, track and clip domain records.
- Project-level immutable editing: rename, tempo/time-signature changes, add/replace/remove tracks and stable track lookup, with duplicate-ID validation.
- Musical timeline using integer ticks at 960 PPQ.
- MIDI note and pattern models with immutable Piano Roll edits: add/remove/move/resize, duplicate, velocity, transpose, pitch inversion, deterministic humanize and integer-safe quantization.
- Standard MIDI File (SMF) type-1 pattern import/export plus full-session export with one MIDI track per arrangement lane and a shared tempo/time-signature conductor.
- MIDI pattern-to-Playlist clip linking with source offsets and bounds validation.
- Reversible immutable DAW document edits integrated with bounded undo/redo history.
- Step-sequencer pattern model with velocity, probability, micro-timing, rotation and deterministic velocity humanization.
- Playlist arrangement clips with immutable move/resize/trim/gain/mute/duplicate operations and source-offset preservation.
- Automation lanes with STEP, LINEAR, EXPONENTIAL and LOGARITHMIC interpolation, plus immutable point insertion/replacement/removal/movement.
- Mixer channel graph with immutable add/replace/remove/master operations, send-target validation and feedback-cycle rejection.
- Tempo map and time-signature map with changes over the timeline, bar-boundary lookup and immutable editing.
- Bounded undo/redo command history.
- Version 1 .mcrap ZIP/JSON save/load with atomic replacement and archive safety limits.
- MIDI-to-sample-frame event scheduler that accounts for tempo changes.
- Step-sequencer scheduler with probability, micro-timing and deterministic playback seeds.
- Polyphonic sampler rendering, offline Playlist and full-arrangement rendering, Java Sound desktop playback and asynchronous PLAY MIX/PAUSE/STOP controls (initial compatibility backend, not a low-latency native engine).
- Studio transport includes a playhead time readout, click-to-seek timeline, live Master stereo Peak/RMS meters, peak hold, clipping indication and a full-arrangement LOOP toggle. Loop boundaries are supported by the PCM transport API; custom loop selection and per-channel meters remain future work. Meter snapshots are refreshed asynchronously and coalesced.
- Unit tests for core validation and behavior.
- Initial in-game Studio screen shell, opened with the configurable O key.
- Interactive Piano Roll screen with note creation, drag-move, edge resize, velocity editing, deletion, timeline zoom, pitch-range scrolling and undo/redo.
- Studio can save projects locally as `.mcrap` and reopen the most recently modified saved project.
- Interactive multi-track Playlist arrangement screen: add and select independent lanes, create MIDI-backed clips, import audio files into the selected lane, display asynchronously analyzed waveforms, move/duplicate/delete clips, drag clip edges to trim, set non-destructive linear fade-in/fade-out envelopes, adjust gain, mute, peak-normalize selected audio clips non-destructively to -1 dBFS using the audible source range, zoom and undo/redo. add and select independent lanes, create MIDI-backed clips, import audio files into the selected lane, display asynchronously analyzed waveforms, Audio clips play at source speed through the offline arrangement renderer.
- Interactive 16-step sequencer screen with step toggle/clear, velocity editing by mouse wheel or arrow keys, and undo/redo.
- Project-backed Mixer screen with Master/insert channels, volume and pan controls, mute/solo, channel creation/removal, send target cycling, send level and pre/post-fader controls, EQ/Delay/Reverb effect selection and keyboard parameter editing (wet, EQ frequency/gain, Delay time/feedback, Reverb room size), bypass/removal and chain reordering, plus undo/redo. Playlist lanes can be routed to insert channels with `M`; routing and mixer state are saved inside `.mcrap` archives.
- WAV export for arrangement lanes in 32-bit float, PCM16 or packed PCM24, with optional deterministic TPDF dither for integer formats; stems include per-lane instruments and mixer processing plus a CSV manifest. `EXPORT MIX` renders a summed stereo master WAV with lane routing and one final Master-bus stage.
- English and Russian keybinding translations.
- Architecture, project-format, development and security documentation.

## Target toolchain

- Minecraft Java Edition: 26.4.1
- Java: 25
- Fabric Loader: 0.20.1
- Fabric API: 0.170.1+26.4.1
- Fabric Loom: 1.20-SNAPSHOT

## Build

Install JDK 25, then build with the included Gradle wrapper:

```bash
./gradlew clean build
```

Windows: `gradlew.bat clean build`.

GitHub Actions runs the build and unit tests on pushes and pull requests.

## Architecture rules

- DAW core must not depend on Minecraft, Fabric, UI, audio devices or networking.
- Minecraft sound is not the professional DAW audio engine.
- The audio API is only an interface boundary; a native low-latency backend is future work.
- Timeline positions use integer musical ticks, not floating-point seconds.
- Project files use a versioned ZIP container with a JSON manifest, SHA-256 integrity check and DAW document.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/AUDIO_ENGINE.md](docs/AUDIO_ENGINE.md), [docs/PROJECT_FORMAT.md](docs/PROJECT_FORMAT.md), [docs/SECURITY.md](docs/SECURITY.md) and [docs/ROADMAP.md](docs/ROADMAP.md).


### Sampler foundation

- Project sample library metadata with safe relative asset paths and SHA-256 validation.
- Multi-region sampler instrument model with key/velocity zones, root-note mapping, gain, tuning, reverse flag and loop points.
- Sample assets and sampler instruments are persisted as part of .mcrap project documents.
- Imported samples can be decoded, previewed, rendered through the polyphonic sampler and used for desktop playback or offline WAV export.


### Sample import foundation

- SampleImporter copies supported audio into a project's managed `samples/` directory, records decoded audio metadata and calculates SHA-256.
- Codec availability depends on installed Java Sound providers; not every listed format is guaranteed on every platform.
- The current importer requires a known decoded frame count and caps source files at 512 MiB.


### Waveform analysis

- Streaming peak-envelope analysis decodes supported audio through Java Sound providers and produces normalized waveform buckets without loading the complete decoded sample into memory.
- Waveform data is immutable and exposes defensive copies of its peak array.
- Analysis is limited to 512 MiB source files and 65,536 buckets; codec support depends on installed providers.


### Self-contained .mcrap sample assets

- Saving a project embeds every referenced sample under its safe relative `samples/` path.
- Sample bytes are checked against the stored SHA-256 before saving and after loading.
- Loading restores validated assets next to the project archive using temporary files and atomic replacement where supported.
- Archive limits cap total uncompressed content at 512 MiB and individual entries at 512 MiB.


### Sampler client screen

- The Studio screen opens a project-backed Sampler page.
- Import samples with the native file picker into the managed project sample directory.
- Browse sample metadata, asynchronously generate waveform peak previews, and create a full-keyboard sampler instrument from a selected sample.
- Save a portable .mcrap archive directly from the Sampler page.
- Selected samples can be auditioned through Java Sound; keyboard and velocity zones can be split with K/V shortcuts.


### Sample audition

- The Sampler screen can stream a selected sample to the system audio output using Java Sound.
- Preview runs on a daemon worker thread, supports mono/stereo PCM conversion, and can be stopped when the screen closes.
- Output device and codec availability depend on the host operating system and installed providers.


### Polyphonic sampler engine

- MIDI note-on/note-off drives multiple simultaneous sampler voices with a configurable voice ceiling.
- Regions are selected by key and velocity ranges; pitch is transposed from each region's root key and tuning.
- Voices support linear sample interpolation, reverse playback, optional loops, velocity scaling and per-region gain.
- Instrument definitions persist ADSR attack, decay, sustain and release settings. The Sampler screen exposes three editable envelope presets.
- A bounded Java Sound PCM loader converts mono/stereo assets to normalized float samples, with an 8-million-frame default cap.
- This is the first functional sampler-rendering core, not yet the final lock-free low-latency audio callback engine.


### MIDI-to-Sampler rendering

- MIDI patterns and Playlist arrangements can be rendered through a polyphonic sampler using the project's piecewise tempo map.
- Note-on/note-off events are scheduled in sample frames, including tempo changes during a pattern.
- Rendering produces interleaved stereo float PCM and is bounded to five minutes per offline render.
- The sampler engine remains a core renderer; connecting it to the final low-latency device callback is a separate task.


### Sampler region editing

- The Sampler screen can split a single region into lower/upper keyboard zones (K) or low/high velocity layers (V).
- New zones retain sample reference, gain, tuning, loop and reverse settings.
- Region core also exposes immutable edits for key range, root key, velocity range, gain, tuning, loop and reverse.


### Playlist sampler rendering

- MIDI-backed arrangement clips and imported audio-asset clips can be rendered together into one stereo float mix; audio clips preserve source speed with sample-rate conversion.
- Clip start positions, source offsets, trims, gain and mute state are honored; notes crossing a clip source boundary are clipped to the audible region.
- Each clip uses an independent voice pool so repeated/overlapping instances do not share note lifecycle state.
- Missing sources, invalid source ranges and excessive render durations are rejected.
- Playlist lanes can be exported individually as WAV stems, including audio-only lanes, using per-lane sampler instrument and mixer insert assignments; a CSV manifest records each lane, instrument, filename, sample rate and format. `EXPORT MIX` sums MIDI and audio clips and applies Master gain/mute once at the end. Pre/post-fader insert sends and ordered EQ/Delay/Reverb chains are executed in master-mix, lane WAV and stem renders; live callback-safe mixer DSP and live MIDI scheduling remain future work.


### Desktop audio output

- Initial Java Sound output backend enumerates desktop output devices and streams interleaved PCM from a dedicated worker thread.
- Supports requested mono/stereo 16/24/32-bit signed PCM and 44.1/48/96 kHz formats when the selected device driver accepts them.
- Audio output is a first compatibility backend, not a final low-latency or ASIO engine; see [Audio backends](docs/AUDIO_BACKENDS.md).
- Studio's `RECORD MIC` captures the default Java Sound input as streaming mono 44.1 kHz / 16-bit PCM WAV files under `mrs/recordings`; use Playlist `IMPORT AUDIO` to bring a take into the arrangement. Audio clips are rendered in PLAY MIX and WAV/stem exports. Direct record-to-Playlist, input monitoring and real-time lock-free command delivery remain future work.
- Offline WAV output supports IEEE float32, signed PCM16 and packed PCM24. Integer output currently does not add dither.
