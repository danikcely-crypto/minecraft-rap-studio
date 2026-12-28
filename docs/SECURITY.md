# Security Model

- Treat imported audio, project archives, metadata and marketplace packages as untrusted input.
- Enforce size, duration, codec and decompression limits before decoding.
- Validate archive paths and reject traversal, duplicate entries and excessive compression ratios.
- Never execute project scripts during project loading.
- Native VST3 plugins are local native code and must be treated as trusted software; the project loader cannot sandbox them.
- Multiplayer servers validate permissions and every project mutation.
- Apply rate limits and payload limits to network endpoints.
- Keep secrets out of the repository; use CI secret storage for release credentials.
