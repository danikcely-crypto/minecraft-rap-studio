# MRS Project Format — Version 1

The .mcrap extension is a ZIP container with two required UTF-8 JSON entries:

- manifest.json: format version, project UUID, project name, creation timestamp and SHA-256 digest of project.json.
- project.json: the complete DAW document (project, tempo map, MIDI patterns, step patterns, playlists and automation lanes).

The current ProjectArchive implementation writes to a temporary file and atomically replaces the destination where the filesystem supports it. Loading validates the format version and manifest identity before returning a document.

## Safety limits

- At most 16 archive entries.
- At most 64 MiB per entry.
- At most 128 MiB total uncompressed data.
- Duplicate entry names are rejected.
- Absolute paths, backslashes and parent-directory traversal are rejected.
- Unknown entries are rejected until asset support is implemented.

## Compatibility rules

1. Every archive declares a schema version.
2. Entity IDs are stable UUIDs; display names are not identifiers.
3. Unknown required format versions fail with a useful error.
4. Future migrations must write to a new temporary file and preserve the original until validation succeeds.
5. The loader never executes scripts or native plugin binaries while opening.

## Current limitations

Version 1 does not yet embed audio assets, plugin state, waveform previews or backups. The current reader accepts only manifest.json and project.json. Future versions must add assets through explicit allowlisted paths and content hashes.
