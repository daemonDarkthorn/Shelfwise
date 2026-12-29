package com.darkthornstudios.libraryscanner2;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;
import com.darkthornstudios.libraryscanner2.detection.TextGroupingEngine;
import com.darkthornstudios.libraryscanner2.observation.BookTextSnapshot;
import com.darkthornstudios.libraryscanner2.observation.TextObservation;
import com.darkthornstudios.libraryscanner2.observation.TextObservationStabilizer;
import com.darkthornstudios.libraryscanner2.recognition.BookRecognitionResult;
import com.darkthornstudios.libraryscanner2.recognition.BookTextRecognitionEngine;
import com.darkthornstudios.libraryscanner2.recognition.TextRole;
import com.darkthornstudios.libraryscanner2.recognition.TextRoleCandidate;
import com.darkthornstudios.libraryscanner2.tracking.BookTrackingEngine;
import com.darkthornstudios.libraryscanner2.tracking.TrackedBook;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class BookTextRecognitionEngineTest {
    @Test public void explicitAuthorPrefixProducesAuthorHypothesis() {
        BookRecognitionResult result = stableResult("By Ursula K. Le Guin", "HORIZONTAL");
        assertTrue(hasRole(result, TextRole.AUTHOR));
        TextRoleCandidate author = firstRole(result, TextRole.AUTHOR);
        assertTrue(author.getEvidenceScore() >= 85);
        assertTrue(author.getEvidence().getSignals().toString().contains("Explicit author prefix"));
    }

    @Test public void multipleNameTokensMayProduceAuthorHypothesis() {
        assertTrue(hasRole(stableResult("Ursula K Le Guin", "HORIZONTAL"), TextRole.AUTHOR));
    }

    @Test public void initialsMayProduceAuthorHypothesis() {
        assertTrue(hasRole(stableResult("J. R. R. Tolkien", "VERTICAL"), TextRole.AUTHOR));
    }

    @Test public void publisherVocabularyProducesSupportingHypothesis() {
        assertTrue(hasRole(stableResult("Penguin Books", "HORIZONTAL"), TextRole.PUBLISHER));
        assertTrue(hasRole(stableResult("Acme Verlag", "HORIZONTAL"), TextRole.PUBLISHER));
        assertTrue(hasRole(stableResult("\u793a\u4f8b\u51fa\u7248\u793e", "VERTICAL"), TextRole.PUBLISHER));
    }

    @Test public void ordinaryBooksPhraseDoesNotTriggerPublisherClassification() {
        assertFalse(hasRole(stableResult("Books I Like", "HORIZONTAL"), TextRole.PUBLISHER));
    }

    @Test public void subtitlePunctuationProducesWeakHypothesisAndPreservesText() {
        BookRecognitionResult result = stableResult("Gardens: A Field Guide", "HORIZONTAL");
        TextRoleCandidate subtitle = firstRole(result, TextRole.SUBTITLE);
        assertEquals("Gardens: A Field Guide", subtitle.getDisplayText());
        assertEquals(15, subtitle.getEvidence().getLexicalPoints());
    }

    @Test public void oneLineWithoutStrongCueRemainsAmbiguous() {
        BookRecognitionResult result = stableResult("The Hobbit", "HORIZONTAL");
        assertEquals(BookRecognitionResult.Status.AMBIGUOUS, result.getStatus());
        assertTrue(hasRole(result, TextRole.TITLE));
        assertTrue(hasRole(result, TextRole.OTHER));
    }

    @Test public void temporaryCandidatesAreProvisionalAndNeverUsable() {
        BookRecognitionResult result = observe("By Ada Lovelace", "HORIZONTAL", 1);
        assertEquals(BookRecognitionResult.Status.INCOMPLETE, result.getStatus());
        TextRoleCandidate author = firstRole(result, TextRole.AUTHOR);
        assertTrue(author.isProvisional());
        assertEquals(TextObservation.Stability.TEMPORARY, author.getStability());
    }

    @Test public void scoreIncreasesWhenEvidenceBecomesStable() {
        Harness harness = new Harness();
        BookRecognitionResult first = harness.next("By Ada Lovelace", "HORIZONTAL");
        harness.next("By Ada Lovelace", "HORIZONTAL");
        BookRecognitionResult stable = harness.next("By Ada Lovelace", "HORIZONTAL");
        assertTrue(firstRole(stable, TextRole.AUTHOR).getEvidenceScore()
                > firstRole(first, TextRole.AUTHOR).getEvidenceScore());
    }

    @Test public void horizontalAndVerticalObservationsRemainSeparate() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<BookCandidate> candidates = List.of(candidate("River Town", 0, "HORIZONTAL"),
                candidate("River Town", 300, "VERTICAL"));
        List<BookTextSnapshot> snapshots = stabilizer.processFrame(1, tracker.update(candidates));
        assertEquals(2, snapshots.size());
        assertEquals("HORIZONTAL", snapshots.get(0).getObservations().get(0).getOrientation());
        assertEquals("VERTICAL", snapshots.get(1).getObservations().get(0).getOrientation());
        assertNotEquals(snapshots.get(0).getTrackingId(), snapshots.get(1).getTrackingId());
    }

    @Test public void partialReadingsRemainSeparate() {
        Harness harness = new Harness();
        harness.next("The Wind", "HORIZONTAL");
        BookRecognitionResult result = harness.next("The Wind Rises", "HORIZONTAL");
        assertTrue(result.getCandidates().stream().anyMatch(c -> c.getDisplayText().equals("The Wind")));
        assertTrue(result.getCandidates().stream().anyMatch(c -> c.getDisplayText().equals("The Wind Rises")));
    }

    @Test public void trackingIdsRemainIndependent() {
        BookTrackingEngine tracker = new BookTrackingEngine();
        TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        List<BookCandidate> candidates = new ArrayList<>();
        candidates.add(candidate("By Ada Lovelace", 0, "HORIZONTAL"));
        candidates.add(candidate("By Ada Lovelace", 300, "HORIZONTAL"));
        List<TrackedBook> tracks = tracker.update(candidates);
        List<BookTextSnapshot> snapshots = stabilizer.processFrame(1, tracks);
        BookRecognitionResult first = new BookTextRecognitionEngine().recognize(snapshots.get(0));
        BookRecognitionResult second = new BookTextRecognitionEngine().recognize(snapshots.get(1));
        assertNotEquals(first.getTrackingId(), second.getTrackingId());
        assertTrue(hasRole(first, TextRole.AUTHOR));
        assertTrue(hasRole(second, TextRole.AUTHOR));
    }

    @Test public void candidatesDisappearAsObservationExpires() {
        Harness harness = new Harness();
        harness.next("By Ada Lovelace", "HORIZONTAL");
        harness.next("By Ada Lovelace", "HORIZONTAL");
        BookRecognitionResult result = harness.next("By Ada Lovelace", "HORIZONTAL");
        for (int i = 0; i < 5; i++) result = harness.next();
        assertFalse(hasRole(result, TextRole.AUTHOR));
        assertEquals(BookRecognitionResult.Status.INCOMPLETE, result.getStatus());
    }

    @Test public void emptySnapshotIsIncomplete() {
        BookRecognitionResult result = new BookTextRecognitionEngine().recognize(
                new BookTextSnapshot(9, 12, Collections.emptyList()));
        assertEquals(BookRecognitionResult.Status.INCOMPLETE, result.getStatus());
        assertTrue(result.getCandidates().isEmpty());
    }

    @Test public void textWithoutRoleCuesRemainsUnclassified() {
        BookRecognitionResult result = stableResult("12345", "SQUARE");
        assertTrue(hasRole(result, TextRole.OTHER));
        assertFalse(hasRole(result, TextRole.AUTHOR));
        assertFalse(hasRole(result, TextRole.TITLE));
    }

    @Test public void ambiguousTextCanHaveMultipleRoleHypotheses() {
        BookRecognitionResult result = stableResult("James Cook: New Worlds", "HORIZONTAL");
        assertTrue(hasRole(result, TextRole.AUTHOR));
        assertTrue(hasRole(result, TextRole.SUBTITLE));
        assertTrue(hasRole(result, TextRole.OTHER));
    }

    @Test public void outputIsDeterministic() {
        BookTextSnapshot snapshot = stableSnapshot("By Ada Lovelace", "HORIZONTAL");
        BookTextRecognitionEngine engine = new BookTextRecognitionEngine();
        assertEquals(signature(engine.recognize(snapshot)), signature(engine.recognize(snapshot)));
    }

    @Test public void publisherVocabularyCanBeConfigured() {
        BookTextRecognitionEngine engine = new BookTextRecognitionEngine(Set.of("imprint"));
        Harness harness = new Harness(engine);
        assertTrue(hasRole(harness.next("Example Imprint", "HORIZONTAL"), TextRole.PUBLISHER));
    }

    private static BookRecognitionResult stableResult(String text, String orientation) {
        Harness harness = new Harness();
        harness.next(text, orientation);
        harness.next(text, orientation);
        return harness.next(text, orientation);
    }

    private static BookTextSnapshot stableSnapshot(String text, String orientation) {
        Harness harness = new Harness();
        harness.next(text, orientation);
        harness.next(text, orientation);
        return harness.nextSnapshot(text, orientation);
    }

    private static BookRecognitionResult observe(String text, String orientation, int count) {
        Harness harness = new Harness();
        BookRecognitionResult result = null;
        for (int i = 0; i < count; i++) result = harness.next(text, orientation);
        return result;
    }

    private static boolean hasRole(BookRecognitionResult result, TextRole role) {
        return result.getCandidates().stream().anyMatch(candidate -> candidate.getRole() == role);
    }

    private static TextRoleCandidate firstRole(BookRecognitionResult result, TextRole role) {
        return result.getCandidates().stream().filter(candidate -> candidate.getRole() == role)
                .findFirst().orElseThrow(AssertionError::new);
    }

    private static String signature(BookRecognitionResult result) {
        StringBuilder value = new StringBuilder().append(result.getTrackingId()).append(':')
                .append(result.getFrameNumber()).append(':').append(result.getStatus());
        for (TextRoleCandidate candidate : result.getCandidates()) {
            value.append('|').append(candidate.getRole()).append('/').append(candidate.getDisplayText())
                    .append('/').append(candidate.getOrientation()).append('/').append(candidate.getEvidenceScore());
        }
        return value.toString();
    }

    private static BookCandidate candidate(String text, int x, String orientation) {
        return new TextGroupingEngine().groupLines(Collections.singletonList(
                new DetectedTextLine(text, new TextBounds(x, 0, x + 180, 25), orientation, -1f))).get(0);
    }

    private static final class Harness {
        private final BookTrackingEngine tracker = new BookTrackingEngine();
        private final TextObservationStabilizer stabilizer = new TextObservationStabilizer();
        private final BookTextRecognitionEngine engine;

        private Harness() { this(new BookTextRecognitionEngine()); }
        private Harness(BookTextRecognitionEngine engine) { this.engine = engine; }

        private BookRecognitionResult next(String... texts) {
            return engine.recognize(nextSnapshot(texts));
        }

        private BookTextSnapshot nextSnapshot(String... texts) {
            List<BookCandidate> candidates = new ArrayList<>();
            int x = 0;
            for (String text : texts) {
                String orientation = "HORIZONTAL";
                if (text.startsWith("VERTICAL|")) {
                    orientation = "VERTICAL";
                    text = text.substring("VERTICAL|".length());
                }
                candidates.add(candidate(text, x, orientation));
                x += 300;
            }
            List<TrackedBook> books = tracker.update(candidates);
            return stabilizer.processFrame(tracker.getCurrentFrameNumber(), books).get(0);
        }

        private BookRecognitionResult next(String text, String orientation) {
            return engine.recognize(nextSnapshot(text, orientation));
        }

        private BookTextSnapshot nextSnapshot(String text, String orientation) {
            List<TrackedBook> books = tracker.update(Collections.singletonList(
                    new TextGroupingEngine().groupLines(Collections.singletonList(
                            new DetectedTextLine(text, new TextBounds(0, 0, 180, 25), orientation, -1f))).get(0)));
            return stabilizer.processFrame(tracker.getCurrentFrameNumber(), books).get(0);
        }

        private BookRecognitionResult next() {
            List<TrackedBook> books = tracker.update(Collections.emptyList());
            return engine.recognize(stabilizer.processFrame(tracker.getCurrentFrameNumber(), books).get(0));
        }
    }
}
