package com.darkthornstudios.libraryscanner2.recognition;

import com.darkthornstudios.libraryscanner2.observation.TextObservation;

import java.util.Objects;

/** One ranked role hypothesis for an unchanged OCR observation. */
public final class TextRoleCandidate {
    private final String displayText;
    private final TextRole role;
    private final int evidenceScore;
    private final RecognitionEvidence evidence;
    private final String orientation;
    private final TextObservation.Stability stability;

    TextRoleCandidate(String displayText, TextRole role, int evidenceScore,
                      RecognitionEvidence evidence, String orientation,
                      TextObservation.Stability stability) {
        this.displayText = Objects.requireNonNull(displayText, "displayText");
        this.role = Objects.requireNonNull(role, "role");
        this.evidenceScore = evidenceScore;
        this.evidence = Objects.requireNonNull(evidence, "evidence");
        this.orientation = Objects.requireNonNull(orientation, "orientation");
        this.stability = Objects.requireNonNull(stability, "stability");
    }

    public String getDisplayText() { return displayText; }
    public TextRole getRole() { return role; }
    /** A deterministic evidence points score, not a probability. */
    public int getEvidenceScore() { return evidenceScore; }
    public RecognitionEvidence getEvidence() { return evidence; }
    public String getOrientation() { return orientation; }
    public TextObservation.Stability getStability() { return stability; }
    public boolean isProvisional() { return stability == TextObservation.Stability.TEMPORARY; }
}
