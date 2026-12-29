package com.darkthornstudios.libraryscanner2.recognition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, session-local recognition hypotheses for one tracked book. */
public final class BookRecognitionResult {
    public enum Status { INCOMPLETE, AMBIGUOUS, USABLE }

    private final int trackingId;
    private final int frameNumber;
    private final List<TextRoleCandidate> candidates;
    private final Status status;

    BookRecognitionResult(int trackingId, int frameNumber,
                          List<TextRoleCandidate> candidates, Status status) {
        this.trackingId = trackingId;
        this.frameNumber = frameNumber;
        this.candidates = Collections.unmodifiableList(new ArrayList<>(candidates));
        this.status = status;
    }

    public int getTrackingId() { return trackingId; }
    public int getFrameNumber() { return frameNumber; }
    public List<TextRoleCandidate> getCandidates() { return candidates; }
    public Status getStatus() { return status; }
}
