package com.danikcely.mrs.core.persistence;

import com.danikcely.mrs.core.project.DawDocument;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Minimal versioned .mcrap archive codec.
 * The current format stores a manifest and the complete DAW document as JSON.
 */
public final class ProjectArchive {
    public static final int FORMAT_VERSION = 1;
    private static final int MAX_ENTRIES = 16;
    private static final int MAX_ENTRY_BYTES = 64 * 1024 * 1024;
    private static final int MAX_TOTAL_BYTES = 128 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    private ProjectArchive() {}

    public static void save(Path destination, DawDocument document) throws IOException {
        if (destination == null || document == null) throw new IllegalArgumentException("Destination and document are required.");
        Path absolute = destination.toAbsolutePath();
        Path parent = absolute.getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".mrs-", ".tmp");
        boolean moved = false;
        try {
            byte[] project = JSON.writeValueAsBytes(document);
            byte[] manifest = JSON.writeValueAsBytes(new Manifest(
                    FORMAT_VERSION,
                    document.project().id().toString(),
                    document.project().name(),
                    sha256(project),
                    Instant.now().toString()
            ));
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                put(zip, "manifest.json", manifest);
                put(zip, "project.json", project);
            }
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    public static DawDocument load(Path source) throws IOException {
        if (source == null) throw new IllegalArgumentException("Source is required.");
        Map<String, byte[]> entries = new HashMap<>();
        Set<String> names = new HashSet<>();
        int totalBytes = 0;
        int count = 0;
        try (InputStream file = Files.newInputStream(source); ZipInputStream zip = new ZipInputStream(file)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > MAX_ENTRIES) throw new IOException("Project archive has too many entries.");
                String name = entry.getName();
                validateEntryName(name);
                if (!names.add(name)) throw new IOException("Duplicate archive entry: " + name);
                if (!name.equals("manifest.json") && !name.equals("project.json"))
                    throw new IOException("Unsupported project archive entry: " + name);
                byte[] bytes = readLimited(zip, MAX_ENTRY_BYTES);
                totalBytes = Math.addExact(totalBytes, bytes.length);
                if (totalBytes > MAX_TOTAL_BYTES) throw new IOException("Project archive exceeds the uncompressed size limit.");
                entries.put(name, bytes);
                zip.closeEntry();
            }
        } catch (ArithmeticException ex) {
            throw new IOException("Project archive size overflow.", ex);
        }

        byte[] manifestBytes = entries.get("manifest.json");
        byte[] projectBytes = entries.get("project.json");
        if (manifestBytes == null || projectBytes == null)
            throw new IOException("Project archive is missing its manifest or document.");

        JsonNode manifest = JSON.readTree(manifestBytes);
        if (manifest.path("formatVersion").asInt(-1) != FORMAT_VERSION)
            throw new IOException("Unsupported .mcrap format version.");
        String expectedHash = manifest.path("projectSha256").asText("");
        if (!sha256(projectBytes).equals(expectedHash))
            throw new IOException("Project document checksum mismatch.");
        DawDocument document = JSON.readValue(projectBytes, DawDocument.class);
        String projectId = manifest.path("projectId").asText("");
        if (!document.project().id().toString().equals(projectId))
            throw new IOException("Manifest project ID does not match the project document.");
        String projectName = manifest.path("projectName").asText("");
        if (!document.project().name().equals(projectName))
            throw new IOException("Manifest project name does not match the project document.");
        return document;
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (output.size() + read > limit) throw new IOException("Archive entry exceeds the size limit.");
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static String sha256(byte[] bytes) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 is unavailable.", ex);
        }
    }

    private static void validateEntryName(String name) throws IOException {
        if (name == null || name.isBlank() || name.startsWith("/") || name.contains("\\")
                || name.equals("..") || name.startsWith("../") || name.contains("/../")
                || name.endsWith("/..")) {
            throw new IOException("Unsafe archive entry path.");
        }
    }

    private record Manifest(int formatVersion, String projectId, String projectName, String projectSha256, String createdAt) {}
}
