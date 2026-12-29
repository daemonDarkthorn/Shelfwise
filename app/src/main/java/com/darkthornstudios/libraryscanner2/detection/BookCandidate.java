package com.darkthornstudios.libraryscanner2.detection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable spatial group of recognized text lines. */
public final class BookCandidate {

    private final List<DetectedTextLine> lines;
    private final TextBounds bounds;
    private final String orientation;

    BookCandidate(List<DetectedTextLine> sourceLines) {
        if (sourceLines.isEmpty()) {
            throw new IllegalArgumentException("A book candidate must contain a line");
        }
        ArrayList<DetectedTextLine> copy = new ArrayList<>(sourceLines);
        this.lines = Collections.unmodifiableList(copy);
        this.orientation = Objects.requireNonNull(copy.get(0).getOrientation(), "orientation");
        TextBounds union = copy.get(0).getBounds();
        for (int index = 1; index < copy.size(); index++) {
            union = union.union(copy.get(index).getBounds());
        }
        this.bounds = union;
    }

    public List<DetectedTextLine> getLines() { return lines; }
    public TextBounds getBounds() { return bounds; }
    public String getOrientation() { return orientation; }
}
