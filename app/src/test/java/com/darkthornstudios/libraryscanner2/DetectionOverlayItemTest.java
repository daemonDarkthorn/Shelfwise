package com.darkthornstudios.libraryscanner2;

import com.darkthornstudios.libraryscanner2.overlay.DetectionOverlayItem;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DetectionOverlayItemTest {

    @Test
    public void storesMappedBoundsTrackingStateAndRecognisedText() {
        DetectionOverlayItem item = new DetectionOverlayItem(
                17,
                12.5f,
                24f,
                210.5f,
                430f,
                DetectionOverlayItem.DetectionState.NEW_CANDIDATE,
                "A recognised title");

        assertEquals(17, item.getTrackingId());
        assertEquals(12.5f, item.getLeft(), 0.001f);
        assertEquals(24f, item.getTop(), 0.001f);
        assertEquals(210.5f, item.getRight(), 0.001f);
        assertEquals(430f, item.getBottom(), 0.001f);
        assertEquals(DetectionOverlayItem.DetectionState.NEW_CANDIDATE, item.getState());
        assertEquals("A recognised title", item.getRecognisedText());
    }

    @Test
    public void permitsEmptyRecognisedTextForTrackedBookWithoutText() {
        DetectionOverlayItem item = new DetectionOverlayItem(
                3, 0f, 0f, 20f, 40f,
                DetectionOverlayItem.DetectionState.ESTABLISHED_TRACK,
                null);

        assertEquals("", item.getRecognisedText());
        assertEquals(DetectionOverlayItem.DetectionState.ESTABLISHED_TRACK, item.getState());
    }
}
