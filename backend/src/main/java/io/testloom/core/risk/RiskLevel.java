package io.testloom.core.risk;

import io.testloom.core.model.Priority;

/** Risk level from likelihood and impact, as in ISTQB CTFL v4.0 section 5.2.1 (risk = likelihood x impact). */
public final class RiskLevel {

    private RiskLevel() {
    }

    /** 1 to 9: each factor weighs LOW 1, MEDIUM 2, HIGH 3. */
    public static int score(Priority likelihood, Priority impact) {
        return weight(likelihood) * weight(impact);
    }

    /** 6 or more is high, 3 or 4 is medium, 1 or 2 is low. */
    public static Priority of(Priority likelihood, Priority impact) {
        int s = score(likelihood, impact);
        return s >= 6 ? Priority.HIGH : s >= 3 ? Priority.MEDIUM : Priority.LOW;
    }

    static int weight(Priority p) {
        return switch (p) {
            case HIGH -> 3;
            case MEDIUM -> 2;
            case LOW -> 1;
        };
    }
}
