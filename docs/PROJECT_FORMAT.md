# MRS Project Format — Version 1

The `.mcrap` extension is a ZIP container containing:

- `manifest.json`: format version, project UUID, project name, creation timestamp and SHA-256 digest of `project.json`.
- `project.json`: the complete DAW document, including project metadata, tempo map, MIDI patterns, step patterns, playlists (including optional per-lane sampler instrument UUIDs and mixer insert UUIDs), automation, mixer channels and their ordered EQ/Delay/Reverb effect chains, sends, and sample-library metadata.
- `samples/<generated-name>.<ext>`: every referenced sample asset, stored as its original imported file bytes.

## Save and load behavior

- Saving writes a temporary archive in the destination directory and replaces the destination atomically where supported.
- The archive writer verifies each sample's SHA-256 before embedding it.
- Loading validates the manifest version, project identity and project JSON checksum.
- Every sample referenced by the document must exist in the archive and match its recorded SHA-256.
- Validated samples are restored to the `samples/` directory beside the archive, preserving the relative paths stored in the document.
- Unreferenced sample entries and unsupported archive entries are rejected.

## Safety limits

- At most 1,024 ZIP entries.
- At most 512 MiB per uncompressed entry.
- At most 512 MiB total uncompressed archive data.
- Duplicate entry names are rejected.
- Absolute paths, backslashes, empty path segments and parent-directory traversal are rejected.
- Sample assets must be direct children of the allowlisted `samples/` directory.
- Symbolic-link sample directories are rejected during restore.
- The loader never executes scripts or native plugin binaries while opening.

## Compatibility rules

1. Every archive declares a schema version.
2. Entity IDs are stable UUIDs; display names are not identifiers. Playlist instrument assignments reference sampler instrument UUIDs; absent assignments use the caller's default instrument. Mixer effect chains preserve their list order; archives created before the optional `effects` field was introduced load with an empty chain.
3. Unknown required format versions fail with a useful error.
4. Future migrations must write to a new temporary file and preserve the original until validation succeeds.
5. Future asset types must use explicit allowlisted paths and content hashes.

## Current limitations

Version 1 embeds imported sample files, but does not embed plugin binaries/state, waveform caches, backups or external media references. Archive I/O currently buffers individual entries in memory; streaming large-project support, migration tooling and recovery from interrupted/corrupt archives remain future work.
