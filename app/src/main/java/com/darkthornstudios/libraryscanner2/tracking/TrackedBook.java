package com.darkthornstudios.libraryscanner2.tracking;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A book candidate persisted across OCR frames. Mutations are owned by BookTrackingEngine. */
public final class TrackedBook {

    private final int id;
    private List<DetectedTextLine> lines = Collections.emptyList();
    private TextBounds bounds;
    private String orientation;
    private int lastSeenFrame;
    private int missedFrames;

    TrackedBook(int id, BookCandidate candidate, int frameNumber) {
        this.id = id;
        update(candidate, frameNumber);
    }

    void update(BookCandidate candidate, int frameNumber) {
        lines = Collections.unmodifiableList(new ArrayList<>(candidate.getLines()));
        bounds = candidate.getBounds();
        orientation = candidate.getOrientation();
        lastSeenFrame = frameNumber;
        missedFrames = 0;
    }

    void markMissing() { missedFrames++; }

    public int getId() { return id; }
    public List<DetectedTextLine> getLines() { return lines; }
    public TextBounds getBounds() { return bounds; }
    public String getOrientation() { return orientation; }
    public int getLastSeenFrame() { return lastSeenFrame; }
    public int getMissedFrames() { return missedFrames; }
}
