package com.danikcely.mrs.core.project;

import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.sequencer.StepPattern;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.List;
import java.util.Objects;

/** Aggregate DAW document. Persistence and migration are handled by a separate project service. */
public record DawDocument(StudioProject project, TempoMap tempoMap, List<MidiPattern> midiPatterns,
                          List<StepPattern> stepPatterns, List<Playlist> playlists,
                          List<AutomationLane> automationLanes) {
    public DawDocument {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(tempoMap, "tempoMap");
        Objects.requireNonNull(midiPatterns, "midiPatterns");
        Objects.requireNonNull(stepPatterns, "stepPatterns");
        Objects.requireNonNull(playlists, "playlists");
        Objects.requireNonNull(automationLanes, "automationLanes");
        if (tempoMap.changes().getFirst().bpm() != project.bpm())
            throw new IllegalArgumentException("Initial tempo map BPM must match project BPM.");
        midiPatterns = List.copyOf(midiPatterns);
        stepPatterns = List.copyOf(stepPatterns);
        playlists = List.copyOf(playlists);
        automationLanes = List.copyOf(automationLanes);
    }

    public static DawDocument empty(String name) {
        StudioProject project = StudioProject.createEmpty(name);
        return new DawDocument(project, TempoMap.constant(project.bpm()), List.of(), List.of(), List.of(), List.of());
    }
}
