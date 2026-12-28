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

- Microphone input capture is available through `MicrophoneRecorder`: it opens the default Java Sound `TargetDataLine`, streams mono 44.1 kHz / 16-bit PCM into a WAV file without buffering the whole take in memory, and finalizes RIFF/data sizes when stopped. The Studio UI runs start/stop off the render/UI thread and writes files to `mrs/recordings`. Input monitoring, loopback capture, device selection, latency measurement and underrun telemetry are not implemented.
- Java Sound device names/indices can change between launches; device IDs are discovery-session identifiers, not persistent hardware identities.
- A render-source exception stops the worker. A future diagnostics surface should expose the failure rather than silently ending playback.
- A production engine still needs a native backend evaluation, platform driver strategy, callback-safe DSP graph and dedicated audio integration tests on Windows, Linux and macOS.

## Output format

AudioRenderSource supplies interleaved normalized float samples. JavaSoundAudioEngine encodes them to the selected signed PCM output format. Offline export is separate: WavFileWriter writes 32-bit IEEE-float, signed PCM16 and packed signed PCM24 WAV, with RIFF size validation and temporary-file replacement. Integer export clips normalized samples to [-1, 1]. Optional deterministic TPDF dither is available through the explicit PCM16_DITHERED and PCM24_DITHERED exporter formats; the existing PCM16/PCM24 methods remain undithered.


## PCM transport

`PcmTransport` is the first playback-control source for a pre-rendered stereo float buffer. It exposes play, pause, stop-to-start, seek, playhead and end-of-buffer state. The desktop output worker observes the source completion signal and exits after writing the final buffer instead of looping forever in silence. It implements `AudioRenderSource`, so it can be supplied directly to `JavaSoundAudioEngine.setRenderSource`. Cursor updates use compare-and-set so a concurrent seek or stop is not blindly overwritten by the render worker. `DawPlaybackRenderer` now bridges a selected `DawDocument` playlist and its MIDI patterns to this transport, while decoded sample PCM is supplied by the caller so decoding and file I/O remain outside the audio worker.

This is deliberately a bounded first transport: it plays a rendered buffer rather than scheduling MIDI events live. The current Playlist renderer has a five-minute limit, so long-form streaming, punch-in recording and live MIDI scheduling remain future work. Loop regions are supported by the PCM transport. Imported audio-asset clips are resampled to the render rate and mixed with MIDI clips; recorded WAV takes can be imported through the Playlist editor, but direct record-to-Playlist is not implemented.


## Managed DAW playback session

`DawAudioSession` owns the desktop playback lifecycle for a selected playlist or the complete arrangement. Full-arrangement playback resolves sampler instruments for MIDI lanes (using the supplied fallback for unassigned MIDI lanes), decodes sampler and audio-clip assets once, renders MIDI and audio clips together, executes the offline mixer graph and opens the Java Sound backend. Audio-only arrangements do not require a sampler instrument. The caller can then use `play()`, `pause()`, `stop()`, query frame position, and close the session. Create/open the session away from the Minecraft UI thread because decoding and offline arrangement rendering are synchronous and can take time.

The first session implementation uses 44.1 kHz, stereo, 16-bit output and a 256-frame requested buffer. Device availability and actual latency depend on the host Java Sound provider. The legacy single-playlist session still supports one selected sampler instrument. The Studio's `PLAY MIX` path uses the full-arrangement session and honors per-lane instruments plus offline mixer gain/pan/mute/solo, sends, EQ, delay and reverb; live callback-safe mixer DSP remains future work. It decodes referenced samples eagerly, so very large arrangements can require substantial memory. The Studio screen has initial PLAY MIX/PAUSE/STOP controls wired to this session.


## Playback controller and Studio controls

`DawPlaybackController` serializes session creation and play/pause/stop/close operations on a dedicated daemon worker. UI state notifications are dispatched through a caller-provided executor, allowing the client screen to receive status updates on the Minecraft client thread. The Studio screen exposes PLAY MIX, PAUSE and STOP controls. PLAY MIX renders the complete arrangement using each lane's assigned instrument and the first project instrument as fallback for unassigned MIDI lanes; audio-only arrangements can play without a sampler instrument, and all referenced files must exist in the managed project directory. Opening a project or creating a new one resets the previous playback session. Closing the Studio screen requests asynchronous audio shutdown.

The transport now displays current/total time, a playhead progress line and Master stereo Peak/RMS bars with peak hold and clipping indication. Clicking the progress line seeks within the pre-rendered PCM buffer. The LOOP control repeats the full arrangement, while the PCM transport API supports arbitrary half-open frame ranges. Controller metric snapshots are polled asynchronously and coalesced to avoid queue growth while a render is busy. Custom loop-range selection, per-insert meters, track/instrument selection dialog and live MIDI scheduling remain future work. Opening a session renders the whole arrangement before playback begins, so large arrangements can have startup delay and memory cost.


## Mixer processing stage

`MixerGraphProcessor` executes the immutable mixer graph and ordered EQ, delay and reverb effect chains during offline WAV rendering. Playlist lanes can be assigned to insert channels; insert output feeds Master at unity, and configured pre-fader sends tap the channel input while post-fader sends tap the gain/pan output. Insert mute/solo, gain/pan and Master mute/gain are applied before writing the final stereo WAV. The same graph processor is used for individual lane WAVs, stems and the summed master mix. Master is a terminal bus; outgoing Master sends are rejected by the renderer.

The graph processor and DSP stages are covered by unit tests for send ordering, pre/post-fader taps, solo/mute behavior, master gain, EQ response, delay echoes, reverb tails and input-buffer immutability. They are not connected to the Java Sound render worker or live playback session. Live mixer DSP, send automation and real-time-safe processing remain future work; do not treat the offline renderer as a complete live mixer.
