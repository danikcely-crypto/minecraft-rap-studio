# Desktop audio output

## Current backend

The first desktop output backend uses the Java Sound API and writes signed little-endian PCM to a system output device. It is intentionally an initial compatibility backend, not the final low-latency engine.

- Device discovery enumerates output-capable Java Sound mixers.
- Output supports mono/stereo, 16/24/32-bit signed PCM and 44.1/48/96 kHz through the shared format specification.
- Buffer sizes are powers of two from 16 to 2048 frames. Actual device support can be narrower; opening a device can fail when its driver does not support the requested format.
- Rendering runs on a dedicated daemon thread and feeds a SourceDataLine.
- The render source must not perform disk, network or UI operations. It should produce the requested frame count quickly and predictably. Sources may signal end-of-stream through `isFinished()`; the Java Sound worker then drains the final written buffer and exits. Explicit stop flushes pending output and joins the worker before a restart.
- The backend converts normalized float samples to signed PCM. It is not a VST host and does not provide ASIO-specific low-latency guarantees.

## Current limitations

- The renderer currently has no lock-free command queue, device hot-swap policy, input capture, loopback capture, latency measurement or underrun telemetry.
- Java Sound device names/indices can change between launches; device IDs are discovery-session identifiers, not persistent hardware identities.
- A render-source exception stops the worker. A future diagnostics surface should expose the failure rather than silently ending playback.
- A production engine still needs a native backend evaluation, platform driver strategy, callback-safe DSP graph and dedicated audio integration tests on Windows, Linux and macOS.

## Output format

AudioRenderSource supplies interleaved normalized float samples. JavaSoundAudioEngine encodes them to the selected signed PCM output format. Offline export is separate: WavFileWriter writes 32-bit IEEE-float, signed PCM16 and packed signed PCM24 WAV, with RIFF size validation and temporary-file replacement. Integer export clips normalized samples to [-1, 1] and currently does not add dither.


## PCM transport

`PcmTransport` is the first playback-control source for a pre-rendered stereo float buffer. It exposes play, pause, stop-to-start, seek, playhead and end-of-buffer state. The desktop output worker observes the source completion signal and exits after writing the final buffer instead of looping forever in silence. It implements `AudioRenderSource`, so it can be supplied directly to `JavaSoundAudioEngine.setRenderSource`. Cursor updates use compare-and-set so a concurrent seek or stop is not blindly overwritten by the render worker. `DawPlaybackRenderer` now bridges a selected `DawDocument` playlist and its MIDI patterns to this transport, while decoded sample PCM is supplied by the caller so decoding and file I/O remain outside the audio worker.

This is deliberately a bounded first transport: it plays a rendered buffer rather than scheduling MIDI events live. The current Playlist renderer has a five-minute limit, so long-form streaming, loop regions, punch-in recording and live MIDI scheduling remain future work.


## Managed DAW playback session

`DawAudioSession` owns the desktop playback lifecycle for a selected playlist and sampler instrument. It resolves the instrument's referenced sample assets beneath the project's managed directory, decodes each distinct asset once, renders the arrangement to stereo PCM, selects an available stereo output, and opens the Java Sound backend. The caller can then use `play()`, `pause()`, `stop()`, query frame position, and close the session. Create/open the session away from the Minecraft UI thread because decoding and offline arrangement rendering are synchronous and can take time.

The first session implementation uses 44.1 kHz, stereo, 16-bit output and a 256-frame requested buffer. Device availability and actual latency depend on the host Java Sound provider. The session currently supports one selected sampler instrument for the entire playlist; it does not yet resolve per-track instrument assignments or process mixer DSP. It decodes referenced samples eagerly, so very large arrangements can require substantial memory. The Studio screen has initial PLAY/PAUSE/STOP controls wired to this session.


## Playback controller and Studio controls

`DawPlaybackController` serializes session creation and play/pause/stop/close operations on a dedicated daemon worker. UI state notifications are dispatched through a caller-provided executor, allowing the client screen to receive status updates on the Minecraft client thread. The Studio screen now exposes PLAY, PAUSE and STOP controls. PLAY uses the first playlist and first sampler instrument in the current document; a project must contain both and the instrument must reference imported samples in the managed project directory. Opening a project or creating a new one resets the previous playback session. Closing the Studio screen requests asynchronous audio shutdown.

This is an initial playback UI, not yet a full transport bar: there is no seek slider, playhead visualization, track/instrument selection dialog, or per-track routing. Opening a session renders the whole selected playlist before playback begins, so large arrangements can have startup delay and memory cost.


## Mixer processing stage

`MixerAudioProcessor` is an initial deterministic stereo DSP primitive. It applies a selected channel's mute/solo eligibility, gain and constant-power pan, then master mute/gain, in place. It clamps output to the normalized range and rejects incomplete stereo frames. The processor is covered by unit tests and is connected to offline single-lane stem and summed master-mix WAV export. Playlist lanes can persist an insert-channel assignment; export applies the selected channel's gain/pan/mute/solo and the master bus gain/mute/solo. Single-lane WAV and stem export use the same graph processor, so configured sends are included in those renders as well. The processor is not connected to the Java Sound render worker or live playback session. Mixer send graph execution is now performed by the offline master-mix renderer: pre-fader sends tap the channel input, post-fader sends tap the gain/pan output, and insert outputs also feed Master at unity. The Master bus is terminal and outgoing Master sends are rejected by the renderer. Effect chains remain separate work; do not treat the current primitive as a complete mixer.
