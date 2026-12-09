package io.testloom.core.plan;

import java.util.ArrayList;
import java.util.List;

/** Exit criteria (definition of done) from ISTQB CTFL v4.0 section 5.1.3, with the thresholds a project agrees on. */
public record ExitCriteria(int minRequirementCoveragePct, int minItemCoveragePct, boolean allHighRiskCovered,
                           int maxOpenHighFindings, boolean allHighPriorityExecuted, int maxFailedHighPriority) {

    public static final ExitCriteria DEFAULT = new ExitCriteria(100, 90, true, 0, true, 0);

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        lines.add("Requirement coverage of at least " + minRequirementCoveragePct + "%.");
        lines.add("Coverage item coverage of at least " + minItemCoveragePct + "%.");
        if (allHighRiskCovered) {
            lines.add("Every high-risk requirement has at least one test.");
        }
        lines.add(atMost(maxOpenHighFindings, "open high-severity review findings"));
        if (allHighPriorityExecuted) {
            lines.add("Every high-priority test has been executed.");
        }
        lines.add(atMost(maxFailedHighPriority, "failed high-priority tests"));
        return lines;
    }

    private static String atMost(int max, String what) {
        return (max == 0 ? "No " : "No more than " + max + " ") + what + ".";
    }
}
