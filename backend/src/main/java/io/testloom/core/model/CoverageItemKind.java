package io.testloom.core.model;

/** What a coverage item is, and which technique it belongs to. */
public enum CoverageItemKind {
    VALID_PARTITION("valid partition"),
    INVALID_PARTITION("invalid partition"),
    BOUNDARY_VALUE("boundary value"),
    DECISION_RULE("decision rule"),
    STATE("state"),
    VALID_TRANSITION("valid transition"),
    INVALID_TRANSITION("invalid transition"),
    ACCEPTANCE_CRITERION("acceptance criterion"),
    CHECKLIST_ITEM("checklist item"),
    ERROR_GUESS("error guess"),
    CHARTER("test charter");

    private final String label;

    CoverageItemKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
