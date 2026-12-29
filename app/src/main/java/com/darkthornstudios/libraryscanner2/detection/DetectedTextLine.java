package com.darkthornstudios.libraryscanner2.detection;

import java.util.Objects;

/** Immutable OCR line data used by the detection and tracking engines. */
public final class DetectedTextLine {

    private final String text;
    private final TextBounds bounds;
    private final String orientation;
    private final float confidence;

    public DetectedTextLine(String text, TextBounds bounds, String orientation, float confidence) {
        this.text = Objects.requireNonNull(text, "text");
        this.bounds = Objects.requireNonNull(bounds, "bounds");
        this.orientation = Objects.requireNonNull(orientation, "orientation");
        this.confidence = confidence;
    }

    public String getText() { return text; }
    public TextBounds getBounds() { return bounds; }
    public String getOrientation() { return orientation; }
    public float getConfidence() { return confidence; }
}
