package io.testloom.core.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.coverage.CoverageReport.MatrixRow;
import io.testloom.core.coverage.Ratio;
import io.testloom.core.model.DefectSeverity;
import io.testloom.core.model.DefectStatus;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.plan.ExitCriteria;
import io.testloom.core.report.ExecutionReport.CaseInfo;
import io.testloom.core.report.ExecutionReport.Confirmation;
import io.testloom.core.report.ExecutionReport.DefectInfo;
import io.testloom.core.report.ExecutionReport.ExecutionInfo;
import io.testloom.core.report.ExecutionReport.RequirementInfo;
import io.testloom.core.report.ExecutionReport.RequirementVerdict;
import io.testloom.core.report.ExecutionReport.Verdict;
import io.testloom.core.report.TestCompletionReport.CaseResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExecutionReportTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final List<RequirementInfo> REQS = List.of(
        new RequirementInfo("REQ-001", "Log in", "Accounts", Priority.HIGH),
        new RequirementInfo("REQ-002", "Reset password", "Accounts", Priority.MEDIUM),
        new RequirementInfo("REQ-003", "Export", "Reports", Priority.LOW));

    private static CaseInfo tc(String code, Priority p, String req, ExecutionStatus s) {
        return new CaseInfo(code, "Test " + code, "Accounts", TestLevel.SYSTEM, Technique.EQUIVALENCE_PARTITIONING, p, List.of(req), s,
            s == ExecutionStatus.FAILED ? "Error 500" : s == ExecutionStatus.BLOCKED ? "Staging down" : "", s == ExecutionStatus.NOT_RUN ? null : T0);
    }

    private static ExecutionInfo run(String code, ExecutionStatus s, String build, int minutes) {
        return new ExecutionInfo(code, s, 1000L * (minutes + 1), 1, false, build, "staging", true, T0.plusSeconds(60L * minutes));
    }

    private static TestCompletionReport completion(List<CaseInfo> cases) {
        var matrix = REQS.stream().map(r -> new MatrixRow(r.code(), r.title(), r.priority(),
            cases.stream().filter(c -> c.requirementCodes().contains(r.code())).map(CaseInfo::code).toList())).toList();
        int covered = (int) matrix.stream().filter(m -> !m.testCaseCodes().isEmpty()).count();
        var cov = new CoverageReport(new Ratio(covered, matrix.size()), new Ratio(5, 5), List.of(), matrix, List.of(), List.of());
        return TestCompletionReport.build(cov, cases.stream().map(c -> new CaseResult(c.code(), c.priority(), c.status())).toList(), 0, ExitCriteria.DEFAULT);
    }

    @Test
    void allPassedWithNoDefectsIsReady() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.PASSED), tc("TC-002", Priority.MEDIUM, "REQ-002", ExecutionStatus.PASSED),
            tc("TC-003", Priority.LOW, "REQ-003", ExecutionStatus.PASSED));
        var r = ExecutionReport.build(cases, REQS, List.of(run("TC-001", ExecutionStatus.PASSED, "1.0", 0)), List.of(), completion(cases));
        assertEquals(Verdict.READY, r.readiness().verdict(), r.readiness().reasons().toString());
        assertEquals(100, r.summary().passRatePct());
        assertEquals(100, r.summary().executionRatePct());
        assertTrue(r.requirements().stream().allMatch(q -> q.verdict() == RequirementVerdict.PASSED));
    }

    @Test
    void findsRegressionsFlakyTestsAndTheTrend() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.FAILED), tc("TC-002", Priority.MEDIUM, "REQ-002", ExecutionStatus.PASSED),
            tc("TC-003", Priority.LOW, "REQ-003", ExecutionStatus.NOT_RUN));
        List<ExecutionInfo> log = new ArrayList<>();
        log.add(run("TC-001", ExecutionStatus.PASSED, "1.0", 0));
        log.add(run("TC-002", ExecutionStatus.PASSED, "1.0", 1));
        log.add(run("TC-001", ExecutionStatus.FAILED, "1.1", 10));
        log.add(run("TC-002", ExecutionStatus.FAILED, "1.1", 11));
        log.add(run("TC-002", ExecutionStatus.PASSED, "1.2", 20));
        var r = ExecutionReport.build(cases, REQS, log, List.of(), completion(cases));

        assertEquals(1, r.summary().regressions());
        assertTrue(r.failures().getFirst().regression());
        assertTrue(r.failures().getFirst().needsTriage(), "no defect logged for the failure");
        assertEquals(List.of("TC-002"), r.flaky().stream().map(ExecutionReport.Flaky::code).toList(), "P F P is two flips");
        assertEquals(List.of("1.0", "1.1", "1.2"), r.trend().stream().map(ExecutionReport.BuildResult::build).toList());
        assertEquals(100, r.trend().get(0).passRatePct());
        assertEquals(0, r.trend().get(1).passRatePct());
        assertEquals(Verdict.NOT_READY, r.readiness().verdict());
        assertEquals(RequirementVerdict.FAILED, r.requirements().get(0).verdict());
        assertEquals(RequirementVerdict.NOT_RUN, r.requirements().get(2).verdict());
        assertEquals(2, r.slowest().size(), "TC-003 has no timed run");
        assertEquals("TC-002", r.slowest().getFirst().code());
    }

    @Test
    void unresolvedCriticalDefectBlocksAndFixedDefectsNeedConfirmation() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.PASSED), tc("TC-002", Priority.MEDIUM, "REQ-002", ExecutionStatus.FAILED),
            tc("TC-003", Priority.LOW, "REQ-003", ExecutionStatus.PASSED));
        var log = List.of(run("TC-001", ExecutionStatus.PASSED, "2.0", 30), run("TC-002", ExecutionStatus.FAILED, "2.0", 31));
        var defects = List.of(
            new DefectInfo("DEF-001", "Login 500", "TC-001", DefectSeverity.HIGH, Priority.HIGH, DefectStatus.FIXED, T0.plusSeconds(60 * 5)),
            new DefectInfo("DEF-002", "Reset mail", "TC-002", DefectSeverity.CRITICAL, Priority.HIGH, DefectStatus.FIXED, T0.plusSeconds(60 * 5)),
            new DefectInfo("DEF-003", "Typo", "TC-003", DefectSeverity.LOW, Priority.LOW, DefectStatus.FIXED, T0.plusSeconds(60 * 60)),
            new DefectInfo("DEF-004", "Slow export", null, DefectSeverity.CRITICAL, Priority.MEDIUM, DefectStatus.OPEN, T0));
        var r = ExecutionReport.build(cases, REQS, log, defects, completion(cases));

        var awaiting = r.defects().awaitingConfirmation();
        assertEquals(Confirmation.FAILED_AGAIN, awaiting.stream().filter(d -> d.code().equals("DEF-002")).findFirst().orElseThrow().confirmation());
        assertEquals(Confirmation.CONFIRMED, awaiting.stream().filter(d -> d.code().equals("DEF-001")).findFirst().orElseThrow().confirmation());
        assertEquals(Confirmation.NOT_RETESTED, awaiting.stream().filter(d -> d.code().equals("DEF-003")).findFirst().orElseThrow().confirmation());
        assertEquals(List.of("DEF-004"), r.defects().notFixed().stream().map(ExecutionReport.DefectLine::code).toList());
        assertEquals(2, r.defects().unresolvedBySeverity().get(DefectSeverity.CRITICAL));
        assertFalse(r.defectChecks().getFirst().met());
        assertEquals(Verdict.NOT_READY, r.readiness().verdict());
        assertFalse(r.failures().getFirst().needsTriage(), "DEF-002 is logged for TC-002");
    }

    @Test
    void blockedTestsAreImpedimentsAndKeepTheReleaseOpen() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.PASSED), tc("TC-002", Priority.LOW, "REQ-002", ExecutionStatus.BLOCKED),
            tc("TC-003", Priority.LOW, "REQ-003", ExecutionStatus.PASSED));
        var r = ExecutionReport.build(cases, REQS, List.of(), List.of(), completion(cases));
        assertEquals(Verdict.NOT_READY, r.readiness().verdict(), "a blocked test was not executed");
        assertEquals(2, r.summary().executed());
        assertEquals("Staging down", r.impediments().getFirst().reason());
        assertEquals(RequirementVerdict.BLOCKED, r.requirements().get(1).verdict());
        var risk = r.breakdowns().get("Risk level");
        assertEquals(List.of("High", "Low"), risk.stream().map(ExecutionReport.Group::name).toList());
        assertEquals(List.of("Accounts", "Reports"), r.breakdowns().get("Feature").stream().map(ExecutionReport.Group::name).toList());
    }

    @Test
    void aFixNotYetReTestedLeavesARiskForTheStakeholders() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.PASSED), tc("TC-002", Priority.LOW, "REQ-002", ExecutionStatus.PASSED),
            tc("TC-003", Priority.LOW, "REQ-003", ExecutionStatus.PASSED));
        var defects = List.of(new DefectInfo("DEF-001", "Typo", "TC-003", DefectSeverity.LOW, Priority.LOW, DefectStatus.FIXED, T0.plusSeconds(3600)));
        var r = ExecutionReport.build(cases, REQS, List.of(run("TC-003", ExecutionStatus.PASSED, "1.0", 0)), defects, completion(cases));
        assertEquals(Verdict.READY_WITH_RISKS, r.readiness().verdict(), r.readiness().reasons().toString());
        assertTrue(r.readiness().reasons().getFirst().contains("confirmation testing"));
    }

    @Test
    void rendersEscapedHtmlAndMarkdown() {
        var cases = List.of(tc("TC-001", Priority.HIGH, "REQ-001", ExecutionStatus.FAILED));
        var c = completion(cases);
        var r = ExecutionReport.build(cases, REQS, List.of(), List.of(), c);
        var id = new ReportDocument.Identity("Shop <script>", "", "", T0);
        String html = ReportDocument.html(id, c, r);
        assertTrue(html.contains("Shop &lt;script&gt;"));
        assertFalse(html.contains("<script>"));
        String md = ReportDocument.markdown(id, c, r);
        assertTrue(md.contains("**Recommendation: Not ready to release.**"));
        assertTrue(md.contains("| TC-001 Test TC-001 | High | Error 500 | - | No defect logged yet |"));
        assertTrue(md.contains("## 13. Deviations from the test plan"));
        assertTrue(md.contains("## 14. Lessons learned"));
    }
}
