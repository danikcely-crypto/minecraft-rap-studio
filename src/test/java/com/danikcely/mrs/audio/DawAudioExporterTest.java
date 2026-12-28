package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.mixer.MixerChannel;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.automation.AutomationPoint;
import com.danikcely.mrs.core.automation.CurveType;
import com.danikcely.mrs.core.mixer.MixerAutomation;
import com.danikcely.mrs.core.sampler.SampleImporter;
import com.danikcely.mrs.core.sampler.SampleRegion;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DawAudioExporterTest {
    @TempDir Path directory;

    @Test void refusesToCreateAnEmptyWaveForAnEmptyPlaylist() {
        UUID playlistId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        DawDocument document = DawDocument.empty("Export test")
                .addPlaylist(new Playlist(playlistId, "Main", List.of()))
                .addSamplerInstrument(new SamplerInstrument(instrumentId, "Default", List.of()));

        IOException error = assertThrows(IOException.class, () -> DawAudioExporter.exportPlaylist(
                document, playlistId, instrumentId, directory.resolve("project"), directory.resolve("out.wav")));
        assertTrue(error.getMessage().contains("no audible clips"));
        assertFalse(directory.resolve("out.wav").toFile().exists());
    }

    @Test void exportsAudioOnlyPlaylistAndMasterMixWithoutSamplerInstrument() throws Exception {
        Path projectDirectory = directory.resolve("audio-project");
        Files.createDirectories(projectDirectory);
        Path source = directory.resolve("vocal.wav");
        AudioFormat format = new AudioFormat(44100, 16, 1, true, false);
        byte[] pcm = new byte[44100 * 2];
        for (int i = 0; i < 44100; i++) {
            short sample = (short) (Math.sin(i * 2.0 * Math.PI * 330.0 / 44100.0) * 8000);
            pcm[i * 2] = (byte) sample;
            pcm[i * 2 + 1] = (byte) (sample >>> 8);
        }
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 44100)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }
        var asset = SampleImporter.importFile(source, projectDirectory, "Vocal take");
        UUID playlistId = UUID.randomUUID();
        DawDocument document = DawDocument.empty("Audio export")
                .addSampleAsset(asset)
                .addPlaylist(new Playlist(playlistId, "Vocals", List.of()))
                .addAudioClip(playlistId, asset.id(), 0, 0, 2240);

        Path lane = DawAudioExporter.exportPlaylist(document, playlistId, null,
                projectDirectory, directory.resolve("audio-exports/vocals.wav"));
        Path master = DawAudioExporter.exportMasterMix(document, null,
                projectDirectory, directory.resolve("audio-exports/master.wav"));

        assertTrue(Files.size(lane) > 44);
        assertEquals(Files.size(lane), Files.size(master));
        assertEquals(2, Short.toUnsignedInt(ByteBuffer.wrap(Files.readAllBytes(lane))
                .order(ByteOrder.LITTLE_ENDIAN).getShort(22)));

        UUID masterId = document.mixerState().masterChannelId();
        AutomationLane masterVolume = new AutomationLane(UUID.randomUUID(), "Master volume",
                MixerAutomation.targetKey(masterId, MixerAutomation.Parameter.VOLUME), CurveType.STEP,
                List.of(new AutomationPoint(0, 0.5)));
        DawDocument automated = document.addAutomationLane(masterVolume);
        Path automatedLane = DawAudioExporter.exportPlaylist(automated, playlistId, null,
                projectDirectory, directory.resolve("audio-exports/automated-vocals.wav"));
        Path automatedMaster = DawAudioExporter.exportMasterMix(automated, null,
                projectDirectory, directory.resolve("audio-exports/automated-master.wav"));
        assertEquals(peakFloat32(lane) * 0.5f, peakFloat32(automatedLane), 0.0001f,
                "Playlist WAV export must apply automation at the assigned mixer channel");
        assertEquals(peakFloat32(master) * 0.5f, peakFloat32(automatedMaster), 0.0001f,
                "Master WAV export must apply automation on the master bus");
        Path stemDirectory = directory.resolve("audio-exports/stems");
        List<Path> stems = DawAudioExporter.exportStems(document, null, projectDirectory, stemDirectory);
        assertEquals(1, stems.size());
        assertTrue(Files.isRegularFile(stemDirectory.resolve("stems_manifest.csv")));
    }

    @Test void rendersPlaylistToStereoFloatWave() throws Exception {
        Path projectDirectory = directory.resolve("project");
        Files.createDirectories(projectDirectory);
        Path source = directory.resolve("tone.wav");
        AudioFormat format = new AudioFormat(44100, 16, 1, true, false);
        byte[] pcm = new byte[4410 * format.getFrameSize()];
        for (int frame = 0; frame < 4410; frame++) {
            short sample = (short) (Math.sin(frame * 2.0 * Math.PI * 220.0 / 44100.0) * 12000);
            pcm[frame * 2] = (byte) sample;
            pcm[frame * 2 + 1] = (byte) (sample >>> 8);
        }
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 4410)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }

        var asset = SampleImporter.importFile(source, projectDirectory, "Tone");
        UUID instrumentId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), asset.id(), 60, 0, 127,
                1, 127, 1.0, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(instrumentId, "Lead", List.of(region));
        UUID patternId = UUID.randomUUID();
        var note = new MidiNote(UUID.randomUUID(), 60, 110, 0, 0, 960);
        var pattern = new MidiPattern(patternId, "Phrase", 960, List.of(note));
        UUID playlistId = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), patternId, 0, 960, 1.0, false);
        var playlist = new Playlist(playlistId, "Main", List.of(clip));
        var document = DawDocument.empty("Export test")
                .addSampleAsset(asset)
                .addSamplerInstrument(instrument)
                .addMidiPattern(pattern)
                .addPlaylist(playlist);

        Path output = DawAudioExporter.exportPlaylist(document, playlistId, instrumentId,
                projectDirectory, directory.resolve("exports/beat.wav"));
        assertTrue(Files.isRegularFile(output));
        byte[] wave = Files.readAllBytes(output);
        assertTrue(wave.length > 44);
        assertEquals("RIFF", new String(wave, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(3, Short.toUnsignedInt(ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN).getShort(20)));
        assertEquals(2, Short.toUnsignedInt(ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN).getShort(22)));
        assertEquals(44100, ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN).getInt(24));

        Path pcm24 = directory.resolve("exports/beat-24.wav");
        DawAudioExporter.exportPlaylist(document, playlistId, instrumentId, projectDirectory,
                pcm24, DawAudioExporter.WavFormat.PCM24);
        byte[] integerWave = Files.readAllBytes(pcm24);
        assertEquals(1, Short.toUnsignedInt(ByteBuffer.wrap(integerWave)
                .order(ByteOrder.LITTLE_ENDIAN).getShort(20)));
        assertEquals(24, Short.toUnsignedInt(ByteBuffer.wrap(integerWave)
                .order(ByteOrder.LITTLE_ENDIAN).getShort(34)));

        Path dithered16 = directory.resolve("exports/beat-dithered-16.wav");
        DawAudioExporter.exportPlaylist(document, playlistId, instrumentId, projectDirectory,
                dithered16, DawAudioExporter.WavFormat.PCM16_DITHERED);
        byte[] dithered16Wave = Files.readAllBytes(dithered16);
        assertEquals(16, Short.toUnsignedInt(ByteBuffer.wrap(dithered16Wave)
                .order(ByteOrder.LITTLE_ENDIAN).getShort(34)));

        Path dithered24 = directory.resolve("exports/beat-dithered-24.wav");
        DawAudioExporter.exportPlaylist(document, playlistId, instrumentId, projectDirectory,
                dithered24, DawAudioExporter.WavFormat.PCM24_DITHERED);
        byte[] dithered24Wave = Files.readAllBytes(dithered24);
        assertEquals(24, Short.toUnsignedInt(ByteBuffer.wrap(dithered24Wave)
                .order(ByteOrder.LITTLE_ENDIAN).getShort(34)));

        Path masterMix = directory.resolve("exports/master-mix.wav");
        DawAudioExporter.exportMasterMix(document, instrumentId, projectDirectory, masterMix);
        assertEquals(peakFloat32(output), peakFloat32(masterMix), 0.0001f,
                "A one-lane master mix should match its direct-to-master lane export");

        DawDocument doubled = document.addPlaylist(new Playlist(UUID.randomUUID(), "Second lane", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 0, 960, 1.0, false))));
        Path doubledMix = directory.resolve("exports/doubled-mix.wav");
        DawAudioExporter.exportMasterMix(doubled, instrumentId, projectDirectory, doubledMix);
        assertEquals(peakFloat32(output) * 2.0f, peakFloat32(doubledMix), 0.001f,
                "Master mix must sum simultaneous Playlist lanes");

        UUID insertId = UUID.randomUUID();
        MixerChannel insert = new MixerChannel(insertId, "Insert 1", 0.25, 0,
                false, false, List.of());
        DawDocument routed = document.withMixerState(document.mixerState().addChannel(insert))
                .replacePlaylist(playlist.withMixerChannel(insertId));
        Path routedMix = directory.resolve("exports/routed-mix.wav");
        DawAudioExporter.exportMasterMix(routed, instrumentId, projectDirectory, routedMix);
        assertEquals(peakFloat32(output) * 0.25f, peakFloat32(routedMix), 0.001f,
                "Master mix must apply the assigned insert channel gain");

        UUID returnId = UUID.randomUUID();
        MixerChannel returnChannel = new MixerChannel(returnId, "Delay Return", 1, 0,
                false, false, List.of());
        MixerChannel sendingInsert = new MixerChannel(insertId, "Send Insert", 0.25, 0,
                false, false, List.of(new com.danikcely.mrs.core.mixer.MixerSend(returnId, 0.5, true)));
        DawDocument withSend = document.withMixerState(document.mixerState()
                .addChannel(returnChannel).addChannel(sendingInsert))
                .replacePlaylist(playlist.withMixerChannel(insertId));
        Path sentMix = directory.resolve("exports/sent-mix.wav");
        DawAudioExporter.exportMasterMix(withSend, instrumentId, projectDirectory, sentMix);
        assertEquals(peakFloat32(output) * 0.75f, peakFloat32(sentMix), 0.002f,
                "Pre-fader send should add a parallel return to the insert's dry Master output");
    }


    @Test void exportsAudiblePlaylistLanesAsSeparateStemFiles() throws Exception {
        Path projectDirectory = directory.resolve("stem-project");
        Files.createDirectories(projectDirectory);
        Path source = directory.resolve("stem-tone.wav");
        AudioFormat format = new AudioFormat(44100, 16, 1, true, false);
        byte[] pcm = new byte[4410 * format.getFrameSize()];
        for (int frame = 0; frame < 4410; frame++) {
            short sample = (short) (Math.sin(frame * 2.0 * Math.PI * 220.0 / 44100.0) * 10000);
            pcm[frame * 2] = (byte) sample;
            pcm[frame * 2 + 1] = (byte) (sample >>> 8);
        }
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 4410)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }
        var asset = SampleImporter.importFile(source, projectDirectory, "Tone");
        UUID instrumentId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), asset.id(), 60, 0, 127,
                1, 127, 1.0, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(instrumentId, "Lead", List.of(region));
        UUID bassInstrumentId = UUID.randomUUID();
        var bassRegion = new SampleRegion(UUID.randomUUID(), asset.id(), 60, 0, 127,
                1, 127, 0.25, 0, false, 0, 0, false);
        var bassInstrument = new SamplerInstrument(bassInstrumentId, "Bass", List.of(bassRegion));
        UUID patternId = UUID.randomUUID();
        var pattern = new MidiPattern(patternId, "Phrase", 960, List.of(
                new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 480)));
        var first = new Playlist(UUID.randomUUID(), "Lead lane", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 0, 960, 1.0, false)));
        var second = new Playlist(UUID.randomUUID(), "Bass, \"lane\"", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 960, 960, 1.0, false)))
                .withInstrument(bassInstrumentId);
        var silent = new Playlist(UUID.randomUUID(), "Muted lane", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 0, 960, 1.0, true)));
        var document = DawDocument.empty("Stem export")
                .addSampleAsset(asset).addSamplerInstrument(instrument).addSamplerInstrument(bassInstrument).addMidiPattern(pattern)
                .addPlaylist(first).addPlaylist(second).addPlaylist(silent);
        UUID mutedInsertId = UUID.randomUUID();
        MixerChannel mutedInsert = new MixerChannel(mutedInsertId, "Muted Insert", 1, 0,
                true, false, List.of());
        Playlist mixerMutedLane = new Playlist(UUID.randomUUID(), "Mixer muted lane", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 1920, 960, 1.0, false)))
                .withMixerChannel(mutedInsertId);
        document = document.withMixerState(document.mixerState().addChannel(mutedInsert))
                .addPlaylist(mixerMutedLane);

        var stems = DawAudioExporter.exportStems(document, instrumentId, projectDirectory,
                directory.resolve("stems"));
        assertEquals(2, stems.size());
        assertTrue(Files.isRegularFile(directory.resolve("stems/Lead_lane.wav")));
        assertTrue(Files.isRegularFile(directory.resolve("stems/Bass___lane_.wav")));
        String manifest = Files.readString(directory.resolve("stems/stems_manifest.csv"));
        assertTrue(manifest.contains("Bass___lane_.wav"));
        assertTrue(manifest.contains("\"Bass, \"\"lane\"\"\""), "CSV must quote commas and escape embedded quotes");
        assertTrue(manifest.contains("FLOAT32"));
        assertFalse(Files.exists(directory.resolve("stems/Muted_lane.wav")));
        assertFalse(Files.exists(directory.resolve("stems/Mixer_muted_lane.wav")),
                "Mixer-muted lanes should not produce silent stem files");
        float leadPeak = peakFloat32(directory.resolve("stems/Lead_lane.wav"));
        float bassPeak = peakFloat32(directory.resolve("stems/Bass___lane_.wav"));
        assertTrue(bassPeak > 0.0f && bassPeak < leadPeak * 0.4f,
                "Bass stem must use its assigned lower-gain instrument");
    }

    private static float peakFloat32(Path waveFile) throws IOException {
        byte[] bytes = Files.readAllBytes(waveFile);
        ByteBuffer pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        float peak = 0.0f;
        for (int offset = 44; offset + 4 <= bytes.length; offset += 4) {
            peak = Math.max(peak, Math.abs(pcm.getFloat(offset)));
        }
        return peak;
    }

    @Test void rejectsUnknownPlaylist() {
        UUID instrumentId = UUID.randomUUID();
        DawDocument document = DawDocument.empty("Export test")
                .addSamplerInstrument(new SamplerInstrument(instrumentId, "Default", List.of()));
        assertThrows(IllegalArgumentException.class, () -> DawAudioExporter.exportPlaylist(
                document, UUID.randomUUID(), instrumentId, directory, directory.resolve("out.wav")));
    }
}
