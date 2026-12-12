package io.testloom.core.plan;

import java.util.ArrayList;
import java.util.List;

/**
 * Exit criteria (definition of done) from ISTQB CTFL v4.0 section 5.1.3, with the thresholds a project agrees on.
 * Coverage, open findings and failed tests are measures of thoroughness; executing the planned tests is a completion criterion.
 * A test counts as executed once it has passed or failed: a blocked test has not been run.
 */
public record ExitCriteria(int minRequirementCoveragePct, int minItemCoveragePct, boolean allHighRiskCovered,
                           int maxOpenHighFindings, boolean allHighPriorityExecuted, int maxFailedHighPriority,
                           boolean allTestsExecuted, int maxFailedTests) {

    public static final ExitCriteria DEFAULT = new ExitCriteria(100, 90, true, 0, true, 0, true, 0);

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        lines.add("Requirement coverage of at least " + minRequirementCoveragePct + "%.");
        lines.add("Coverage item coverage of at least " + minItemCoveragePct + "%.");
        if (allHighRiskCovered) {
            lines.add("Every high-risk requirement has at least one test.");
        }
        lines.add(atMost(maxOpenHighFindings, "open high-severity review findings"));
        if (allHighPriorityExecuted) {
            lines.add("Every high-priority test has been executed (passed or failed, not blocked).");
        }
        lines.add(atMost(maxFailedHighPriority, "failed high-priority tests"));
        if (allTestsExecuted) {
            lines.add("Every planned test has been executed.");
        }
        lines.add(atMost(maxFailedTests, "failed tests at any priority"));
        return lines;
    }

    private static String atMost(int max, String what) {
        return (max == 0 ? "No " : "No more than " + max + " ") + what + ".";
    }
}
