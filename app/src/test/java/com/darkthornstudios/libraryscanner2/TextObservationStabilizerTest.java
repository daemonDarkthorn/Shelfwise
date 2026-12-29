package com.darkthornstudios.libraryscanner2;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;
import com.darkthornstudios.libraryscanner2.detection.TextGroupingEngine;
import com.darkthornstudios.libraryscanner2.observation.BookTextSnapshot;
import com.darkthornstudios.libraryscanner2.observation.TextObservation;
import com.darkthornstudios.libraryscanner2.observation.TextObservationStabilizer;
import com.darkthornstudios.libraryscanner2.tracking.BookTrackingEngine;
import com.darkthornstudios.libraryscanner2.tracking.TrackedBook;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class TextObservationStabilizerTest {

    @Test
    public void threeAppearancesWithinFiveFramesProduceStableObservation() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        BookTextSnapshot snapshot = null;

        for (int frame = 1; frame <= 3; frame++) {
            snapshot = process(tracker, stabilizer, "The Hobbit", 0, "HORIZONTAL");
        }

        assertEquals(1, snapshot.getStableObservations().size());
        assertEquals(3, snapshot.getStableObservations().get(0).getRecentFrameCount());
    }

    @Test
    public void repeatedTextWithinOneFrameCountsOnlyOnce() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<DetectedTextLine> duplicateLines = List.of(
                line("Repeated", 0, 0, 100, 20, "HORIZONTAL"),
                line("Repeated", 5, 0, 105, 20, "HORIZONTAL"));
        List<TrackedBook> books = tracker.update(List.of(candidate(duplicateLines)));

        TextObservation observation = stabilizer.processFrame(1, books)
                .get(0).getObservations().get(0);

        assertEquals(1, observation.getRecentFrameCount());
    }

    @Test
    public void processingSameFrameTwiceDoesNotIncreaseEvidence() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<TrackedBook> books = tracker.update(List.of(candidate("The Hobbit", 0, "HORIZONTAL")));

        BookTextSnapshot first = stabilizer.processFrame(1, books).get(0);
        BookTextSnapshot repeated = stabilizer.processFrame(1, books).get(0);

        assertEquals(first, repeated);
        assertEquals(1, repeated.getObservations().get(0).getRecentFrameCount());
    }

    @Test
    public void stableObservationBecomesTemporaryAsEvidenceLeavesRollingWindow() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        for (int frame = 1; frame <= 3; frame++) {
            process(tracker, stabilizer, "The Hobbit", 0, "HORIZONTAL");
        }

        BookTextSnapshot snapshot = null;
        for (int frame = 4; frame <= 7; frame++) {
            snapshot = process(tracker, stabilizer, "Other Text", 0, "HORIZONTAL");
        }

        TextObservation oldReading = find(snapshot, "the hobbit", "HORIZONTAL");
        assertEquals(TextObservation.Stability.TEMPORARY, oldReading.getStability());
        assertEquals(1, oldReading.getRecentFrameCount());
    }

    @Test
    public void staleTemporaryObservationExpiresAfterFiveFramesWithoutSightings() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "Old Reading", 0, "HORIZONTAL");

        BookTextSnapshot snapshot = null;
        for (int frame = 2; frame <= 6; frame++) {
            snapshot = process(tracker, stabilizer, "Current Reading", 0, "HORIZONTAL");
        }

        assertFalse(hasObservation(snapshot, "old reading", "HORIZONTAL"));
        assertTrue(hasObservation(snapshot, "current reading", "HORIZONTAL"));
    }

    @Test
    public void punctuationAndSpacingDifferencesShareNormalizedKey() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "The:   Hobbit", 0, "HORIZONTAL");
        BookTextSnapshot snapshot = process(tracker, stabilizer, "the hobbit.", 0, "HORIZONTAL");

        assertEquals(1, snapshot.getObservations().size());
        TextObservation observation = snapshot.getObservations().get(0);
        assertEquals("the hobbit", observation.getNormalizedText());
        assertEquals("The: Hobbit", observation.getDisplayText());
        assertEquals(2, observation.getRecentFrameCount());
    }

    @Test
    public void unicodeCompatibilityFormsShareNormalizedKey() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "Ａ Book", 0, "HORIZONTAL");
        BookTextSnapshot snapshot = process(tracker, stabilizer, "A Book", 0, "HORIZONTAL");

        assertEquals(1, snapshot.getObservations().size());
        assertEquals("a book", snapshot.getObservations().get(0).getNormalizedText());
    }

    @Test
    public void partialReadingsRemainSeparateFromLongerReadings() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "The Glass", 0, "HORIZONTAL");
        BookTextSnapshot snapshot = process(tracker, stabilizer, "The Glass Hotel", 0, "HORIZONTAL");

        assertEquals(2, snapshot.getObservations().size());
        assertEquals(1, find(snapshot, "the glass", "HORIZONTAL").getRecentFrameCount());
        assertEquals(1, find(snapshot, "the glass hotel", "HORIZONTAL").getRecentFrameCount());
    }

    @Test
    public void identicalTextOnDifferentTrackingIdsRemainsIndependent() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<BookCandidate> candidates = List.of(
                candidate("Shared Title", 0, "HORIZONTAL"),
                candidate("Shared Title", 300, "HORIZONTAL"));
        List<BookTextSnapshot> snapshots = stabilizer.processFrame(1, tracker.update(candidates));

        assertEquals(2, snapshots.size());
        assertNotEquals(snapshots.get(0).getTrackingId(), snapshots.get(1).getTrackingId());
        assertEquals("shared title", snapshots.get(0).getObservations().get(0).getNormalizedText());
        assertEquals("shared title", snapshots.get(1).getObservations().get(0).getNormalizedText());
        assertEquals(1, snapshots.get(0).getObservations().get(0).getRecentFrameCount());
        assertEquals(1, snapshots.get(1).getObservations().get(0).getRecentFrameCount());
    }

    @Test
    public void horizontalAndVerticalObservationsRemainDistinct() {
        BookTrackingEngine horizontalTracker = new BookTrackingEngine();
        BookTrackingEngine verticalTracker = new BookTrackingEngine();
        TrackedBook horizontal = horizontalTracker.update(
                List.of(candidate("Shelf Text", 0, "HORIZONTAL"))).get(0);
        TrackedBook vertical = verticalTracker.update(
                List.of(candidate("Shelf Text", 0, "VERTICAL"))).get(0);
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();

        BookTextSnapshot snapshot = stabilizer.processFrame(1, List.of(horizontal, vertical)).get(0);

        assertEquals(2, snapshot.getObservations().size());
        assertEquals("HORIZONTAL", snapshot.getObservations().get(0).getOrientation());
        assertEquals("VERTICAL", snapshot.getObservations().get(1).getOrientation());
    }

    @Test
    public void missedTrackDoesNotContributeNewEvidence() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "The Hobbit", 0, "HORIZONTAL");

        List<TrackedBook> missedTracks = tracker.update(Collections.emptyList());
        BookTextSnapshot snapshot = stabilizer.processFrame(2, missedTracks).get(0);

        assertEquals(1, snapshot.getObservations().size());
        assertEquals(1, snapshot.getObservations().get(0).getRecentFrameCount());
        assertEquals(1, snapshot.getObservations().get(0).getLastSeenFrame());
    }

    @Test
    public void observationsAreRemovedWhenTrackingIdDisappears() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<TrackedBook> firstFrame = tracker.update(
                List.of(candidate("The Hobbit", 0, "HORIZONTAL")));
        int trackingId = firstFrame.get(0).getId();
        stabilizer.processFrame(1, firstFrame);

        List<BookTextSnapshot> snapshots = stabilizer.processFrame(2, Collections.emptyList());
        assertTrue(snapshots.isEmpty());

        List<BookTextSnapshot> reintroducedWithoutFreshDetection = stabilizer.processFrame(3, firstFrame);
        assertEquals(trackingId, reintroducedWithoutFreshDetection.get(0).getTrackingId());
        assertTrue(reintroducedWithoutFreshDetection.get(0).getObservations().isEmpty());
    }

    @Test
    public void resetClearsStateAndAllowsNewFrameSequence() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        process(tracker, stabilizer, "The Hobbit", 0, "HORIZONTAL");

        stabilizer.reset();
        tracker.reset();
        BookTextSnapshot snapshot = process(tracker, stabilizer, "The Hobbit", 0, "HORIZONTAL");

        assertEquals(1, snapshot.getObservations().size());
        assertEquals(1, snapshot.getObservations().get(0).getRecentFrameCount());
        assertEquals(1, snapshot.getObservations().get(0).getFirstSeenFrame());
    }

    @Test
    public void configuredCapacityAndTextLengthLimitsAreRespected() {
        TextObservationStabilizer.Config config =
                new TextObservationStabilizer.Config(2, 10, 5, 3, 5);
        TextObservationStabilizer stabilizer = new TextObservationStabilizer(config);
        BookTrackingEngine tracker = new BookTrackingEngine();
        process(tracker, stabilizer, "123456789012345", 0, "HORIZONTAL");
        process(tracker, stabilizer, "Second Reading", 0, "HORIZONTAL");
        BookTextSnapshot snapshot = process(tracker, stabilizer, "Third Reading", 0, "HORIZONTAL");

        assertEquals(2, snapshot.getObservations().size());
        for (TextObservation observation : snapshot.getObservations()) {
            assertTrue(observation.getDisplayText().codePointCount(
                    0, observation.getDisplayText().length()) <= 10);
        }
    }

    @Test
    public void identicalFrameSequenceProducesIdenticalSnapshots() {
        TextObservationStabilizer firstStabilizer = new TextObservationStabilizer();
        TextObservationStabilizer secondStabilizer = new TextObservationStabilizer();
        BookTrackingEngine firstTracker = new BookTrackingEngine();
        BookTrackingEngine secondTracker = new BookTrackingEngine();
        List<BookTextSnapshot> firstSequence = new ArrayList<>();
        List<BookTextSnapshot> secondSequence = new ArrayList<>();
        String[] readings = {"A Title", "A: Title", "A Title", "Different", "A Title"};

        for (String reading : readings) {
            firstSequence.add(process(firstTracker, firstStabilizer, reading, 0, "HORIZONTAL"));
            secondSequence.add(process(secondTracker, secondStabilizer, reading, 0, "HORIZONTAL"));
        }

        assertEquals(firstSequence, secondSequence);
    }

    @Test
    public void rejectsOutOfOrderFrames() {
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        stabilizer.processFrame(2, Collections.emptyList());
        try {
            stabilizer.processFrame(1, Collections.emptyList());
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("non-decreasing"));
            return;
        }
        throw new AssertionError("Expected out-of-order frame rejection");
    }

    private BookTextSnapshot process(
            BookTrackingEngine tracker,
            TextObservationStabilizer stabilizer,
            String text,
            int x,
            String orientation) {
        List<TrackedBook> trackedBooks = tracker.update(
                List.of(candidate(text, x, orientation)));
        return stabilizer.processFrame(tracker.getCurrentFrameNumber(), trackedBooks).get(0);
    }

    private BookCandidate candidate(String text, int x, String orientation) {
        return candidate(List.of(line(text,
                x,
                0,
                x + ("VERTICAL".equals(orientation) ? 20 : 100),
                "VERTICAL".equals(orientation) ? 100 : 20,
                orientation)));
    }

    private BookCandidate candidate(List<DetectedTextLine> lines) {
        return new TextGroupingEngine().groupLines(lines).get(0);
    }

    private DetectedTextLine line(
            String text, int left, int top, int right, int bottom, String orientation) {
        return new DetectedTextLine(
                text,
                new TextBounds(left, top, right, bottom),
                orientation,
                -1f);
    }

    private TextObservation find(BookTextSnapshot snapshot, String normalizedText, String orientation) {
        for (TextObservation observation : snapshot.getObservations()) {
            if (observation.getNormalizedText().equals(normalizedText)
                    && observation.getOrientation().equals(orientation)) {
                return observation;
            }
        }
        throw new AssertionError("Observation not found: " + normalizedText + " / " + orientation);
    }

    private boolean hasObservation(BookTextSnapshot snapshot, String normalizedText, String orientation) {
        for (TextObservation observation : snapshot.getObservations()) {
            if (observation.getNormalizedText().equals(normalizedText)
                    && observation.getOrientation().equals(orientation)) {
                return true;
            }
        }
        return false;
    }
}
