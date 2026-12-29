package com.darkthornstudios.libraryscanner2.detection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Groups plain Java OCR line values using the scanner's existing spatial rules. */
public final class TextGroupingEngine {

    public String detectOrientation(TextBounds bounds) {
        if (bounds == null) return "UNKNOWN";
        int width = bounds.getWidth();
        int height = bounds.getHeight();
        if (width <= 0 || height <= 0) return "UNKNOWN";

        float aspectRatio = (float) width / height;
        if (aspectRatio >= 1.25f) return "HORIZONTAL";
        if (aspectRatio <= 0.80f) return "VERTICAL";
        return "SQUARE";
    }

    public List<BookCandidate> groupLines(List<DetectedTextLine> lines) {
        List<List<DetectedTextLine>> groups = new ArrayList<>();

        for (DetectedTextLine line : lines) {
            boolean grouped = false;
            for (List<DetectedTextLine> group : groups) {
                boolean matches = false;
                for (DetectedTextLine existing : group) {
                    if (shouldGroupLines(existing, line)) {
                        matches = true;
                        break;
                    }
                }
                if (matches) {
                    group.add(line);
                    grouped = true;
                    break;
                }
            }
            if (!grouped) {
                List<DetectedTextLine> group = new ArrayList<>();
                group.add(line);
                groups.add(group);
            }
        }

        List<BookCandidate> candidates = new ArrayList<>(groups.size());
        for (List<DetectedTextLine> group : groups) {
            candidates.add(new BookCandidate(group));
        }
        return Collections.unmodifiableList(candidates);
    }

    private boolean shouldGroupLines(DetectedTextLine first, DetectedTextLine second) {
        if (!first.getOrientation().equals(second.getOrientation())) return false;

        TextBounds a = first.getBounds();
        TextBounds b = second.getBounds();

        if ("VERTICAL".equals(first.getOrientation())) {
            int overlap = Math.max(0,
                    Math.min(a.getRight(), b.getRight())
                            - Math.max(a.getLeft(), b.getLeft()));
            int smallerWidth = Math.min(a.getWidth(), b.getWidth());
            if (smallerWidth <= 0) return false;
            float overlapRatio = (float) overlap / smallerWidth;
            float centerDistance = Math.abs(a.getCenterX() - b.getCenterX());
            return overlapRatio >= 0.30f
                    || centerDistance <= Math.max(20, smallerWidth * 0.5f);
        }

        if ("HORIZONTAL".equals(first.getOrientation())) {
            int overlap = Math.max(0,
                    Math.min(a.getBottom(), b.getBottom())
                            - Math.max(a.getTop(), b.getTop()));
            int smallerHeight = Math.min(a.getHeight(), b.getHeight());
            if (smallerHeight <= 0) return false;
            float overlapRatio = (float) overlap / smallerHeight;
            int horizontalGap = Math.max(0,
                    Math.max(a.getLeft(), b.getLeft())
                            - Math.min(a.getRight(), b.getRight()));
            return overlapRatio >= 0.30f
                    && horizontalGap <= Math.max(40, smallerHeight * 2);
        }
        return false;
    }
}
