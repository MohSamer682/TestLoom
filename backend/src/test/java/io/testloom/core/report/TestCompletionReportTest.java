package io.testloom.core.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.coverage.CoverageReport.MatrixRow;
import io.testloom.core.coverage.Ratio;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Priority;
import io.testloom.core.plan.ExitCriteria;
import io.testloom.core.report.TestCompletionReport.CaseResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class TestCompletionReportTest {

    private static CoverageReport coverage(List<MatrixRow> matrix, Ratio items) {
        int covered = (int) matrix.stream().filter(m -> !m.testCaseCodes().isEmpty()).count();
        return new CoverageReport(new Ratio(covered, matrix.size()), items, List.of(), matrix, List.of(), List.of());
    }

    @Test
    void meetsExitCriteriaWhenEverythingIsCoveredAndPasses() {
        var cov = coverage(List.of(new MatrixRow("REQ-001", "Submit", Priority.HIGH, List.of("TC-001"))), new Ratio(4, 4));
        var r = TestCompletionReport.build(cov, List.of(new CaseResult("TC-001", Priority.HIGH, ExecutionStatus.PASSED)), 0, ExitCriteria.DEFAULT);
        assertTrue(r.exitCriteriaMet());
        assertEquals(List.of(), r.residualRisks());
        assertEquals(1, r.execution().get(ExecutionStatus.PASSED));
    }

    @Test
    void reportsUncoveredHighRiskAndFailedTestsAsResidualRisk() {
        var cov = coverage(List.of(
            new MatrixRow("REQ-001", "Submit", Priority.HIGH, List.of("TC-001")),
            new MatrixRow("REQ-002", "Approve", Priority.HIGH, List.of())), new Ratio(3, 4));
        var r = TestCompletionReport.build(cov,
            List.of(new CaseResult("TC-001", Priority.HIGH, ExecutionStatus.FAILED)), 1, ExitCriteria.DEFAULT);
        assertFalse(r.exitCriteriaMet());
        assertEquals(List.of(
            "REQ-001 Submit (high risk): TC-001 failed.",
            "REQ-002 Approve (high risk) has no test.",
            "1 coverage item is still uncovered.",
            "1 high-severity review finding is still open."), r.residualRisks());
        var failing = r.criteria().stream().filter(c -> !c.met()).map(CriterionResult::name).toList();
        assertEquals(List.of("Requirement coverage", "Coverage item coverage", "High-risk requirements covered",
            "Open high-severity review findings", "Failed high-priority tests", "Failed tests"), failing);
    }

    @Test
    void notRunHighPriorityTestsBlockExit() {
        var cov = coverage(List.of(new MatrixRow("REQ-001", "Submit", Priority.HIGH, List.of("TC-001"))), new Ratio(1, 1));
        var r = TestCompletionReport.build(cov, List.of(new CaseResult("TC-001", Priority.HIGH, ExecutionStatus.NOT_RUN)), 0, ExitCriteria.DEFAULT);
        assertFalse(r.exitCriteriaMet());
        assertTrue(r.toMarkdown().contains("| High-priority tests executed | all | 0 of 1 | Not met |"));
    }

    @Test
    void blockedTestsAreNotExecuted() {
        var cov = coverage(List.of(new MatrixRow("REQ-001", "Submit", Priority.LOW, List.of("TC-001", "TC-002"))), new Ratio(2, 2));
        var r = TestCompletionReport.build(cov, List.of(
            new CaseResult("TC-001", Priority.LOW, ExecutionStatus.PASSED),
            new CaseResult("TC-002", Priority.LOW, ExecutionStatus.BLOCKED)), 0, ExitCriteria.DEFAULT);
        assertFalse(r.exitCriteriaMet());
        assertTrue(r.toMarkdown().contains("| Planned tests executed | all | 1 of 2 | Not met |"));
        assertEquals(List.of("REQ-001 Submit (low risk): TC-002 is blocked."), r.residualRisks());
    }

    @Test
    void failedLowPriorityTestsBlockExitByDefault() {
        var cov = coverage(List.of(new MatrixRow("REQ-001", "Submit", Priority.LOW, List.of("TC-001"))), new Ratio(1, 1));
        var r = TestCompletionReport.build(cov, List.of(new CaseResult("TC-001", Priority.LOW, ExecutionStatus.FAILED)), 0, ExitCriteria.DEFAULT);
        var failing = r.criteria().stream().filter(c -> !c.met()).map(CriterionResult::name).toList();
        assertEquals(List.of("Failed tests"), failing);
    }
}
