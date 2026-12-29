package com.danikcely.mrs.core.playlist;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable arrangement lane. Overlapping clips are allowed intentionally. */
public record Playlist(UUID id, String name, List<PlaylistClip> clips, UUID instrumentId, UUID mixerChannelId) {
    public Playlist(UUID id, String name, List<PlaylistClip> clips) {
        this(id, name, clips, null, null);
    }

    public Playlist(UUID id, String name, List<PlaylistClip> clips, UUID instrumentId) {
        this(id, name, clips, instrumentId, null);
    }

    public Playlist {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(clips, "clips");
        if (name.isBlank()) throw new IllegalArgumentException("Playlist name cannot be blank.");
        clips = clips.stream().sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (clips.stream().map(PlaylistClip::id).distinct().count() != clips.size())
            throw new IllegalArgumentException("Playlist clip IDs must be unique.");
    }


    /** Renames a lane without changing any clip or routing data. */
    public Playlist rename(String replacementName) {
        Objects.requireNonNull(replacementName, "replacementName");
        return new Playlist(id, replacementName, clips, instrumentId, mixerChannelId);
    }

    public Playlist add(PlaylistClip clip) {
        Objects.requireNonNull(clip, "clip");
        if (clips.stream().anyMatch(existing -> existing.id().equals(clip.id())))
            throw new IllegalArgumentException("A clip with this ID already exists.");
        var updated = new ArrayList<>(clips);
        updated.add(clip);
        return new Playlist(id, name, updated, instrumentId, mixerChannelId);
    }

    public Playlist remove(UUID clipId) {
        Objects.requireNonNull(clipId, "clipId");
        var updated = clips.stream().filter(clip -> !clip.id().equals(clipId)).toList();
        if (updated.size() == clips.size()) throw new IllegalArgumentException("Clip not found: " + clipId);
        return new Playlist(id, name, updated, instrumentId, mixerChannelId);
    }

    public Playlist move(UUID clipId, long newStartTick) {
        if (newStartTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), newStartTick,
                clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /** Changes the arrangement duration without changing the source reference. */
    public Playlist resize(UUID clipId, long newLengthTicks) {
        if (newLengthTicks <= 0) throw new IllegalArgumentException("Clip length must be positive.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                newLengthTicks, clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                Math.min(clip.fadeInTicks(), newLengthTicks),
                Math.min(clip.fadeOutTicks(), newLengthTicks - Math.min(clip.fadeInTicks(), newLengthTicks))));
    }

    /** Trims the left edge, moving the clip right and advancing its source offset. */
    public Playlist trimLeft(UUID clipId, long ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("Trim amount must be positive.");
        return replace(clipId, clip -> {
            if (ticks >= clip.lengthTicks())
                throw new IllegalArgumentException("Trim must leave a positive clip length.");
            return new PlaylistClip(clip.id(), clip.sourceId(), Math.addExact(clip.startTick(), ticks),
                    clip.lengthTicks() - ticks, clip.gain(), clip.muted(),
                    Math.addExact(clip.sourceOffsetTicks(), ticks),
                    Math.max(0, clip.fadeInTicks() - ticks),
                    Math.min(clip.fadeOutTicks(), clip.lengthTicks() - ticks
                            - Math.max(0, clip.fadeInTicks() - ticks)));
        });
    }

    /** Trims the right edge without changing the clip start or source offset. */
    public Playlist trimRight(UUID clipId, long ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("Trim amount must be positive.");
        return replace(clipId, clip -> {
            if (ticks >= clip.lengthTicks())
                throw new IllegalArgumentException("Trim must leave a positive clip length.");
            long newLength = clip.lengthTicks() - ticks;
            long fadeIn = Math.min(clip.fadeInTicks(), newLength);
            long fadeOut = Math.max(0, Math.min(clip.fadeOutTicks() - ticks, newLength - fadeIn));
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                    newLength, clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        });
    }

