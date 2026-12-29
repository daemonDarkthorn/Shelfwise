package com.darkthornstudios.libraryscanner2.observation;

import com.darkthornstudios.libraryscanner2.detection.DetectedTextLine;
import com.darkthornstudios.libraryscanner2.tracking.TrackedBook;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Accumulates bounded OCR evidence by active tracking ID. Calls must be supplied in
 * non-decreasing OCR frame order and made from one thread (the scanner's main callback thread).
 */
public final class TextObservationStabilizer {

    public static final class Config {
        public static final Config DEFAULT = new Config(32, 200, 5, 3, 5);

        private final int maxObservationsPerBook;
        private final int maxTextLength;
        private final int stabilityWindowFrames;
        private final int stableFrameAppearances;
        private final int temporaryExpiryFrames;

        public Config(
                int maxObservationsPerBook,
                int maxTextLength,
                int stabilityWindowFrames,
                int stableFrameAppearances,
                int temporaryExpiryFrames) {
            if (maxObservationsPerBook < 1) {
                throw new IllegalArgumentException("maxObservationsPerBook must be positive");
            }
            if (maxTextLength < 1) {
                throw new IllegalArgumentException("maxTextLength must be positive");
            }
            if (stabilityWindowFrames < 1) {
                throw new IllegalArgumentException("stabilityWindowFrames must be positive");
            }
            if (stableFrameAppearances < 1 || stableFrameAppearances > stabilityWindowFrames) {
                throw new IllegalArgumentException(
                        "stableFrameAppearances must fit in the stability window");
            }
            if (temporaryExpiryFrames < 1) {
                throw new IllegalArgumentException("temporaryExpiryFrames must be positive");
            }
            this.maxObservationsPerBook = maxObservationsPerBook;
            this.maxTextLength = maxTextLength;
            this.stabilityWindowFrames = stabilityWindowFrames;
            this.stableFrameAppearances = stableFrameAppearances;
            this.temporaryExpiryFrames = temporaryExpiryFrames;
        }

        public int getMaxObservationsPerBook() { return maxObservationsPerBook; }
        public int getMaxTextLength() { return maxTextLength; }
        public int getStabilityWindowFrames() { return stabilityWindowFrames; }
        public int getStableFrameAppearances() { return stableFrameAppearances; }
        public int getTemporaryExpiryFrames() { return temporaryExpiryFrames; }
    }

    private final Config config;
    private final Map<Integer, BookAccumulator> books = new LinkedHashMap<>();
    private int lastProcessedFrame = -1;

    public TextObservationStabilizer() {
        this(Config.DEFAULT);
    }

    public TextObservationStabilizer(Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /**
     * Processes active tracker output for one OCR-result frame. Evidence is consumed only
     * from books whose lastSeenFrame equals frameNumber. Passing the same frame again does
     * not ingest any additional evidence.
     */
    public List<BookTextSnapshot> processFrame(int frameNumber, List<TrackedBook> activeBooks) {
        Objects.requireNonNull(activeBooks, "activeBooks");
        if (frameNumber < lastProcessedFrame) {
            throw new IllegalArgumentException("OCR frames must be supplied in non-decreasing order");
        }
        boolean isNewFrame = frameNumber > lastProcessedFrame;
        if (isNewFrame) {
            lastProcessedFrame = frameNumber;
        }

        Set<Integer> activeIds = new HashSet<>();
        for (TrackedBook book : activeBooks) {
            activeIds.add(book.getId());
        }
        books.keySet().removeIf(trackingId -> !activeIds.contains(trackingId));

        if (isNewFrame) {
            for (TrackedBook book : activeBooks) {
                if (book.getLastSeenFrame() != frameNumber) {
                    continue;
                }
                BookAccumulator accumulator = books.computeIfAbsent(
                        book.getId(), ignored -> new BookAccumulator());
                for (DetectedTextLine line : book.getLines()) {
                    addObservation(accumulator, line, book.getId(), frameNumber);
                }
            }
        }

        pruneExpiredObservations(frameNumber);
        return createSnapshots(frameNumber, activeBooks);
    }

    public void reset() {
        books.clear();
        lastProcessedFrame = -1;
    }

    private void addObservation(
            BookAccumulator book,
            DetectedTextLine line,
            int trackingId,
            int frameNumber) {
        String displayText = cleanDisplayText(line.getText(), config.maxTextLength);
        String normalizedText = truncateCodePoints(
                normalizeForComparison(displayText), config.maxTextLength);
        if (normalizedText.isEmpty()) {
            return;
        }

        String orientation = line.getOrientation();
        ObservationKey key = new ObservationKey(normalizedText, orientation);
        Evidence evidence = book.observations.get(key);
        if (evidence == null) {
            while (book.observations.size() >= config.maxObservationsPerBook) {
                removeLeastRecentlySeen(book.observations);
            }
            evidence = new Evidence(displayText, normalizedText, orientation, frameNumber);
            book.observations.put(key, evidence);
        }
        evidence.record(frameNumber, config.stabilityWindowFrames);
    }

    private void removeLeastRecentlySeen(LinkedHashMap<ObservationKey, Evidence> observations) {
        ObservationKey oldestKey = null;
        int oldestFrame = Integer.MAX_VALUE;
        for (Map.Entry<ObservationKey, Evidence> entry : observations.entrySet()) {
            if (entry.getValue().lastSeenFrame < oldestFrame) {
                oldestFrame = entry.getValue().lastSeenFrame;
                oldestKey = entry.getKey();
            }
        }
        if (oldestKey != null) {
            observations.remove(oldestKey);
        }
    }

    private void pruneExpiredObservations(int frameNumber) {
        Iterator<Map.Entry<Integer, BookAccumulator>> bookIterator = books.entrySet().iterator();
        while (bookIterator.hasNext()) {
            BookAccumulator book = bookIterator.next().getValue();
            Iterator<Evidence> evidenceIterator = book.observations.values().iterator();
            while (evidenceIterator.hasNext()) {
                Evidence evidence = evidenceIterator.next();
                evidence.pruneToWindow(frameNumber, config.stabilityWindowFrames);
                if (frameNumber - evidence.lastSeenFrame >= config.temporaryExpiryFrames) {
                    evidenceIterator.remove();
                }
            }
            if (book.observations.isEmpty()) {
                bookIterator.remove();
            }
        }
    }

    private List<BookTextSnapshot> createSnapshots(int frameNumber, List<TrackedBook> activeBooks) {
        List<BookTextSnapshot> snapshots = new ArrayList<>();
        Set<Integer> addedIds = new LinkedHashSet<>();
        for (TrackedBook book : activeBooks) {
            if (!addedIds.add(book.getId())) {
                continue;
            }
            BookAccumulator accumulator = books.get(book.getId());
            List<TextObservation> observations = accumulator == null
                    ? Collections.emptyList()
                    : accumulator.createObservations(book.getId(), frameNumber, config);
            snapshots.add(new BookTextSnapshot(book.getId(), frameNumber, observations));
        }
        return Collections.unmodifiableList(snapshots);
    }

    private static String cleanDisplayText(String text, int maxCodePoints) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String compatible = Normalizer.normalize(text, Normalizer.Form.NFKC);
        StringBuilder cleaned = new StringBuilder(Math.min(compatible.length(), maxCodePoints));
        boolean pendingSpace = false;
        int storedCodePoints = 0;
        for (int offset = 0; offset < compatible.length() && storedCodePoints < maxCodePoints;) {
            int codePoint = compatible.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                pendingSpace = cleaned.length() > 0;
                continue;
            }
            if (pendingSpace) {
                if (storedCodePoints + 2 > maxCodePoints) {
                    break;
                }
                cleaned.append(' ');
                storedCodePoints++;
            }
            pendingSpace = false;
            cleaned.appendCodePoint(codePoint);
            storedCodePoints++;
        }
        return cleaned.toString();
    }

    private static String normalizeForComparison(String displayText) {
        String lowerCase = displayText.toLowerCase(Locale.ROOT);
        StringBuilder normalized = new StringBuilder(lowerCase.length());
        boolean pendingSpace = false;
        for (int offset = 0; offset < lowerCase.length();) {
            int codePoint = lowerCase.codePointAt(offset);
            offset += Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || isPunctuation(type)) {
                pendingSpace = normalized.length() > 0;
                continue;
            }
            if (pendingSpace) {
                normalized.append(' ');
            }
            pendingSpace = false;
            normalized.appendCodePoint(codePoint);
        }
        return normalized.toString();
    }

    private static String truncateCodePoints(String value, int maxCodePoints) {
        int codePointCount = value.codePointCount(0, value.length());
        if (codePointCount <= maxCodePoints) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }

    private static boolean isPunctuation(int characterType) {
        return characterType == Character.CONNECTOR_PUNCTUATION
                || characterType == Character.DASH_PUNCTUATION
                || characterType == Character.START_PUNCTUATION
                || characterType == Character.END_PUNCTUATION
                || characterType == Character.INITIAL_QUOTE_PUNCTUATION
                || characterType == Character.FINAL_QUOTE_PUNCTUATION
                || characterType == Character.OTHER_PUNCTUATION;
    }

    private static final class BookAccumulator {
        private final LinkedHashMap<ObservationKey, Evidence> observations = new LinkedHashMap<>();

        private List<TextObservation> createObservations(
                int trackingId,
                int frameNumber,
                Config config) {
            List<TextObservation> result = new ArrayList<>(observations.size());
            for (Evidence evidence : observations.values()) {
                TextObservation.Stability stability =
                        evidence.recentFrames.size() >= config.stableFrameAppearances
                                ? TextObservation.Stability.STABLE
                                : TextObservation.Stability.TEMPORARY;
                result.add(new TextObservation(
                        trackingId,
                        evidence.displayText,
                        evidence.normalizedText,
                        evidence.orientation,
                        evidence.firstSeenFrame,
                        evidence.lastSeenFrame,
                        evidence.recentFrames.size(),
                        stability));
            }
            return result;
        }
    }

    private static final class Evidence {
        private final String displayText;
        private final String normalizedText;
        private final String orientation;
        private final int firstSeenFrame;
        private final Deque<Integer> recentFrames = new ArrayDeque<>();
        private int lastSeenFrame;

        private Evidence(String displayText, String normalizedText, String orientation, int frameNumber) {
            this.displayText = displayText;
            this.normalizedText = normalizedText;
            this.orientation = orientation;
            this.firstSeenFrame = frameNumber;
            this.lastSeenFrame = frameNumber;
            this.recentFrames.addLast(frameNumber);
        }

        private void record(int frameNumber, int windowSize) {
            if (lastSeenFrame == frameNumber) {
                return;
            }
            lastSeenFrame = frameNumber;
            recentFrames.addLast(frameNumber);
            pruneToWindow(frameNumber, windowSize);
        }

        private void pruneToWindow(int frameNumber, int windowSize) {
            int firstFrameInWindow = frameNumber - windowSize + 1;
            while (!recentFrames.isEmpty() && recentFrames.peekFirst() < firstFrameInWindow) {
                recentFrames.removeFirst();
            }
        }
    }

    private static final class ObservationKey {
        private final String normalizedText;
        private final String orientation;

        private ObservationKey(String normalizedText, String orientation) {
            this.normalizedText = normalizedText;
            this.orientation = orientation;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof ObservationKey)) return false;
            ObservationKey other = (ObservationKey) object;
            return normalizedText.equals(other.normalizedText)
                    && orientation.equals(other.orientation);
        }

        @Override
        public int hashCode() {
            return 31 * normalizedText.hashCode() + orientation.hashCode();
        }
    }
}
