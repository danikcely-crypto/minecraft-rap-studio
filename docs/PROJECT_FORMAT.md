# MRS Project Format (draft 0)

The project extension is `.mcrap`. It is a versioned ZIP container, not a raw audio file.

## Planned entries
- `manifest.json`: format version, project UUID, application version and entrypoint.
- `project.json`: tempo, meter, tracks, playlists, patterns, mixer graph and automation.
- `assets/<uuid>.<ext>`: imported audio and generated media.
- `plugins/<uuid>/state.bin`: optional plugin state blobs.
- `previews/`: optional waveforms and thumbnails.

## Compatibility rules
1. Every serialized document declares a schema version.
2. Entity IDs are stable UUIDs; display names are not identifiers.
3. Unknown optional fields are ignored; unknown required features stop loading with a useful error.
4. Migrations write to a new temporary file and preserve the original until validation succeeds.
5. The loader enforces entry count, uncompressed size, path and compression-ratio limits to defend against ZIP bombs and path traversal.
6. A project never executes scripts or native plugin binaries while opening.

This document is a format proposal. The archive serializer and migration engine are not implemented yet.
