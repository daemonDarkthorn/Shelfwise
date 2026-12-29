package com.darkthornstudios.libraryscanner2.tracking;

import com.darkthornstudios.libraryscanner2.detection.BookCandidate;
import com.darkthornstudios.libraryscanner2.detection.TextBounds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Matches book candidates across frames and expires tracks after missed observations. */
public final class BookTrackingEngine {

    private static final int MAX_MISSED_FRAMES = 5;
    private final List<TrackedBook> trackedBooks = new ArrayList<>();
    private int currentFrameNumber;
    private int nextBookId = 1;

    public List<TrackedBook> update(List<BookCandidate> candidates) {
        currentFrameNumber++;
        Set<Integer> matchedBookIds = new HashSet<>();

        for (BookCandidate candidate : candidates) {
            TrackedBook bestMatch = null;
            float bestScore = -Float.MAX_VALUE;
            TextBounds candidateBox = candidate.getBounds();

            for (TrackedBook trackedBook : trackedBooks) {
                if (matchedBookIds.contains(trackedBook.getId())) continue;
                if (trackedBook.getMissedFrames() > MAX_MISSED_FRAMES) continue;
                if (!trackedBook.getOrientation().equals(candidate.getOrientation())) continue;

                TextBounds trackedBox = trackedBook.getBounds();
                float iou = calculateIoU(candidateBox, trackedBox);
                float distance = calculateCentreDistance(candidateBox, trackedBox);
                float maxDimension = Math.max(
                        Math.max(candidateBox.getWidth(), candidateBox.getHeight()),
                        Math.max(trackedBox.getWidth(), trackedBox.getHeight()));
                float allowedDistance = Math.max(40f, maxDimension * 0.75f);
                boolean isMatch = iou >= 0.10f || distance <= allowedDistance;
                if (!isMatch) continue;

                float score = iou - (distance / allowedDistance) * 0.25f;
                if (score > bestScore) {
                    bestScore = score;
                    bestMatch = trackedBook;
                }
            }

            if (bestMatch != null) {
                bestMatch.update(candidate, currentFrameNumber);
                matchedBookIds.add(bestMatch.getId());
            } else {
                TrackedBook newBook = new TrackedBook(nextBookId++, candidate, currentFrameNumber);
                trackedBooks.add(newBook);
                matchedBookIds.add(newBook.getId());
            }
        }

        for (TrackedBook trackedBook : trackedBooks) {
            if (!matchedBookIds.contains(trackedBook.getId())) {
                trackedBook.markMissing();
            }
        }
        trackedBooks.removeIf(book -> book.getMissedFrames() > MAX_MISSED_FRAMES);
        return getTrackedBooks();
    }

    public List<TrackedBook> getTrackedBooks() {
        return Collections.unmodifiableList(new ArrayList<>(trackedBooks));
    }

    public int getCurrentFrameNumber() { return currentFrameNumber; }

    /** Starts a fresh tracking sequence; session concurrency remains ScanSessionController's job. */
    public void reset() {
        trackedBooks.clear();
        currentFrameNumber = 0;
        nextBookId = 1;
    }

    private float calculateIoU(TextBounds first, TextBounds second) {
        int intersectionWidth = Math.max(0,
                Math.min(first.getRight(), second.getRight())
                        - Math.max(first.getLeft(), second.getLeft()));
        int intersectionHeight = Math.max(0,
                Math.min(first.getBottom(), second.getBottom())
                        - Math.max(first.getTop(), second.getTop()));
        int intersectionArea = intersectionWidth * intersectionHeight;
        int firstArea = first.getWidth() * first.getHeight();
        int secondArea = second.getWidth() * second.getHeight();
        int unionArea = firstArea + secondArea - intersectionArea;
        if (unionArea <= 0) return 0f;
        return (float) intersectionArea / unionArea;
    }

    private float calculateCentreDistance(TextBounds first, TextBounds second) {
        float dx = first.getCenterX() - second.getCenterX();
        float dy = first.getCenterY() - second.getCenterY();
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
