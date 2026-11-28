package io.testloom.core.model;

/** ISTQB CTFL v4.0 test techniques TestLoom designs with (black-box and experience-based). */
public enum Technique {
    EQUIVALENCE_PARTITIONING("Equivalence partitioning"),
    BVA_2_VALUE("Boundary value analysis (2-value)"),
    BVA_3_VALUE("Boundary value analysis (3-value)"),
    DECISION_TABLE("Decision table testing"),
    STATE_TRANSITION("State transition testing"),
    ACCEPTANCE_CRITERIA("Acceptance criteria"),
    CHECKLIST_BASED("Checklist-based testing"),
    ERROR_GUESSING("Error guessing"),
    EXPLORATORY("Exploratory testing (session-based)");

    private final String label;

    Technique(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
