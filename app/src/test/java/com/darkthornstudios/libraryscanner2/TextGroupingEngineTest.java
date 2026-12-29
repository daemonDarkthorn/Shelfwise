package com.darkthornstudios.libraryscanner2;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;
import com.darkthornstudios.libraryscanner2.detection.TextGroupingEngine;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TextGroupingEngineTest {

    private final TextGroupingEngine engine = new TextGroupingEngine();

    @Test
    public void linePreservesTextOrientationConfidenceAndImmutableBounds() {
        TextBounds bounds = new TextBounds(10, 20, 110, 40);
        DetectedTextLine line = new DetectedTextLine("A title", bounds, "HORIZONTAL", 0.8f);

        assertEquals("A title", line.getText());
        assertEquals("HORIZONTAL", line.getOrientation());
        assertEquals(0.8f, line.getConfidence(), 0.001f);
        assertEquals(new TextBounds(10, 20, 110, 40), line.getBounds());
        assertEquals(100, line.getBounds().getWidth());
        assertEquals(20, line.getBounds().getHeight());
        assertNotSame(bounds, bounds.union(new TextBounds(100, 30, 120, 60)));
    }

    @Test
    public void groupsNearbyHorizontalLinesAndCreatesCandidateWithUnionBounds() {
        DetectedTextLine first = line("First", 0, 0, 100, 20, "HORIZONTAL");
        DetectedTextLine second = line("Second", 90, 5, 180, 25, "HORIZONTAL");

        List<BookCandidate> candidates = engine.groupLines(Arrays.asList(first, second));

        assertEquals(1, candidates.size());
        assertEquals(Arrays.asList(first, second), candidates.get(0).getLines());
        assertEquals(new TextBounds(0, 0, 180, 25), candidates.get(0).getBounds());
        assertEquals("HORIZONTAL", candidates.get(0).getOrientation());
        assertThrows(UnsupportedOperationException.class,
                () -> candidates.get(0).getLines().add(first));
    }

    @Test
    public void groupsNearbyVerticalLines() {
        DetectedTextLine first = line("North", 0, 0, 20, 100, "VERTICAL");
        DetectedTextLine second = line("Press", 5, 90, 25, 190, "VERTICAL");

        assertEquals(1, engine.groupLines(Arrays.asList(first, second)).size());
    }

    @Test
    public void keepsSpatiallySeparateBooksInSeparateCandidates() {
        DetectedTextLine firstBook = line("Book one", 0, 0, 100, 20, "HORIZONTAL");
        DetectedTextLine secondBook = line("Book two", 300, 0, 400, 20, "HORIZONTAL");

        List<BookCandidate> candidates = engine.groupLines(Arrays.asList(firstBook, secondBook));

        assertEquals(2, candidates.size());
        assertEquals(Collections.singletonList(firstBook), candidates.get(0).getLines());
        assertEquals(Collections.singletonList(secondBook), candidates.get(1).getLines());
    }

    @Test
    public void orientationUsesExistingAspectRatioThresholds() {
        assertEquals("HORIZONTAL", engine.detectOrientation(new TextBounds(0, 0, 125, 100)));
        assertEquals("VERTICAL", engine.detectOrientation(new TextBounds(0, 0, 80, 100)));
        assertEquals("SQUARE", engine.detectOrientation(new TextBounds(0, 0, 100, 100)));
        assertFalse(engine.groupLines(Collections.emptyList()).iterator().hasNext());
    }

    private DetectedTextLine line(String text, int left, int top, int right, int bottom,
                                  String orientation) {
        return new DetectedTextLine(text, new TextBounds(left, top, right, bottom), orientation, -1f);
    }
}
