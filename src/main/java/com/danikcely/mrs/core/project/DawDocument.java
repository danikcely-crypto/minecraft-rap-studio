package com.danikcely.mrs.core.project;

import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.mixer.MixerState;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleLibrary;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.VocalComping;
import com.danikcely.mrs.core.sequencer.StepPattern;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.List;
import java.util.Objects;

/** Aggregate DAW document. Persistence and migration are handled by a separate project service. */
public record DawDocument(StudioProject project, TempoMap tempoMap, List<MidiPattern> midiPatterns,
                          List<StepPattern> stepPatterns, List<Playlist> playlists,
                          List<AutomationLane> automationLanes, MixerState mixerState, SampleLibrary sampleLibrary) {
    public DawDocument {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(tempoMap, "tempoMap");
        Objects.requireNonNull(midiPatterns, "midiPatterns");
        Objects.requireNonNull(stepPatterns, "stepPatterns");
        Objects.requireNonNull(playlists, "playlists");
        Objects.requireNonNull(automationLanes, "automationLanes");
        if (mixerState == null) mixerState = MixerState.empty();
        if (sampleLibrary == null) sampleLibrary = SampleLibrary.empty();
        if (tempoMap.changes().getFirst().bpm() != project.bpm())
            throw new IllegalArgumentException("Initial tempo map BPM must match project BPM.");
        midiPatterns = List.copyOf(midiPatterns);
        stepPatterns = List.copyOf(stepPatterns);
        playlists = List.copyOf(playlists);
        automationLanes = List.copyOf(automationLanes);
        for (Playlist playlist : playlists) {
            if (playlist.instrumentId() != null
                    && sampleLibrary.instruments().stream().noneMatch(item -> item.id().equals(playlist.instrumentId()))) {
                throw new IllegalArgumentException("Playlist references missing sampler instrument: "
                        + playlist.instrumentId());
            }
            if (playlist.mixerChannelId() != null
                    && mixerState.channels().stream().noneMatch(channel -> channel.id().equals(playlist.mixerChannelId()))) {
                throw new IllegalArgumentException("Playlist references missing mixer channel: "
                        + playlist.mixerChannelId());
            }
            if (playlist.mixerChannelId() != null
                    && playlist.mixerChannelId().equals(mixerState.masterChannelId())) {
                throw new IllegalArgumentException("Use a null mixer channel assignment to route directly to Master.");
            }
        }
    }

    public DawDocument(StudioProject project, TempoMap tempoMap, List<MidiPattern> midiPatterns,
                       List<StepPattern> stepPatterns, List<Playlist> playlists,
                       List<AutomationLane> automationLanes, MixerState mixerState) {
        this(project, tempoMap, midiPatterns, stepPatterns, playlists, automationLanes,
                mixerState, SampleLibrary.empty());
    }

    public DawDocument(StudioProject project, TempoMap tempoMap, List<MidiPattern> midiPatterns,
                       List<StepPattern> stepPatterns, List<Playlist> playlists,
                       List<AutomationLane> automationLanes) {
        this(project, tempoMap, midiPatterns, stepPatterns, playlists, automationLanes,
                MixerState.empty(), SampleLibrary.empty());
    }

    public static DawDocument empty(String name) {
        StudioProject project = StudioProject.createEmpty(name);
        return new DawDocument(project, TempoMap.constant(project.bpm()), List.of(), List.of(), List.of(), List.of());
    }

    public DawDocument addMidiPattern(MidiPattern pattern) {
        Objects.requireNonNull(pattern, "pattern");
        if (midiPatterns.stream().anyMatch(existing -> existing.id().equals(pattern.id())))
            throw new IllegalArgumentException("MIDI pattern already exists: " + pattern.id());
        var updated = new java.util.ArrayList<>(midiPatterns);
        updated.add(pattern);
        return new DawDocument(project, tempoMap, updated, stepPatterns, playlists, automationLanes, mixerState, sampleLibrary);
    }

    public DawDocument replaceMidiPattern(MidiPattern replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (midiPatterns.stream().noneMatch(existing -> existing.id().equals(replacement.id())))
            throw new IllegalArgumentException("MIDI pattern not found: " + replacement.id());
        var updated = midiPatterns.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new DawDocument(project, tempoMap, updated, stepPatterns, playlists, automationLanes, mixerState, sampleLibrary);
    }

    public MidiPattern midiPattern(java.util.UUID patternId) {
        Objects.requireNonNull(patternId, "patternId");
        return midiPatterns.stream().filter(pattern -> pattern.id().equals(patternId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("MIDI pattern not found: " + patternId));
    }

    /** Adds a step-sequencer pattern, rejecting duplicate IDs. */
    public DawDocument addStepPattern(StepPattern pattern) {
        Objects.requireNonNull(pattern, "pattern");
        if (stepPatterns.stream().anyMatch(existing -> existing.id().equals(pattern.id())))
            throw new IllegalArgumentException("Step pattern already exists: " + pattern.id());
        var updated = new java.util.ArrayList<>(stepPatterns);
        updated.add(pattern);
        return new DawDocument(project, tempoMap, midiPatterns, updated, playlists, automationLanes, mixerState, sampleLibrary);
    }

    public DawDocument replaceStepPattern(StepPattern replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (stepPatterns.stream().noneMatch(existing -> existing.id().equals(replacement.id())))
            throw new IllegalArgumentException("Step pattern not found: " + replacement.id());
        var updated = stepPatterns.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new DawDocument(project, tempoMap, midiPatterns, updated, playlists, automationLanes, mixerState, sampleLibrary);
    }

    public StepPattern stepPattern(java.util.UUID patternId) {
        Objects.requireNonNull(patternId, "patternId");
        return stepPatterns.stream().filter(pattern -> pattern.id().equals(patternId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Step pattern not found: " + patternId));
    }

    /** Adds an automation lane with unique identity and target key. */
    public DawDocument addAutomationLane(AutomationLane lane) {
        Objects.requireNonNull(lane, "lane");
        if (automationLanes.stream().anyMatch(existing -> existing.id().equals(lane.id())))
            throw new IllegalArgumentException("Automation lane already exists: " + lane.id());
        if (automationLanes.stream().anyMatch(existing -> existing.targetKey().equals(lane.targetKey())))
            throw new IllegalArgumentException("Automation target already has a lane: " + lane.targetKey());
        var updated = new java.util.ArrayList<>(automationLanes);
        updated.add(lane);
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, playlists,
                updated, mixerState, sampleLibrary);
    }

    /** Replaces a lane in place while preserving its position in the document. */
    public DawDocument replaceAutomationLane(AutomationLane replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (automationLanes.stream().noneMatch(existing -> existing.id().equals(replacement.id())))
            throw new IllegalArgumentException("Automation lane not found: " + replacement.id());
        if (automationLanes.stream().anyMatch(existing -> !existing.id().equals(replacement.id())
                && existing.targetKey().equals(replacement.targetKey())))
            throw new IllegalArgumentException("Automation target already has a lane: " + replacement.targetKey());
        var updated = automationLanes.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, playlists,
                updated, mixerState, sampleLibrary);
    }

    public DawDocument removeAutomationLane(java.util.UUID laneId) {
        Objects.requireNonNull(laneId, "laneId");
        if (automationLanes.stream().noneMatch(lane -> lane.id().equals(laneId)))
            throw new IllegalArgumentException("Automation lane not found: " + laneId);
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, playlists,
                automationLanes.stream().filter(lane -> !lane.id().equals(laneId)).toList(),
                mixerState, sampleLibrary);
    }

    public AutomationLane automationLane(java.util.UUID laneId) {
        Objects.requireNonNull(laneId, "laneId");
        return automationLanes.stream().filter(lane -> lane.id().equals(laneId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Automation lane not found: " + laneId));
    }

    public DawDocument withMixerState(MixerState replacement) {
        Objects.requireNonNull(replacement, "replacement");
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, playlists, automationLanes, replacement, sampleLibrary);
    }

    public DawDocument withSampleLibrary(SampleLibrary replacement) {
        Objects.requireNonNull(replacement, "replacement");
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, playlists,
                automationLanes, mixerState, replacement);
    }

    public DawDocument addSampleAsset(SampleAsset asset) {
        return withSampleLibrary(sampleLibrary.addAsset(asset));
    }

    public DawDocument addSamplerInstrument(SamplerInstrument instrument) {
        return withSampleLibrary(sampleLibrary.addInstrument(instrument));
    }

    public DawDocument replaceSamplerInstrument(SamplerInstrument instrument) {
        return withSampleLibrary(sampleLibrary.replaceInstrument(instrument));
    }

    /** Adds a playlist lane, rejecting duplicate lane IDs. */
    public DawDocument addPlaylist(Playlist playlist) {
        Objects.requireNonNull(playlist, "playlist");
        if (playlists.stream().anyMatch(existing -> existing.id().equals(playlist.id())))
            throw new IllegalArgumentException("Playlist already exists: " + playlist.id());
        var updated = new java.util.ArrayList<>(playlists);
        updated.add(playlist);
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, updated, automationLanes, mixerState, sampleLibrary);
    }

    public DawDocument replacePlaylist(Playlist replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (playlists.stream().noneMatch(existing -> existing.id().equals(replacement.id())))
            throw new IllegalArgumentException("Playlist not found: " + replacement.id());
        var updated = playlists.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, updated, automationLanes, mixerState, sampleLibrary);
    }

    /** Moves a playlist lane by a relative list position, preserving every lane and its data. */
    public DawDocument movePlaylist(java.util.UUID playlistId, int delta) {
        Objects.requireNonNull(playlistId, "playlistId");
        int current = -1;
        for (int index = 0; index < playlists.size(); index++) {
            if (playlists.get(index).id().equals(playlistId)) { current = index; break; }
        }
        if (current < 0) throw new IllegalArgumentException("Playlist not found: " + playlistId);
        if (delta == 0) return this;
        int target = Math.max(0, Math.min(playlists.size() - 1, Math.addExact(current, delta)));
        if (target == current) return this;
        var updated = new java.util.ArrayList<>(playlists);
        Playlist moving = updated.remove(current);
        updated.add(target, moving);
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns, updated,
                automationLanes, mixerState, sampleLibrary);
    }

    /** Removes one arrangement lane without deleting its source assets or patterns. */
    public DawDocument removePlaylist(java.util.UUID playlistId) {
        Objects.requireNonNull(playlistId, "playlistId");
        if (playlists.stream().noneMatch(item -> item.id().equals(playlistId)))
            throw new IllegalArgumentException("Playlist not found: " + playlistId);
        return new DawDocument(project, tempoMap, midiPatterns, stepPatterns,
                playlists.stream().filter(item -> !item.id().equals(playlistId)).toList(),
                automationLanes, mixerState, sampleLibrary);
    }

    public Playlist playlist(java.util.UUID playlistId) {
        Objects.requireNonNull(playlistId, "playlistId");
        return playlists.stream().filter(item -> item.id().equals(playlistId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Playlist not found: " + playlistId));
    }

    /** Creates a non-destructive vocal comp lane from selected regions across take lanes. */
    public DawDocument addVocalComp(java.util.UUID compId, String name,
                                    List<VocalComping.Region> regions) {
        Objects.requireNonNull(regions, "regions");
        List<java.util.UUID> takeIds = regions.stream().map(VocalComping.Region::takePlaylistId)
                .distinct().toList();
        List<Playlist> takes = takeIds.stream().map(this::playlist).toList();
        Playlist comp = VocalComping.assemble(compId, name, takes, regions);
        return addPlaylist(comp);
    }

    /** Creates an arrangement clip linked to a MIDI pattern and adds it to the selected lane. */
    public DawDocument addMidiClip(java.util.UUID playlistId, java.util.UUID patternId,
                                   long startTick, long sourceOffsetTicks, long lengthTicks) {
        MidiPattern source = midiPattern(patternId);
        if (sourceOffsetTicks < 0 || lengthTicks <= 0
                || Math.addExact(sourceOffsetTicks, lengthTicks) > source.lengthTicks())
            throw new IllegalArgumentException("Playlist clip range must fit inside its source MIDI pattern.");
        Playlist target = playlist(playlistId);
        var clip = new com.danikcely.mrs.core.playlist.PlaylistClip(
                java.util.UUID.randomUUID(), patternId, startTick, lengthTicks, 1.0, false, sourceOffsetTicks);
        return replacePlaylist(target.add(clip));
    }

    /** Adds a clip that plays an imported audio asset at its original speed. */
    public DawDocument addAudioClip(java.util.UUID playlistId, java.util.UUID assetId,
                                    long startTick, long sourceOffsetTicks, long lengthTicks) {
        SampleAsset asset = sampleLibrary.asset(assetId);
        if (sourceOffsetTicks < 0 || lengthTicks <= 0)
            throw new IllegalArgumentException("Audio clip source range must be positive.");
        long sourceEndTick = Math.addExact(sourceOffsetTicks, lengthTicks);
        double sourceEndSeconds = tempoMap.secondsBetween(0, sourceEndTick);
        if (sourceEndSeconds > asset.durationSeconds() + (1.0 / asset.sampleRate()))
            throw new IllegalArgumentException("Audio clip range extends beyond its source asset.");
        Playlist target = playlist(playlistId);
        var clip = new com.danikcely.mrs.core.playlist.PlaylistClip(
                java.util.UUID.randomUUID(), assetId, startTick, lengthTicks, 1.0, false, sourceOffsetTicks);
        return replacePlaylist(target.add(clip));
    }

    /** Removes a MIDI pattern only when no arrangement clip references it. */
    public DawDocument removeMidiPattern(java.util.UUID patternId) {
        midiPattern(patternId);
        boolean referenced = playlists.stream().flatMap(item -> item.clips().stream())
                .anyMatch(clip -> clip.sourceId().equals(patternId));
        if (referenced) throw new IllegalStateException("Cannot remove a MIDI pattern used by a playlist clip.");
        return new DawDocument(project, tempoMap,
                midiPatterns.stream().filter(pattern -> !pattern.id().equals(patternId)).toList(),
                stepPatterns, playlists, automationLanes, mixerState, sampleLibrary);
    }
}
