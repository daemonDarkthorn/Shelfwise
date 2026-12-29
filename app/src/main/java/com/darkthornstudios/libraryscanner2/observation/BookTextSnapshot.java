package com.darkthornstudios.libraryscanner2.observation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable observation view for one active tracking ID at an OCR frame. */
public final class BookTextSnapshot {

    private final int trackingId;
    private final int frameNumber;
    private final List<TextObservation> observations;
    private final List<TextObservation> stableObservations;
    private final List<TextObservation> temporaryObservations;

    public BookTextSnapshot(int trackingId, int frameNumber, List<TextObservation> observations) {
        this.trackingId = trackingId;
        this.frameNumber = frameNumber;
        this.observations = Collections.unmodifiableList(new ArrayList<>(observations));

        List<TextObservation> stable = new ArrayList<>();
        List<TextObservation> temporary = new ArrayList<>();
        for (TextObservation observation : this.observations) {
            Objects.requireNonNull(observation, "observation");
            if (observation.getStability() == TextObservation.Stability.STABLE) {
                stable.add(observation);
            } else {
                temporary.add(observation);
            }
        }
        stableObservations = Collections.unmodifiableList(stable);
        temporaryObservations = Collections.unmodifiableList(temporary);
    }

    public int getTrackingId() { return trackingId; }
    public int getFrameNumber() { return frameNumber; }
    public List<TextObservation> getObservations() { return observations; }
    public List<TextObservation> getStableObservations() { return stableObservations; }
    public List<TextObservation> getTemporaryObservations() { return temporaryObservations; }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof BookTextSnapshot)) return false;
        BookTextSnapshot other = (BookTextSnapshot) object;
        return trackingId == other.trackingId
                && frameNumber == other.frameNumber
                && observations.equals(other.observations);
    }

    @Override
    public int hashCode() {
        return Objects.hash(trackingId, frameNumber, observations);
    }
}
