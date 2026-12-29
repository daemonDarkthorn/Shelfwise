package com.darkthornstudios.libraryscanner2.recognition;

import com.darkthornstudios.libraryscanner2.observation.TextObservation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable explanation of the signals used to score one text-role hypothesis. */
public final class RecognitionEvidence {
    private final TextObservation sourceObservation;
    private final List<String> signals;
    private final int stabilityPoints;
    private final int recurrencePoints;
    private final int recencyPoints;
    private final int lexicalPoints;

    RecognitionEvidence(TextObservation sourceObservation, List<String> signals,
                        int stabilityPoints, int recurrencePoints, int recencyPoints,
                        int lexicalPoints) {
        this.sourceObservation = Objects.requireNonNull(sourceObservation, "sourceObservation");
        this.signals = Collections.unmodifiableList(new ArrayList<>(signals));
        this.stabilityPoints = stabilityPoints;
        this.recurrencePoints = recurrencePoints;
        this.recencyPoints = recencyPoints;
        this.lexicalPoints = lexicalPoints;
    }

    public TextObservation getSourceObservation() { return sourceObservation; }
    public List<String> getSignals() { return signals; }
    public int getStabilityPoints() { return stabilityPoints; }
    public int getRecurrencePoints() { return recurrencePoints; }
    public int getRecencyPoints() { return recencyPoints; }
    public int getLexicalPoints() { return lexicalPoints; }
}
