package com.danikcely.mrs.core.sampler;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Imports audio into a project's managed sample directory.
 * Decoding/metadata support is provided by installed Java Sound providers; no provider is assumed for every codec.
 */
public final class SampleImporter {
    public static final long MAX_SOURCE_BYTES = 512L * 1024 * 1024;

    private SampleImporter() {}

    public static SampleAsset importFile(Path source, Path projectDirectory, String displayName) throws IOException {
        if (source == null || projectDirectory == null) throw new IllegalArgumentException("Source and project directory are required.");
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException("Sample name cannot be blank.");
        Path input = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(input)) throw new IOException("Sample source is not a regular file.");
        long size = Files.size(input);
        if (size <= 0 || size > MAX_SOURCE_BYTES) throw new IOException("Sample file must be between 1 byte and 512 MiB.");

        SampleFormat format = formatFor(input);
        AudioFileFormat fileFormat;
        try {
            fileFormat = AudioSystem.getAudioFileFormat(input.toFile());
        } catch (UnsupportedAudioFileException exception) {
            throw new IOException("No installed audio provider recognizes this sample format.", exception);
        }
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(input.toFile())) {
            var audioFormat = audio.getFormat();
            int sampleRate = Math.round(audioFormat.getSampleRate());
            int channels = audioFormat.getChannels();
            long frames = audio.getFrameLength();
            if (frames <= 0 || frames == AudioSystem.NOT_SPECIFIED)
                throw new IOException("Sample duration is unknown; this importer currently requires a known frame count.");
            if (!Float.isFinite(audioFormat.getSampleRate()) || sampleRate < 8000 || sampleRate > 384000)
                throw new IOException("Unsupported sample rate: " + audioFormat.getSampleRate());
            if (channels < 1 || channels > 8) throw new IOException("Unsupported channel count: " + channels);

            UUID id = UUID.randomUUID();
            String extension = extensionFor(format);
            Path root = projectDirectory.toAbsolutePath().normalize();
            Path sampleDirectory = root.resolve("samples").normalize();
            if (!sampleDirectory.startsWith(root)) throw new IOException("Invalid project sample directory.");
            Files.createDirectories(sampleDirectory);
            Path destination = sampleDirectory.resolve(id + "." + extension).normalize();
            if (!destination.startsWith(sampleDirectory)) throw new IOException("Invalid generated sample path.");
            boolean copied = false;
            try {
                Files.copy(input, destination, StandardCopyOption.COPY_ATTRIBUTES);
                copied = true;
                String checksum = sha256(destination);
                return new SampleAsset(id, displayName.trim(), "samples/" + id + "." + extension,
                        format, sampleRate, channels, frames, checksum);
            } finally {
                if (!copied) Files.deleteIfExists(destination);
            }
        } catch (UnsupportedAudioFileException exception) {
            throw new IOException("No installed audio decoder can read this sample.", exception);
        }
    }

    private static SampleFormat formatFor(Path path) throws IOException {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) throw new IOException("Sample file must have a recognized extension.");
        return switch (name.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "wav", "wave" -> SampleFormat.WAV;
            case "flac" -> SampleFormat.FLAC;
            case "mp3" -> SampleFormat.MP3;
            case "ogg" -> SampleFormat.OGG;
            case "aif", "aiff" -> SampleFormat.AIFF;
            case "m4a" -> SampleFormat.M4A;
            case "aac" -> SampleFormat.AAC;
            case "opus" -> SampleFormat.OPUS;
            case "wma" -> SampleFormat.WMA;
            default -> throw new IOException("Unsupported sample file extension.");
        };
    }

    private static String extensionFor(SampleFormat format) {
        return switch (format) {
            case WAV -> "wav";
            case FLAC -> "flac";
            case MP3 -> "mp3";
            case OGG -> "ogg";
            case AIFF -> "aiff";
            case M4A -> "m4a";
            case AAC -> "aac";
            case OPUS -> "opus";
            case WMA -> "wma";
        };
    }

    private static String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable.", exception);
        }
    }
}
