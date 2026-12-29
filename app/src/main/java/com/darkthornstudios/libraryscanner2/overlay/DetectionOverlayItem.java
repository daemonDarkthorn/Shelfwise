package com.darkthornstudios.libraryscanner2.overlay;

import java.util.Objects;

/** Immutable drawing data already expressed in overlay-local pixel coordinates. */
public final class DetectionOverlayItem {

    public enum DetectionState {
        NEW_CANDIDATE,
        ESTABLISHED_TRACK
    }

    private final int trackingId;
    private final float left;
    private final float top;
    private final float right;
    private final float bottom;
    private final DetectionState state;
    private final String recognisedText;
    private final String trackingLabel;

    public DetectionOverlayItem(
            int trackingId,
            float left,
            float top,
            float right,
            float bottom,
            DetectionState state,
            String recognisedText) {
        this.trackingId = trackingId;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.state = Objects.requireNonNull(state, "state");
        this.recognisedText = recognisedText == null ? "" : recognisedText;
        this.trackingLabel = "ID " + trackingId;
    }

    public int getTrackingId() { return trackingId; }
    public float getLeft() { return left; }
    public float getTop() { return top; }
    public float getRight() { return right; }
    public float getBottom() { return bottom; }
    public DetectionState getState() { return state; }
    public String getRecognisedText() { return recognisedText; }

    String getTrackingLabel() { return trackingLabel; }
}
