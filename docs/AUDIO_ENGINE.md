# Audio Engine Boundary

MRS keeps music-production audio separate from Minecraft's positional sound system.

## Current implementation

- **DAW core:** immutable project/document state, MIDI patterns, step patterns, playlists, tempo maps, automation lanes, sampler instruments and mixer state.
- **Rendering:** playlist rendering combines MIDI sampler voices and imported audio clips into stereo PCM buffers. The offline mixer graph applies insert/master effect chains, faders, pan, mute/solo and pre/post-fader sends.
- **Mixer workflow:** the Mixer screen has an idempotent one-key Vocal Chain starter (gate, rumble-cut high-pass, low-mid EQ, compressor, de-esser and light saturation). It inserts only missing effect types at the closest stage boundaries, while preserving all existing effect settings and their relative order. A separate Master Chain shortcut adds a gentle glue compressor followed by a true-peak limiter, retaining existing Master effects and inserting missing stages in signal order.
- **Built-in mixer effects:** parametric peaking EQ with adjustable center frequency, gain and Q/bandwidth, low/high shelving EQ, high-pass, delay and reverb, plus stereo chorus, stereo-phase tremolo, auto-pan, mid/side stereo width, a stereo-linked 4x-interpolated true-peak limiter with adjustable 0.1–10 ms offline look-ahead and a DC blocker, plus a stereo-linked compressor with threshold, ratio, attack and release controls, and a hysteretic stereo noise gate with threshold, hysteresis, attack and release controls, soft-clip saturation with drive/bias/output trim, and a sample-and-hold bitcrusher with bit-depth and rate reduction, plus a split-band stereo-linked vocal de-esser with adjustable split frequency, threshold, reduction and release. Effects are ordered per insert/master bus, can be enabled or bypassed, and expose wet/depth/rate/width controls; the limiter exposes ceiling and release controls in the Mixer screen. Chorus/tremolo/width are rendered by the same offline mixer graph used by playback and export.
- **Automation:** mixer volume and pan automation are evaluated against the project tempo map during playback rendering and WAV export. Supported target keys are created with `MixerAutomation.targetKey(channelId, parameter)`.
- **Playback:** `DawPlaybackRenderer` creates a rendered transport buffer and `JavaSoundAudioEngine` sends it to the local audio device. Playback session setup and device operations are kept off the Minecraft client thread by `DawPlaybackController`.
- **Recording:** `MicrophoneRecorder` captures local microphone input to WAV and the Studio workflow imports completed takes into the arrangement.
- **Export:** WAV Float32, PCM16/24 (including dithered integer output), MIDI session export and per-lane WAV stems are available in the current code.

The current renderer is primarily **offline/buffer-based**: it renders the arrangement before handing PCM to the Java Sound playback layer. It is not yet a low-latency, continuously streaming DAW engine. The current effect graph is a built-in processor chain, not a VST3 host.

## Planned layers

- A real-time-safe streaming DSP engine with bounded processing and predictable callback behavior.
- Device discovery, explicit input/output selection, buffer-size negotiation and latency monitoring.
- A plugin host for VST3 on the local client, subject to licensing and platform packaging.
- Expanded effect and instrument processing, plus additional export encoders.

## Real-time safety

The eventual audio callback must not allocate unpredictably, wait on locks, access disk, call network APIs or touch UI state. Project changes should be transferred as immutable snapshots or bounded real-time-safe events. The current pre-rendered transport avoids doing project rendering inside the device callback, but it does not provide live low-latency editing of the audio graph.
