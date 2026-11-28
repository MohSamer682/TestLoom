package io.testloom.core.report;

import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.coverage.CoverageReport.MatrixRow;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Priority;
import io.testloom.core.plan.ExitCriteria;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Test completion report (ISTQB CTFL v4.0 section 5.3.2): execution results, exit criteria checked one by one,
 * and the residual risks left. Every number is counted from stored coverage links and recorded results.
 */
public record TestCompletionReport(
    Map<ExecutionStatus, Integer> execution,
    List<CriterionResult> criteria,
    List<String> residualRisks,
    boolean exitCriteriaMet,
    CoverageReport coverage) {

    public record CaseResult(String code, Priority priority, ExecutionStatus status) {
    }

    public static TestCompletionReport build(CoverageReport coverage, List<CaseResult> results, int openHighFindings, ExitCriteria c) {
        Map<ExecutionStatus, Integer> execution = new EnumMap<>(ExecutionStatus.class);
        for (ExecutionStatus s : ExecutionStatus.values()) {
            execution.put(s, (int) results.stream().filter(r -> r.status() == s).count());
        }
        List<MatrixRow> highRisk = coverage.matrix().stream().filter(m -> m.priority() == Priority.HIGH).toList();
        long highCovered = highRisk.stream().filter(m -> !m.testCaseCodes().isEmpty()).count();
        List<CaseResult> highCases = results.stream().filter(r -> r.priority() == Priority.HIGH).toList();
        long highRun = highCases.stream().filter(r -> r.status() != ExecutionStatus.NOT_RUN).count();
        List<CaseResult> highFailed = highCases.stream().filter(r -> r.status() == ExecutionStatus.FAILED).toList();

        List<CriterionResult> criteria = new ArrayList<>();
        int reqPct = coverage.requirements().percent();
        int itemPct = coverage.items().percent();
        criteria.add(new CriterionResult("Requirement coverage", ">= " + c.minRequirementCoveragePct() + "%", reqPct + "%", reqPct >= c.minRequirementCoveragePct()));
        criteria.add(new CriterionResult("Coverage item coverage", ">= " + c.minItemCoveragePct() + "%", itemPct + "%", itemPct >= c.minItemCoveragePct()));
        if (c.allHighRiskCovered()) {
            criteria.add(new CriterionResult("High-risk requirements covered", "all", highCovered + " of " + highRisk.size(), highCovered == highRisk.size()));
        }
        criteria.add(new CriterionResult("Open high-severity review findings", "<= " + c.maxOpenHighFindings(), String.valueOf(openHighFindings), openHighFindings <= c.maxOpenHighFindings()));
        if (c.allHighPriorityExecuted()) {
            criteria.add(new CriterionResult("High-priority tests executed", "all", highRun + " of " + highCases.size(), highRun == highCases.size()));
        }
        criteria.add(new CriterionResult("Failed high-priority tests", "<= " + c.maxFailedHighPriority(), String.valueOf(highFailed.size()), highFailed.size() <= c.maxFailedHighPriority()));

        List<String> risks = new ArrayList<>();
        highRisk.stream().filter(m -> m.testCaseCodes().isEmpty())
            .forEach(m -> risks.add(m.code() + " " + m.title() + " is high risk and has no test."));
        highFailed.forEach(r -> risks.add(r.code() + " (high priority) failed."));
        results.stream().filter(r -> r.priority() == Priority.HIGH && r.status() == ExecutionStatus.BLOCKED)
            .forEach(r -> risks.add(r.code() + " (high priority) is blocked."));
        int uncovered = coverage.items().total() - coverage.items().covered();
        if (uncovered > 0) {
            risks.add(uncovered + (uncovered == 1 ? " coverage item is" : " coverage items are") + " still uncovered.");
        }
        if (openHighFindings > 0) {
            risks.add(openHighFindings + (openHighFindings == 1 ? " high-severity review finding is" : " high-severity review findings are") + " still open.");
        }

        return new TestCompletionReport(execution, criteria, risks, criteria.stream().allMatch(CriterionResult::met), coverage);
    }

    public String toMarkdown() {
        StringBuilder md = new StringBuilder("# Test completion report\n\n## Summary\n\n");
        md.append(exitCriteriaMet
            ? "All exit criteria are met. Testing can be closed for this scope.\n\n"
            : "Exit criteria are not met. Testing should continue, or the stakeholders should accept the residual risks below.\n\n");
        md.append("## Execution\n\n| Passed | Failed | Blocked | Not run |\n|---|---|---|---|\n| ")
            .append(execution.get(ExecutionStatus.PASSED)).append(" | ").append(execution.get(ExecutionStatus.FAILED)).append(" | ")
            .append(execution.get(ExecutionStatus.BLOCKED)).append(" | ").append(execution.get(ExecutionStatus.NOT_RUN)).append(" |\n\n");
        md.append("## Coverage\n\n- Requirements: ").append(coverage.requirements().covered()).append(" of ").append(coverage.requirements().total())
            .append("\n- Coverage items: ").append(coverage.items().covered()).append(" of ").append(coverage.items().total()).append("\n");
        coverage.techniques().forEach(t -> t.measures().forEach(m ->
            md.append("- ").append(t.technique().label()).append(", ").append(m.label()).append(": ").append(m.covered()).append(" of ").append(m.total()).append('\n')));
        md.append("\n## Exit criteria\n\n| Criterion | Target | Actual | Result |\n|---|---|---|---|\n");
        criteria.forEach(c -> md.append("| ").append(c.name()).append(" | ").append(c.target()).append(" | ").append(c.actual())
            .append(" | ").append(c.met() ? "Met" : "Not met").append(" |\n"));
        md.append("\n## Residual risks\n\n");
        if (residualRisks.isEmpty()) {
            md.append("None found.\n");
        }
        residualRisks.forEach(r -> md.append("- ").append(r).append('\n'));
        return md.toString();
    }
}