    /** Trims the left edge of every selected clip by the same amount. */
    public Playlist trimLeft(Set<UUID> clipIds, long ticks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (ticks <= 0) throw new IllegalArgumentException("Trim amount must be positive.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            if (ticks >= clip.lengthTicks())
                throw new IllegalArgumentException("Group trim must leave every selected clip with positive length.");
            long nextFadeIn = Math.max(0, clip.fadeInTicks() - ticks);
            long nextLength = clip.lengthTicks() - ticks;
            long nextFadeOut = Math.min(clip.fadeOutTicks(), nextLength - nextFadeIn);
            return new PlaylistClip(clip.id(), clip.sourceId(), Math.addExact(clip.startTick(), ticks),
                    nextLength, clip.gain(), clip.muted(), Math.addExact(clip.sourceOffsetTicks(), ticks),
                    nextFadeIn, nextFadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Trims the right edge of every selected clip by the same amount. */
    public Playlist trimRight(Set<UUID> clipIds, long ticks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (ticks <= 0) throw new IllegalArgumentException("Trim amount must be positive.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            if (ticks >= clip.lengthTicks())
                throw new IllegalArgumentException("Group trim must leave every selected clip with positive length.");
            long nextLength = clip.lengthTicks() - ticks;
            long nextFadeIn = Math.min(clip.fadeInTicks(), nextLength);
            long nextFadeOut = Math.max(0, Math.min(clip.fadeOutTicks() - ticks, nextLength - nextFadeIn));
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), nextLength,
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), nextFadeIn, nextFadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Sets a linear fade-in duration in arrangement ticks. */
    public Playlist setFadeIn(UUID clipId, long ticks) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                ticks, clip.fadeOutTicks()));
    }

