package com.danikcely.mrs.core.persistence;

import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Versioned .mcrap archive codec with embedded, checksummed sample assets. */
public final class ProjectArchive {
    public static final int FORMAT_VERSION = 1;
    private static final int MAX_ENTRIES = 1024;
    private static final int MAX_ENTRY_BYTES = 512 * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 512L * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    private ProjectArchive() {}

    public static void save(Path destination, DawDocument document) throws IOException {
        if (destination == null || document == null)
            throw new IllegalArgumentException("Destination and document are required.");
        Path absolute = destination.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent == null) throw new IOException("Project archive needs a parent directory.");
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".mrs-", ".tmp");
        boolean moved = false;
        try {
            byte[] project = JSON.writeValueAsBytes(document);
            byte[] manifest = JSON.writeValueAsBytes(new Manifest(FORMAT_VERSION,
                    document.project().id().toString(), document.project().name(),
                    sha256(project), Instant.now().toString()));
            long total = (long) project.length + manifest.length;
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                put(zip, "manifest.json", manifest);
                put(zip, "project.json", project);
                Set<String> names = new HashSet<>();
                for (SampleAsset asset : document.sampleLibrary().assets()) {
                    String entryName = validateSamplePath(asset.relativePath());
                    if (!names.add(entryName)) throw new IOException("Duplicate sample path: " + entryName);
                    Path samplePath = parent.resolve(entryName).normalize();
                    if (!samplePath.startsWith(parent)) throw new IOException("Sample path escapes project directory.");
                    if (!Files.isRegularFile(samplePath)) throw new IOException("Missing sample asset: " + entryName);
                    long size = Files.size(samplePath);
                    if (size <= 0 || size > MAX_ENTRY_BYTES || total + size > MAX_TOTAL_BYTES)
                        throw new IOException("Sample assets exceed .mcrap archive size limits.");
                    byte[] sampleBytes = Files.readAllBytes(samplePath);
                    if (!sha256(sampleBytes).equalsIgnoreCase(asset.sha256()))
                        throw new IOException("Sample checksum mismatch before save: " + entryName);
                    put(zip, entryName, sampleBytes);
                    total += sampleBytes.length;
                }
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
        Path absolute = source.toAbsolutePath().normalize();
        Path root = absolute.getParent();
        if (root == null) throw new IOException("Project archive needs a parent directory.");
        Map<String, byte[]> entries = new HashMap<>();
        Set<String> names = new HashSet<>();
        long totalBytes = 0;
        int count = 0;
        try (InputStream file = Files.newInputStream(absolute); ZipInputStream zip = new ZipInputStream(file)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > MAX_ENTRIES) throw new IOException("Project archive has too many entries.");
                String name = entry.getName();
                validateEntryName(name);
                if (!names.add(name)) throw new IOException("Duplicate archive entry: " + name);
                if (!name.equals("manifest.json") && !name.equals("project.json") && !name.startsWith("samples/"))
                    throw new IOException("Unsupported project archive entry: " + name);
                byte[] bytes = readLimited(zip, MAX_ENTRY_BYTES);
                totalBytes += bytes.length;
                if (totalBytes > MAX_TOTAL_BYTES) throw new IOException("Project archive exceeds the uncompressed size limit.");
                entries.put(name, bytes);
                zip.closeEntry();
            }
        }

        byte[] manifestBytes = entries.get("manifest.json");
        byte[] projectBytes = entries.get("project.json");
        if (manifestBytes == null || projectBytes == null)
            throw new IOException("Project archive is missing its manifest or document.");
        JsonNode manifest = JSON.readTree(manifestBytes);
        if (manifest.path("formatVersion").asInt(-1) != FORMAT_VERSION)
            throw new IOException("Unsupported .mcrap format version.");
        if (!sha256(projectBytes).equals(manifest.path("projectSha256").asText("")))
            throw new IOException("Project document checksum mismatch.");
        DawDocument document = JSON.readValue(projectBytes, DawDocument.class);
        if (!document.project().id().toString().equals(manifest.path("projectId").asText("")))
            throw new IOException("Manifest project ID does not match the project document.");
        if (!document.project().name().equals(manifest.path("projectName").asText("")))
            throw new IOException("Manifest project name does not match the project document.");

        Set<String> expectedSamples = new HashSet<>();
        for (SampleAsset asset : document.sampleLibrary().assets()) {
            String entryName = validateSamplePath(asset.relativePath());
            if (!expectedSamples.add(entryName)) throw new IOException("Duplicate sample asset path.");
            byte[] bytes = entries.get(entryName);
            if (bytes == null) throw new IOException("Project archive is missing sample asset: " + entryName);
            if (!sha256(bytes).equalsIgnoreCase(asset.sha256()))
                throw new IOException("Sample checksum mismatch: " + entryName);
        }
        for (String name : entries.keySet()) {
            if (name.startsWith("samples/") && !expectedSamples.contains(name))
                throw new IOException("Archive contains an unreferenced sample asset: " + name);
        }
        for (String name : expectedSamples) restoreSample(root, name, entries.get(name));
        return document;
    }

    private static void restoreSample(Path root, String name, byte[] bytes) throws IOException {
        Path destination = root.resolve(name).normalize();
        if (!destination.startsWith(root)) throw new IOException("Sample extraction path escapes project directory.");
        if (Files.isSymbolicLink(root.resolve("samples")))
            throw new IOException("Project samples directory cannot be a symbolic link.");
        Files.createDirectories(destination.getParent());
        Path temporary = Files.createTempFile(destination.getParent(), ".mrs-sample-", ".tmp");
        boolean moved = false;
        try {
            Files.write(temporary, bytes);
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    private static String validateSamplePath(String name) throws IOException {
        validateEntryName(name);
        if (!name.startsWith("samples/") || name.length() <= "samples/".length()
                || name.substring("samples/".length()).contains("/"))
            throw new IOException("Sample assets must be direct children of the samples/ directory.");
        return name;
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
            if ((long) output.size() + read > limit) throw new IOException("Archive entry exceeds the size limit.");
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static String sha256(byte[] bytes) throws IOException {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 is unavailable.", exception);
        }
    }

    private static void validateEntryName(String name) throws IOException {
        if (name == null || name.isBlank() || name.startsWith("/") || name.contains("\\")
                || name.equals("..") || name.startsWith("../") || name.contains("/../")
                || name.endsWith("/..") || name.contains("//")) {
            throw new IOException("Unsafe archive entry path.");
        }
    }

    private record Manifest(int formatVersion, String projectId, String projectName,
                            String projectSha256, String createdAt) {}
}
