package com.darkthornstudios.libraryscanner2.recognition;

import com.darkthornstudios.libraryscanner2.observation.BookTextSnapshot;
import com.darkthornstudios.libraryscanner2.observation.TextObservation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Stateless, deterministic rule-based recognition over stabilised plain Java observations. */
public final class BookTextRecognitionEngine {
    /** Explicit evidence weights; total points are not statistically calibrated probabilities. */
    public static final int STABLE_POINTS = 30;
    public static final int TEMPORARY_POINTS = 5;
    public static final int RECURRENCE_POINTS_PER_FRAME = 5;
    public static final int MAX_RECURRENCE_POINTS = 15;
    public static final int MAX_RECENCY_POINTS = 15;
    public static final int EXPLICIT_AUTHOR_POINTS = 40;
    public static final int NAME_PATTERN_POINTS = 15;
    public static final int PUBLISHER_VOCABULARY_POINTS = 20;
    public static final int SUBTITLE_PUNCTUATION_POINTS = 15;
    public static final int WEAK_TITLE_SHAPE_POINTS = 10;
    public static final int USABLE_SCORE = 85;

    private static final Set<String> PUBLISHER_WORDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("press", "publishing", "publisher", "publishers",
                    "books", "verlag", "editorial")));
    private static final String PUBLISHER_CJK = "\u51fa\u7248\u793e";

    private final Set<String> publisherVocabulary;

    public BookTextRecognitionEngine() {
        this(PUBLISHER_WORDS);
    }

    /** Allows a bounded app-provided local vocabulary without external lookup. */
    public BookTextRecognitionEngine(Set<String> publisherVocabulary) {
        Objects.requireNonNull(publisherVocabulary, "publisherVocabulary");
        if (publisherVocabulary.size() > 128) {
            throw new IllegalArgumentException("Publisher vocabulary is limited to 128 entries");
        }
        Set<String> normalized = new HashSet<>();
        for (String word : publisherVocabulary) {
            if (word == null || word.trim().isEmpty() || word.length() > 40) {
                throw new IllegalArgumentException("Publisher vocabulary entries must be 1-40 characters");
            }
            normalized.add(word.toLowerCase(Locale.ROOT));
        }
        this.publisherVocabulary = Collections.unmodifiableSet(normalized);
    }

    public BookRecognitionResult recognize(BookTextSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        List<TextRoleCandidate> candidates = new ArrayList<>();
        for (TextObservation observation : snapshot.getObservations()) {
            candidates.addAll(classify(snapshot.getFrameNumber(), observation));
        }
        candidates.sort(Comparator.comparingInt(TextRoleCandidate::getEvidenceScore).reversed()
                .thenComparing(candidate -> candidate.getRole().ordinal())
                .thenComparing(TextRoleCandidate::getDisplayText)
                .thenComparing(TextRoleCandidate::getOrientation));

        BookRecognitionResult.Status status = determineStatus(candidates);
        return new BookRecognitionResult(snapshot.getTrackingId(), snapshot.getFrameNumber(),
                candidates, status);
    }

    private List<TextRoleCandidate> classify(int frame, TextObservation observation) {
        List<TextRoleCandidate> results = new ArrayList<>();
        int stability = observation.getStability() == TextObservation.Stability.STABLE
                ? STABLE_POINTS : TEMPORARY_POINTS;
        int recurrence = Math.min(MAX_RECURRENCE_POINTS,
                Math.max(0, observation.getRecentFrameCount()) * RECURRENCE_POINTS_PER_FRAME);
        int age = Math.max(0, frame - observation.getLastSeenFrame());
        int recency = Math.max(0, MAX_RECENCY_POINTS - age * 5);
        String text = observation.getDisplayText();
        String lower = text.toLowerCase(Locale.ROOT).trim();

        addCandidate(results, observation, TextRole.OTHER, stability, recurrence, recency, 0,
                signals(observation, stability, recurrence, recency, "No role-specific evidence; retained as unclassified text"));

        boolean explicitBy = lower.matches("^by\\b[\\s:,-].+");
        if (explicitBy) {
            addCandidate(results, observation, TextRole.AUTHOR, stability, recurrence, recency,
                    EXPLICIT_AUTHOR_POINTS,
                    signals(observation, stability, recurrence, recency,
                            "Explicit author prefix: By", "Prefix is a lexical cue, not metadata verification"));
        } else if (looksLikeName(text)) {
            addCandidate(results, observation, TextRole.AUTHOR, stability, recurrence, recency,
                    NAME_PATTERN_POINTS,
                    signals(observation, stability, recurrence, recency,
                            "Name-like tokens or initials (weak lexical cue)",
                            "Capitalisation alone is not treated as proof of an author"));
        }

        if (containsPublisherCue(lower)) {
            addCandidate(results, observation, TextRole.PUBLISHER, stability, recurrence, recency,
                    PUBLISHER_VOCABULARY_POINTS,
                    signals(observation, stability, recurrence, recency,
                            "Contains bounded publisher vocabulary (supporting cue only)"));
        }

        if (hasSubtitlePunctuation(text)) {
            addCandidate(results, observation, TextRole.SUBTITLE, stability, recurrence, recency,
                    SUBTITLE_PUNCTUATION_POINTS,
                    signals(observation, stability, recurrence, recency,
                            "Contains colon or dash punctuation (weak subtitle cue)"));
        }

        if (!explicitBy && !containsPublisherCue(lower) && hasMultipleWords(text)
                && !hasSubtitlePunctuation(text)) {
            addCandidate(results, observation, TextRole.TITLE, stability, recurrence, recency,
                    WEAK_TITLE_SHAPE_POINTS,
                    signals(observation, stability, recurrence, recency,
                            "Multiword text without a stronger local role cue (weak title hypothesis)"));
        }
        return results;
    }

    private void addCandidate(List<TextRoleCandidate> target, TextObservation observation,
                              TextRole role, int stability, int recurrence, int recency,
                              int lexical, List<String> signals) {
        int score = Math.min(100, stability + recurrence + recency + lexical);
        RecognitionEvidence evidence = new RecognitionEvidence(observation, signals,
                stability, recurrence, recency, lexical);
        target.add(new TextRoleCandidate(observation.getDisplayText(), role, score, evidence,
                observation.getOrientation(), observation.getStability()));
    }

    private List<String> signals(TextObservation observation, int stability, int recurrence,
                                 int recency, String... lexicalSignals) {
        List<String> result = new ArrayList<>();
        result.add(observation.getStability() == TextObservation.Stability.STABLE
                ? "Stable observation: +" + stability : "Temporary observation: +" + stability);
        result.add("Recent appearances: +" + recurrence);
        result.add("Recency: +" + recency);
        result.addAll(Arrays.asList(lexicalSignals));
        return result;
    }

    private boolean containsPublisherCue(String lower) {
        String cleaned = lower.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        String padded = " " + cleaned + " ";
        for (String word : publisherVocabulary) {
            // Publisher words support a hypothesis only in an imprint-like ending position.
            // This avoids flagging ordinary phrases such as "Books I Like".
            if (padded.contains(" " + word + " ") && cleaned.endsWith(word)) return true;
        }
        return lower.contains(PUBLISHER_CJK);
    }

    private boolean looksLikeName(String value) {
        String[] tokens = value.trim().split("\\s+");
        if (tokens.length < 2 || tokens.length > 6) return false;
        int nameTokens = 0;
        for (String token : tokens) {
            String letters = token.replaceAll("^[^\\p{L}]+|[^\\p{L}.]+$", "");
            if (letters.matches("\\p{Lu}\\.?")) {
                nameTokens++;
            } else if (letters.matches("\\p{Lu}\\p{L}{1,30}")) {
                nameTokens++;
            } else {
                return false;
            }
        }
        return nameTokens >= 2;
    }

    private boolean hasSubtitlePunctuation(String text) {
        return text.indexOf(':') >= 0 || text.indexOf('\u2013') >= 0
                || text.indexOf('\u2014') >= 0 || text.indexOf('-') >= 0;
    }

    private boolean hasMultipleWords(String text) {
        return text.trim().split("\\s+").length >= 2;
    }

    private BookRecognitionResult.Status determineStatus(List<TextRoleCandidate> candidates) {
        if (candidates.isEmpty()) return BookRecognitionResult.Status.INCOMPLETE;
        boolean hasStableNonOther = false;
        int bestRoleScore = 0;
        int secondRoleScore = 0;
        for (TextRoleCandidate candidate : candidates) {
            if (candidate.getRole() == TextRole.OTHER
                    || candidate.getStability() != TextObservation.Stability.STABLE) continue;
            hasStableNonOther = true;
            if (candidate.getEvidenceScore() > bestRoleScore) {
                secondRoleScore = bestRoleScore;
                bestRoleScore = candidate.getEvidenceScore();
            } else if (candidate.getEvidenceScore() > secondRoleScore) {
                secondRoleScore = candidate.getEvidenceScore();
            }
        }
        if (!hasStableNonOther) return BookRecognitionResult.Status.INCOMPLETE;
        if (bestRoleScore >= USABLE_SCORE && bestRoleScore - secondRoleScore >= 15) {
            return BookRecognitionResult.Status.USABLE;
        }
        return BookRecognitionResult.Status.AMBIGUOUS;
    }
}