    /** Sets a linear fade-out duration in arrangement ticks. */
    public Playlist setFadeOut(UUID clipId, long ticks) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                clip.fadeInTicks(), ticks));
    }

    /** Adjusts the fade-in duration of a group while preserving each clip's fade-out. */
    public Playlist adjustFadeIn(Set<UUID> clipIds, long deltaTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty() || deltaTicks == 0) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long maximum = clip.lengthTicks() - clip.fadeOutTicks();
            long next = Math.max(0, Math.min(maximum, Math.addExact(clip.fadeInTicks(), deltaTicks)));
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), next, clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Adjusts the fade-out duration of a group while preserving each clip's fade-in. */
    public Playlist adjustFadeOut(Set<UUID> clipIds, long deltaTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty() || deltaTicks == 0) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long maximum = clip.lengthTicks() - clip.fadeInTicks();
            long next = Math.max(0, Math.min(maximum, Math.addExact(clip.fadeOutTicks(), deltaTicks)));
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), next);
        }).toList(), instrumentId, mixerChannelId);
    }

    public Playlist setGain(UUID clipId, double gain) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), gain, clip.muted(), clip.sourceOffsetTicks(),
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /** Multiplies every clip's gain by the same factor, clamped to the supported range. */
    public Playlist adjustAllGain(double multiplier) {
        if (!Double.isFinite(multiplier) || multiplier < 0)
            throw new IllegalArgumentException("Gain multiplier must be finite and non-negative.");
        if (clips.isEmpty() || multiplier == 1.0) return this;
        return new Playlist(id, name, clips.stream().map(clip -> new PlaylistClip(
                clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                Math.max(0.0, Math.min(4.0, clip.gain() * multiplier)),
                clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks()
        )).toList(), instrumentId, mixerChannelId);
    }

    /** Sets every clip in this lane to the same mute state without changing clip data. */
    public Playlist setAllMuted(boolean muted) {
        if (clips.isEmpty() || clips.stream().allMatch(clip -> clip.muted() == muted)) return this;
        return new Playlist(id, name, clips.stream().map(clip -> new PlaylistClip(
                clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                clip.gain(), muted, clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks()
        )).toList(), instrumentId, mixerChannelId);
    }

    /** True only when the lane contains clips and every clip is muted. */
    public boolean allMuted() {
        return !clips.isEmpty() && clips.stream().allMatch(PlaylistClip::muted);
    }

    public Playlist setMuted(UUID clipId, boolean muted) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), muted, clip.sourceOffsetTicks(),
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /** Creates an independent arrangement instance with a fresh stable ID. */
    public Playlist duplicate(UUID clipId, long newStartTick) {
        if (newStartTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        PlaylistClip source = find(clipId);
        PlaylistClip copy = new PlaylistClip(UUID.randomUUID(), source.sourceId(), newStartTick,
                source.lengthTicks(), source.gain(), source.muted(), source.sourceOffsetTicks(),
                source.fadeInTicks(), source.fadeOutTicks());
        return add(copy);
    }


    /**
     * Splits an arrangement clip at an absolute timeline tick. The two resulting clips
     * retain the source continuity, gain, mute state and the portions of the original fades.
     */
    public Playlist splitAt(UUID clipId, long timelineTick) {
        PlaylistClip source = find(clipId);
        if (timelineTick <= source.startTick() || timelineTick >= source.endTick())
            throw new IllegalArgumentException("Split point must be inside the clip.");
        long fadeInEnd = Math.addExact(source.startTick(), source.fadeInTicks());
        long fadeOutStart = source.endTick() - source.fadeOutTicks();
        if (timelineTick < fadeInEnd || timelineTick > fadeOutStart)
            throw new IllegalArgumentException("Split outside the active fade regions to preserve the envelope.");
        long leftLength = timelineTick - source.startTick();
        long rightLength = source.endTick() - timelineTick;
        long sourceSplit = Math.addExact(source.sourceOffsetTicks(), leftLength);
        long fadeIn = source.fadeInTicks();
        long rightFadeOut = source.fadeOutTicks();
        PlaylistClip left = new PlaylistClip(UUID.randomUUID(), source.sourceId(), source.startTick(),
                leftLength, source.gain(), source.muted(), source.sourceOffsetTicks(),
                fadeIn, 0);
        PlaylistClip right = new PlaylistClip(UUID.randomUUID(), source.sourceId(), timelineTick,
                rightLength, source.gain(), source.muted(), sourceSplit,
                0, Math.min(rightFadeOut, rightLength));
        var updated = new ArrayList<>(clips);
        updated.removeIf(clip -> clip.id().equals(clipId));
        updated.add(left);
        updated.add(right);
        return new Playlist(id, name, updated, instrumentId, mixerChannelId);
    }

    /**
     * Splits every selected clip crossing the same timeline position. Selected clips that do
     * not contain the split point are left untouched; at least one clip must be split.
     */
    public Playlist splitSelectedAt(Set<UUID> clipIds, long timelineTick) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        Playlist result = this;
        List<UUID> splitTargets = clips.stream()
                .filter(clip -> clipIds.contains(clip.id())
                        && timelineTick > clip.startTick() && timelineTick < clip.endTick())
                .map(PlaylistClip::id).toList();
        if (splitTargets.isEmpty())
            throw new IllegalArgumentException("The edit cursor must be inside at least one selected clip.");
        for (UUID clipId : splitTargets) result = result.splitAt(clipId, timelineTick);
        return result;
    }

    /** Splits every clip in this lane that crosses the edit cursor. */
    public Playlist splitAllAt(long timelineTick) {
        Set<UUID> allClipIds = clips.stream().map(PlaylistClip::id)
                .collect(java.util.stream.Collectors.toSet());
        return splitSelectedAt(allClipIds, timelineTick);
    }

    /** Creates a new independent lane with fresh clip IDs and identical arrangement/routing data. */
    public Playlist duplicateAs(UUID replacementId, String replacementName) {
        Objects.requireNonNull(replacementId, "replacementId");
        Objects.requireNonNull(replacementName, "replacementName");
        List<PlaylistClip> copies = clips.stream().map(clip -> new PlaylistClip(
                UUID.randomUUID(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                clip.gain(), clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks()
        )).toList();
        return new Playlist(replacementId, replacementName, copies, instrumentId, mixerChannelId);
    }

    /** Creates a new lane containing independent copies of only the selected clips. */
    public Playlist duplicateSelectionAs(UUID replacementId, String replacementName, Set<UUID> clipIds) {
        Objects.requireNonNull(replacementId, "replacementId");
        Objects.requireNonNull(replacementName, "replacementName");
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) throw new IllegalArgumentException("Select at least one clip to duplicate.");
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> copies = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .map(clip -> new PlaylistClip(UUID.randomUUID(), clip.sourceId(), clip.startTick(),
                        clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                        clip.fadeInTicks(), clip.fadeOutTicks())).toList();
        return new Playlist(replacementId, replacementName, copies, instrumentId, mixerChannelId);
    }

    /**
     * Joins exactly two adjacent clips when their source windows and playback settings are
     * continuous. The outer fades are retained; an internal fade would be destructive.
     */
    public Playlist joinAdjacent(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.size() != 2)
            throw new IllegalArgumentException("Select exactly two clips to join.");
        List<PlaylistClip> selected = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() != 2)
            throw new IllegalArgumentException("One or more selected clips were not found.");
        PlaylistClip first = selected.get(0);
        PlaylistClip second = selected.get(1);
        if (first.endTick() != second.startTick())
            throw new IllegalArgumentException("Clips must be adjacent with no timeline gap.");
        if (!first.sourceId().equals(second.sourceId())
                || Math.addExact(first.sourceOffsetTicks(), first.lengthTicks()) != second.sourceOffsetTicks())
            throw new IllegalArgumentException("Clips must use one continuous source window.");
        if (Double.compare(first.gain(), second.gain()) != 0 || first.muted() != second.muted())
            throw new IllegalArgumentException("Clips must have matching gain and mute settings.");
        if (first.fadeOutTicks() != 0 || second.fadeInTicks() != 0)
            throw new IllegalArgumentException("Internal fades must be removed before joining clips.");
        PlaylistClip joined = new PlaylistClip(UUID.randomUUID(), first.sourceId(), first.startTick(),
                Math.addExact(first.lengthTicks(), second.lengthTicks()), first.gain(), first.muted(),
                first.sourceOffsetTicks(), first.fadeInTicks(), second.fadeOutTicks());
        var updated = new ArrayList<>(clips);
        updated.removeIf(clip -> clipIds.contains(clip.id()));
        updated.add(joined);
        return new Playlist(id, name, updated, instrumentId, mixerChannelId);
    }

    /**
     * Removes selected timeline regions and closes the resulting gaps in this lane.
     * Selected regions must not overlap, and no retained clip may cross a removed region.
     */
    public Playlist rippleDelete(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> removed = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        long previousEnd = -1;
        for (PlaylistClip clip : removed) {
            if (clip.startTick() < previousEnd)
                throw new IllegalArgumentException("Selected clips overlap; ripple delete is ambiguous.");
            previousEnd = clip.endTick();
        }
        List<PlaylistClip> retained = new ArrayList<>();
        for (PlaylistClip clip : clips) {
            if (clipIds.contains(clip.id())) continue;
            long shift = 0;
            for (PlaylistClip region : removed) {
                if (clip.startTick() < region.endTick() && clip.endTick() > region.startTick())
                    throw new IllegalArgumentException("A retained clip crosses a selected ripple-delete region.");
                if (region.endTick() <= clip.startTick())
                    shift = Math.addExact(shift, region.lengthTicks());
            }
            long shiftedStart = Math.subtractExact(clip.startTick(), shift);
            retained.add(new PlaylistClip(clip.id(), clip.sourceId(), shiftedStart, clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks()));
        }
        return new Playlist(id, name, retained, instrumentId, mixerChannelId);
    }

    /** Assigns the sampler instrument used when rendering this arrangement lane. */
    public Playlist withInstrument(UUID replacementInstrumentId) {
        return new Playlist(id, name, clips, replacementInstrumentId, mixerChannelId);
    }

    /** Assigns this lane to a mixer insert; null routes directly to the master bus. */
    public Playlist withMixerChannel(UUID replacementChannelId) {
        return new Playlist(id, name, clips, instrumentId, replacementChannelId);
    }


    /** Sets one common duration for selected clips and safely clamps both fades. */
    public Playlist setSelectedLength(Set<UUID> clipIds, long lengthTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (lengthTicks <= 0) throw new IllegalArgumentException("Clip length must be positive.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long fadeIn = Math.min(clip.fadeInTicks(), lengthTicks);
            long fadeOut = Math.min(clip.fadeOutTicks(), lengthTicks - fadeIn);
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), lengthTicks,
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Scales both fade ramps proportionally for selected clips, preserving their relative shape. */
    public Playlist scaleSelectedFades(Set<UUID> clipIds, double multiplier) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (!Double.isFinite(multiplier) || multiplier < 0)
            throw new IllegalArgumentException("Fade multiplier must be finite and non-negative.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long fadeIn = Math.min(clip.lengthTicks(), Math.round(clip.fadeInTicks() * multiplier));
            long fadeOut = Math.min(clip.lengthTicks() - fadeIn, Math.round(clip.fadeOutTicks() * multiplier));
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Sets the same absolute gain on every selected clip. */
    public Playlist setSelectedGain(Set<UUID> clipIds, double gain) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (!Double.isFinite(gain) || gain < 0 || gain > 4)
            throw new IllegalArgumentException("Clip gain must be finite and between 0 and 4.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> clipIds.contains(clip.id())
                ? new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                gain, clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks())
                : clip).toList(), instrumentId, mixerChannelId);
    }

    /** Applies a fixed fade-in duration to selected clips, clamping the existing fade-out if needed. */
    public Playlist setSelectedFadeIn(Set<UUID> clipIds, long ticks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (ticks < 0) throw new IllegalArgumentException("Fade duration cannot be negative.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long fadeIn = Math.min(ticks, clip.lengthTicks());
            long fadeOut = Math.min(clip.fadeOutTicks(), clip.lengthTicks() - fadeIn);
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Applies a fixed fade-out duration to selected clips, clamping the existing fade-in if needed. */
    public Playlist setSelectedFadeOut(Set<UUID> clipIds, long ticks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (ticks < 0) throw new IllegalArgumentException("Fade duration cannot be negative.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long fadeOut = Math.min(ticks, clip.lengthTicks());
            long fadeIn = Math.min(clip.fadeInTicks(), clip.lengthTicks() - fadeOut);
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Clears both fade ramps from every selected clip. */
    public Playlist clearSelectedFades(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> clipIds.contains(clip.id())
                ? new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                clip.gain(), clip.muted(), clip.sourceOffsetTicks(), 0, 0) : clip)
                .toList(), instrumentId, mixerChannelId);
    }

    /** Sets the mute state for every selected clip without affecting other clips. */
    public Playlist setSelectedMuted(Set<UUID> clipIds, boolean muted) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> clipIds.contains(clip.id())
                ? new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                clip.gain(), muted, clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks())
                : clip).toList(), instrumentId, mixerChannelId);
    }

    /** Moves the selected group so its earliest clip begins at targetStartTick. */
    public Playlist moveSelectionToTick(Set<UUID> clipIds, long targetStartTick) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (targetStartTick < 0) throw new IllegalArgumentException("Target start cannot be negative.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        long currentStart = clips.stream().filter(c -> clipIds.contains(c.id()))
                .mapToLong(PlaylistClip::startTick).min().orElseThrow();
        long delta = Math.subtractExact(targetStartTick, currentStart);
        if (delta == 0) return this;
        var starts = new java.util.HashMap<UUID, Long>();
        for (PlaylistClip clip : clips) {
            if (clipIds.contains(clip.id())) {
                long next = Math.addExact(clip.startTick(), delta);
                if (next < 0) throw new IllegalArgumentException("Group move would move a clip before timeline zero.");
                starts.put(clip.id(), next);
            }
        }
        return moveSelectedTo(starts);
    }

    /** Packs selected clips from left to right, preserving their current timeline order and all media settings. */
    public Playlist packLeft(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> selected = clips.stream().filter(c -> clipIds.contains(c.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() < 2) return this;
        long cursor = selected.getFirst().startTick();
        var starts = new java.util.HashMap<UUID, Long>();
        for (PlaylistClip clip : selected) {
            starts.put(clip.id(), cursor);
            cursor = Math.addExact(cursor, clip.lengthTicks());
        }
        return moveSelectedTo(starts);
    }

    /** Packs selected clips right-to-left, anchored at the latest selected end. */
    public Playlist packRight(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> selected = clips.stream().filter(c -> clipIds.contains(c.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() < 2) return this;
        long cursor = selected.getLast().endTick();
        var starts = new java.util.HashMap<UUID, Long>();
        for (int i = selected.size() - 1; i >= 0; i--) {
            PlaylistClip clip = selected.get(i);
            cursor = Math.subtractExact(cursor, clip.lengthTicks());
            starts.put(clip.id(), cursor);
        }
        return moveSelectedTo(starts);
    }

    /** Mirrors selected clip positions inside their combined time range without reversing audio content. */
    public Playlist reverseOrder(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> selected = clips.stream().filter(c -> clipIds.contains(c.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() < 2) return this;
        long left = selected.getFirst().startTick();
        long right = selected.getLast().endTick();
        var starts = new java.util.HashMap<UUID, Long>();
        for (PlaylistClip clip : selected) {
            long mirrored = Math.subtractExact(Math.addExact(left, right), clip.endTick());
            starts.put(clip.id(), mirrored);
        }
        return moveSelectedTo(starts);
    }

    /** Toggles mute for only the selected clips. */
    public Playlist toggleMuted(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        boolean mute = clips.stream().filter(c -> clipIds.contains(c.id())).anyMatch(c -> !c.muted());
        return new Playlist(id, name, clips.stream().map(clip -> clipIds.contains(clip.id())
                ? new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                clip.gain(), mute, clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks())
                : clip).toList(), instrumentId, mixerChannelId);
    }

    /** Normalizes selected clip gains proportionally so the loudest selected clip reaches targetGain. */
    public Playlist normalizeSelectedGain(Set<UUID> clipIds, double targetGain) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (!Double.isFinite(targetGain) || targetGain < 0 || targetGain > 4)
            throw new IllegalArgumentException("Target gain must be finite and between 0 and 4.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        double peak = clips.stream().filter(c -> clipIds.contains(c.id()))
                .mapToDouble(PlaylistClip::gain).max().orElse(0);
        if (peak == 0 || Double.compare(peak, targetGain) == 0) return this;
        double multiplier = targetGain / peak;
        return new Playlist(id, name, clips.stream().map(clip -> clipIds.contains(clip.id())
                ? new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                Math.min(4, clip.gain() * multiplier), clip.muted(), clip.sourceOffsetTicks(),
                clip.fadeInTicks(), clip.fadeOutTicks()) : clip).toList(), instrumentId, mixerChannelId);
    }

    private Playlist moveSelectedTo(java.util.Map<UUID, Long> starts) {
        return new Playlist(id, name, clips.stream().map(clip -> {
            Long start = starts.get(clip.id());
            return start == null ? clip : new PlaylistClip(clip.id(), clip.sourceId(), start,
                    clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Evenly distributes selected clips across their existing outer timeline bounds. */
    public Playlist distributeEvenly(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> selected = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() < 2) return this;
        long totalLength = 0;
        for (PlaylistClip clip : selected) totalLength = Math.addExact(totalLength, clip.lengthTicks());
        long span = Math.subtractExact(selected.getLast().endTick(), selected.getFirst().startTick());
        long freeSpace = Math.subtractExact(span, totalLength);
        if (freeSpace < 0) throw new IllegalArgumentException("Selected clips do not fit inside their current timeline span.");
        long gap = freeSpace / (selected.size() - 1);
        long remainder = freeSpace % (selected.size() - 1);
        var starts = new java.util.HashMap<UUID, Long>();
        long cursor = selected.getFirst().startTick();
        for (int i = 0; i < selected.size(); i++) {
            PlaylistClip clip = selected.get(i);
            starts.put(clip.id(), cursor);
            cursor = Math.addExact(cursor, clip.lengthTicks());
            if (i < selected.size() - 1) cursor = Math.addExact(cursor, gap + (i < remainder ? 1 : 0));
        }
        return new Playlist(id, name, clips.stream().map(clip -> {
            Long start = starts.get(clip.id());
            return start == null ? clip : new PlaylistClip(clip.id(), clip.sourceId(), start,
                    clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Aligns the centers of selected clips to the center of their combined outer bounds. */
    public Playlist alignCenters(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        List<PlaylistClip> selected = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (selected.size() < 2) return this;
        long centerTwice = Math.addExact(selected.getFirst().startTick(),
                selected.stream().mapToLong(PlaylistClip::endTick).max().orElseThrow());
        var starts = new java.util.HashMap<UUID, Long>();
        for (PlaylistClip clip : selected) {
            long start = Math.floorDiv(Math.subtractExact(centerTwice, clip.lengthTicks()), 2);
            if (start < 0) throw new IllegalArgumentException("Center alignment would move a clip before timeline zero.");
            starts.put(clip.id(), start);
        }
        return new Playlist(id, name, clips.stream().map(clip -> {
            Long start = starts.get(clip.id());
            return start == null ? clip : new PlaylistClip(clip.id(), clip.sourceId(), start,
                    clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Aligns every selected clip's right edge to the latest selected end tick. */
    public Playlist alignEnds(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        long targetEnd = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .mapToLong(PlaylistClip::endTick).max().orElseThrow();
        if (clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .allMatch(clip -> clip.endTick() == targetEnd)) return this;
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long nextLength = Math.subtractExact(targetEnd, clip.startTick());
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), nextLength,
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    Math.min(clip.fadeInTicks(), nextLength), Math.min(clip.fadeOutTicks(),
                    nextLength - Math.min(clip.fadeInTicks(), nextLength)));
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Aligns every selected clip's left edge to the earliest selected start tick. */
    public Playlist alignStarts(Set<UUID> clipIds) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        long targetStart = clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .mapToLong(PlaylistClip::startTick).min().orElseThrow();
        if (clips.stream().filter(clip -> clipIds.contains(clip.id()))
                .allMatch(clip -> clip.startTick() == targetStart)) return this;
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            return new PlaylistClip(clip.id(), clip.sourceId(), targetStart, clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Moves the visible window within the source while keeping the arrangement position fixed. */
    public Playlist slipSource(UUID clipId, long sourceDeltaTicks) {
        if (sourceDeltaTicks == 0) return this;
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), clip.muted(),
                Math.addExact(clip.sourceOffsetTicks(), sourceDeltaTicks),
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /** Slips the source window of every selected clip by the same timeline amount. */
    public Playlist slipSources(Set<UUID> clipIds, long sourceDeltaTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (clipIds.isEmpty() || sourceDeltaTicks == 0) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            return new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(), clip.lengthTicks(),
                    clip.gain(), clip.muted(), Math.addExact(clip.sourceOffsetTicks(), sourceDeltaTicks),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /** Sets the source offset without moving or resizing the arrangement clip. */
    public Playlist setSourceOffset(UUID clipId, long sourceOffsetTicks) {
        if (sourceOffsetTicks < 0) throw new IllegalArgumentException("Source offset cannot be negative.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), clip.muted(), sourceOffsetTicks,
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /** Moves a clip by a relative amount, rejecting timeline underflow and overflow. */
    public Playlist nudge(UUID clipId, long deltaTicks) {
        return replace(clipId, clip -> {
            long nextStart = Math.addExact(clip.startTick(), deltaTicks);
            if (nextStart < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
            return new PlaylistClip(clip.id(), clip.sourceId(), nextStart, clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                    clip.fadeInTicks(), clip.fadeOutTicks());
        });
    }

    /** Applies a multiplicative gain adjustment while preserving the clip's other properties. */
    public Playlist adjustGain(UUID clipId, double multiplier) {
        if (!Double.isFinite(multiplier) || multiplier < 0.0)
            throw new IllegalArgumentException("Gain multiplier must be finite and non-negative.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain() * multiplier, clip.muted(), clip.sourceOffsetTicks(),
                clip.fadeInTicks(), clip.fadeOutTicks()));
    }

    /**
     * Quantizes selected clip starts to the nearest grid division. Clip lengths,
     * source offsets, fades, gain and mute state are left untouched.
     */
    public Playlist quantizeStarts(Set<UUID> clipIds, long gridTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (gridTicks <= 0) throw new IllegalArgumentException("Grid size must be positive.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long quotient = clip.startTick() / gridTicks;
            long remainder = clip.startTick() % gridTicks;
            if (remainder >= (gridTicks / 2 + gridTicks % 2)) quotient = Math.addExact(quotient, 1);
            long snappedStart = Math.multiplyExact(quotient, gridTicks);
            return new PlaylistClip(clip.id(), clip.sourceId(), snappedStart, clip.lengthTicks(),
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), clip.fadeInTicks(), clip.fadeOutTicks());
        }).toList(), instrumentId, mixerChannelId);
    }

    /**
     * Quantizes both edges of selected clips to the nearest grid division. Source offsets
     * remain fixed and fade durations are clamped to the resulting clip length.
     */
    public Playlist quantizeEdges(Set<UUID> clipIds, long gridTicks) {
        Objects.requireNonNull(clipIds, "clipIds");
        if (gridTicks <= 0) throw new IllegalArgumentException("Grid size must be positive.");
        if (clipIds.isEmpty()) return this;
        if (!clips.stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet()).containsAll(clipIds))
            throw new IllegalArgumentException("One or more selected clips were not found.");
        return new Playlist(id, name, clips.stream().map(clip -> {
            if (!clipIds.contains(clip.id())) return clip;
            long snappedStart = snapToGrid(clip.startTick(), gridTicks);
            long snappedEnd = snapToGrid(clip.endTick(), gridTicks);
            long minimumEnd = Math.addExact(snappedStart, 1);
            long end = Math.max(minimumEnd, snappedEnd);
            long length = Math.subtractExact(end, snappedStart);
            long fadeIn = Math.min(clip.fadeInTicks(), length);
            long fadeOut = Math.min(clip.fadeOutTicks(), length - fadeIn);
            return new PlaylistClip(clip.id(), clip.sourceId(), snappedStart, length,
                    clip.gain(), clip.muted(), clip.sourceOffsetTicks(), fadeIn, fadeOut);
        }).toList(), instrumentId, mixerChannelId);
    }

    private static long snapToGrid(long tick, long gridTicks) {
        long quotient = tick / gridTicks;
        long remainder = tick % gridTicks;
        if (remainder >= (gridTicks / 2 + gridTicks % 2)) quotient = Math.addExact(quotient, 1);
        return Math.multiplyExact(quotient, gridTicks);
    }

    /** Returns the clip with the greatest end tick, or zero for an empty lane. */
    public long durationTicks() {
        return clips.stream().mapToLong(PlaylistClip::endTick).max().orElse(0L);
    }

    /** Returns clips intersecting the half-open timeline interval [startTick, endTick). */
    public List<PlaylistClip> clipsIntersecting(long startTick, long endTick) {
        if (startTick < 0 || endTick < startTick)
            throw new IllegalArgumentException("Invalid timeline query range.");
        if (startTick == endTick) return List.of();
        return clips.stream().filter(clip -> clip.startTick() < endTick && clip.endTick() > startTick).toList();
    }

    /** Returns clips whose timeline interval overlaps the supplied clip. */
    public List<PlaylistClip> overlaps(PlaylistClip candidate) {
        Objects.requireNonNull(candidate, "candidate");
        return clips.stream().filter(clip -> !clip.id().equals(candidate.id())
                && clip.startTick() < candidate.endTick() && clip.endTick() > candidate.startTick()).toList();
    }

    /** Returns a lane containing only clips intersecting the requested region, trimmed to its bounds. */
    public Playlist region(long startTick, long endTick) {
        if (startTick < 0 || endTick <= startTick)
            throw new IllegalArgumentException("Invalid timeline region.");
        var selected = new ArrayList<PlaylistClip>();
        for (PlaylistClip clip : clipsIntersecting(startTick, endTick)) {
            long clippedStart = Math.max(startTick, clip.startTick());
            long clippedEnd = Math.min(endTick, clip.endTick());
            long leftTrim = clippedStart - clip.startTick();
            long rightTrim = clip.endTick() - clippedEnd;
            long length = clippedEnd - clippedStart;
            long fadeIn = Math.max(0, clip.fadeInTicks() - leftTrim);
            long fadeOut = Math.max(0, clip.fadeOutTicks() - rightTrim);
            fadeIn = Math.min(fadeIn, length);
            fadeOut = Math.min(fadeOut, length - fadeIn);
            selected.add(new PlaylistClip(UUID.randomUUID(), clip.sourceId(), clippedStart - startTick,
                    length, clip.gain(), clip.muted(), Math.addExact(clip.sourceOffsetTicks(), leftTrim),
                    fadeIn, fadeOut));
        }
        return new Playlist(id, name, selected, instrumentId, mixerChannelId);
    }

    private Playlist replace(UUID clipId, java.util.function.UnaryOperator<PlaylistClip> edit) {
        Objects.requireNonNull(clipId, "clipId");
        boolean found = clips.stream().anyMatch(clip -> clip.id().equals(clipId));
        if (!found) throw new IllegalArgumentException("Clip not found: " + clipId);
        return new Playlist(id, name, clips.stream()
                .map(clip -> clip.id().equals(clipId) ? edit.apply(clip) : clip).toList(), instrumentId, mixerChannelId);
    }

    private PlaylistClip find(UUID clipId) {
        Objects.requireNonNull(clipId, "clipId");
        return clips.stream().filter(clip -> clip.id().equals(clipId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Clip not found: " + clipId));
    }
}
