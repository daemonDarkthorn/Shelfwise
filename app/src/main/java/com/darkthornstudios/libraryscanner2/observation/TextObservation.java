package com.darkthornstudios.libraryscanner2.observation;

import java.util.Objects;

/** Immutable, bounded evidence for one normalized text reading on one tracked book. */
public final class TextObservation {

    public enum Stability {
        TEMPORARY,
        STABLE
    }

    private final int trackingId;
    private final String displayText;
    private final String normalizedText;
    private final String orientation;
    private final int firstSeenFrame;
    private final int lastSeenFrame;
    private final int recentFrameCount;
    private final Stability stability;

    TextObservation(
            int trackingId,
            String displayText,
            String normalizedText,
            String orientation,
            int firstSeenFrame,
            int lastSeenFrame,
            int recentFrameCount,
            Stability stability) {
        this.trackingId = trackingId;
        this.displayText = Objects.requireNonNull(displayText, "displayText");
        this.normalizedText = Objects.requireNonNull(normalizedText, "normalizedText");
        this.orientation = Objects.requireNonNull(orientation, "orientation");
        this.firstSeenFrame = firstSeenFrame;
        this.lastSeenFrame = lastSeenFrame;
        this.recentFrameCount = recentFrameCount;
        this.stability = Objects.requireNonNull(stability, "stability");
    }

    public int getTrackingId() { return trackingId; }
    public String getDisplayText() { return displayText; }
    public String getNormalizedText() { return normalizedText; }
    public String getOrientation() { return orientation; }
    public int getFirstSeenFrame() { return firstSeenFrame; }
    public int getLastSeenFrame() { return lastSeenFrame; }
    public int getRecentFrameCount() { return recentFrameCount; }
    public Stability getStability() { return stability; }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof TextObservation)) return false;
        TextObservation other = (TextObservation) object;
        return trackingId == other.trackingId
                && firstSeenFrame == other.firstSeenFrame
                && lastSeenFrame == other.lastSeenFrame
                && recentFrameCount == other.recentFrameCount
                && displayText.equals(other.displayText)
                && normalizedText.equals(other.normalizedText)
                && orientation.equals(other.orientation)
                && stability == other.stability;
    }

    @Override
    public int hashCode() {
        return Objects.hash(trackingId, displayText, normalizedText, orientation,
                firstSeenFrame, lastSeenFrame, recentFrameCount, stability);
    }
}
