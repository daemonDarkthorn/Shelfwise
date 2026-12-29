package com.darkthornstudios.libraryscanner2;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;
import com.darkthornstudios.libraryscanner2.detection.TextGroupingEngine;
import com.darkthornstudios.libraryscanner2.tracking.BookTrackingEngine;
import com.darkthornstudios.libraryscanner2.tracking.TrackedBook;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class BookTrackingEngineTest {

    @Test
    public void preservesTrackingIdAcrossNearbyFrames() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TrackedBook first = tracker.update(Collections.singletonList(candidate(0))).get(0);
        TrackedBook next = tracker.update(Collections.singletonList(candidate(10))).get(0);

        assertEquals(first.getId(), next.getId());
        assertEquals(2, tracker.getCurrentFrameNumber());
    }

    @Test
    public void assignsNewIdToSeparateBook() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        List<TrackedBook> books = tracker.update(List.of(candidate(0), candidate(300)));

        assertEquals(2, books.size());
        assertEquals(1, books.get(0).getId());
        assertEquals(2, books.get(1).getId());
    }

    @Test
    public void expiresBookAfterMoreThanFiveMissedFrames() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        tracker.update(Collections.singletonList(candidate(0)));

        for (int frame = 0; frame < 5; frame++) {
            assertEquals(1, tracker.update(Collections.emptyList()).size());
        }
        assertEquals(5, tracker.getTrackedBooks().get(0).getMissedFrames());
        assertEquals(0, tracker.update(Collections.emptyList()).size());
    }

    @Test
    public void resetStartsFreshFrameAndIdSequence() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        tracker.update(Collections.singletonList(candidate(0)));
        tracker.update(Collections.emptyList());

        tracker.reset();
        assertEquals(0, tracker.getCurrentFrameNumber());
        assertEquals(0, tracker.getTrackedBooks().size());
        assertEquals(1, tracker.update(Collections.singletonList(candidate(300))).get(0).getId());
        assertThrows(UnsupportedOperationException.class,
                () -> tracker.getTrackedBooks().clear());
    }

    private BookCandidate candidate(int x) {
        DetectedTextLine line = new DetectedTextLine(
                "Title", new TextBounds(x, 0, x + 100, 20), "HORIZONTAL", -1f);
        return new TextGroupingEngine().groupLines(Collections.singletonList(line)).get(0);
    }
}
