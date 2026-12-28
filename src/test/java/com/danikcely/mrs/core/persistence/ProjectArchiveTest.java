package com.danikcely.mrs.core.persistence;

import com.danikcely.mrs.core.project.DawDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ProjectArchiveTest {
    @TempDir Path tempDir;

    @Test void savesAndLoadsDocument() throws IOException {
        var original = DawDocument.empty("Test Beat");
        Path archive = tempDir.resolve("test.mcrap");

        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);

        assertEquals(original.project().id(), loaded.project().id());
        assertEquals(original.project().name(), loaded.project().name());
        assertEquals(original.project().bpm(), loaded.project().bpm());
        assertEquals(original.tempoMap(), loaded.tempoMap());
    }

    @Test void rejectsPathTraversalEntries() throws IOException {
        Path archive = tempDir.resolve("unsafe.mcrap");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("../outside.txt"));
            zip.write("nope".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> ProjectArchive.load(archive));
    }

    @Test void rejectsUnsupportedFormatVersion() throws IOException {
        Path archive = tempDir.resolve("wrong-version.mcrap");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write("{\"formatVersion\":99,\"projectId\":\"x\",\"projectName\":\"x\"}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("project.json"));
            zip.write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> ProjectArchive.load(archive));
    }
}
