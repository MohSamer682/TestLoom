package io.testloom.core.automation;

import io.testloom.core.model.Priority;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides whether a test case is worth automating, using the suitability factors in ISTQB CTAL-TAE v2.0
 * (how often it runs, how stable the feature is, the risk it covers, and data-driven reuse)
 * so the choice is counted in code rather than taken from the model.
 */
public final class AutomationSuitability {

    public record Factors(Priority executionFrequency, Priority featureStability, Priority risk,
                          boolean needsHumanJudgement, boolean repeatsWithManyDataSets) {
    }

    public record Assessment(boolean candidate, int score, List<String> reasons) {
    }

    /** Out of 10. Frequency, stability and risk give 1 to 3 each; many data sets add 1. */
    static final int THRESHOLD = 7;

    private AutomationSuitability() {
    }

    public static Assessment assess(Factors f) {
        int score = w(f.executionFrequency()) + w(f.featureStability()) + w(f.risk()) + (f.repeatsWithManyDataSets() ? 1 : 0);
        List<String> reasons = new ArrayList<>();
        if (f.needsHumanJudgement()) {
            reasons.add("Needs human judgement (usability, look and feel or exploration), so it stays manual.");
            return new Assessment(false, score, reasons);
        }
        if (f.featureStability() == Priority.LOW) {
            reasons.add("The feature still changes often, so scripts would need constant upkeep.");
        }
        if (f.executionFrequency() == Priority.HIGH) {
            reasons.add("Runs in every regression cycle.");
        }
        if (f.risk() == Priority.HIGH) {
            reasons.add("Covers a high-risk requirement.");
        }
        if (f.repeatsWithManyDataSets()) {
            reasons.add("Repeats with many data sets, which suits a data-driven test.");
        }
        boolean candidate = f.featureStability() != Priority.LOW && score >= THRESHOLD;
        if (!candidate && f.featureStability() != Priority.LOW) {
            reasons.add("Score " + score + " of 10 is below " + THRESHOLD + "; the upkeep would cost more than running it by hand.");
        }
        return new Assessment(candidate, score, reasons);
    }

    private static int w(Priority p) {
        return switch (p) {
            case HIGH -> 3;
            case MEDIUM -> 2;
            case LOW -> 1;
        };
    }
}
