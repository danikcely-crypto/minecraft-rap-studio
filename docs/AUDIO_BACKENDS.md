# Desktop audio output

## Current backend

The first desktop output backend uses the Java Sound API and writes signed little-endian PCM to a system output device. It is intentionally an initial compatibility backend, not the final low-latency engine.

- Device discovery enumerates output-capable Java Sound mixers.
- Output supports mono/stereo, 16/24/32-bit signed PCM and 44.1/48/96 kHz through the shared format specification.
- Buffer sizes are powers of two from 16 to 2048 frames. Actual device support can be narrower; opening a device can fail when its driver does not support the requested format.
- Rendering runs on a dedicated daemon thread and feeds a SourceDataLine.
- The render source must not perform disk, network or UI operations. It should produce the requested frame count quickly and predictably.
- The backend converts normalized float samples to signed PCM. It is not a VST host and does not provide ASIO-specific low-latency guarantees.

## Current limitations

- The renderer currently has no lock-free command queue, device hot-swap policy, input capture, loopback capture, latency measurement or underrun telemetry.
- Java Sound device names/indices can change between launches; device IDs are discovery-session identifiers, not persistent hardware identities.
- A render-source exception stops the worker. A future diagnostics surface should expose the failure rather than silently ending playback.
- A production engine still needs a native backend evaluation, platform driver strategy, callback-safe DSP graph and dedicated audio integration tests on Windows, Linux and macOS.

## Output format

AudioRenderSource supplies interleaved normalized float samples. JavaSoundAudioEngine encodes them to the selected signed PCM output format. Offline export is separate: WavFileWriter writes 32-bit IEEE-float WAV, with RIFF size validation and temporary-file replacement.


## PCM transport

`PcmTransport` is the first playback-control source for a pre-rendered stereo float buffer. It exposes play, pause, stop-to-start, seek, playhead and end-of-buffer state. It implements `AudioRenderSource`, so it can be supplied directly to `JavaSoundAudioEngine.setRenderSource`. Cursor updates use compare-and-set so a concurrent seek or stop is not blindly overwritten by the render worker. `DawPlaybackRenderer` now bridges a selected `DawDocument` playlist and its MIDI patterns to this transport, while decoded sample PCM is supplied by the caller so decoding and file I/O remain outside the audio worker.

This is deliberately a bounded first transport: it plays a rendered buffer rather than scheduling MIDI events live. The current Playlist renderer has a five-minute limit, so long-form streaming, loop regions, punch-in recording, live MIDI scheduling and direct StudioScreen Play/Pause/Stop integration remain future work.
