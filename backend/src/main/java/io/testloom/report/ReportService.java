package io.testloom.report;

import io.testloom.common.DbTime;
import io.testloom.core.coverage.CoverageCalculator;
import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.model.Priority;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.TestLevel;
import io.testloom.core.plan.ExitCriteria;
import io.testloom.core.plan.TestPlan;
import io.testloom.core.report.ExecutionReport;
import io.testloom.core.report.ReportDocument;
import io.testloom.core.report.TestCompletionReport;
import io.testloom.execution.DefectStore;
import io.testloom.execution.ExecutionStore;
import io.testloom.ingest.DocumentStore;
import io.testloom.project.ProjectStore;
import io.testloom.requirement.RequirementStore;
import io.testloom.requirement.RequirementStore.Requirement;
import io.testloom.scaffold.BundleStore;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.Suite;
import io.testloom.testcase.TestCaseStore.TestCase;
import io.testloom.testcase.TestDesignStore;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Coverage, the test plan, the test completion report and the execution report, each counted from stored data. */
@Service
public class ReportService {

    private final ProjectStore projects;
    private final DocumentStore documents;
    private final RequirementStore requirements;
    private final TestDesignStore design;
    private final TestCaseStore cases;
    private final BundleStore bundles;
    private final ExecutionStore executions;
    private final DefectStore defects;

    /** The whole test report: the completion report with its exit criteria, the execution report, and both rendered. */
    public record FullReport(TestCompletionReport report, ExecutionReport execution, ReportDocument.Identity identity) {

        public String markdown() {
            return ReportDocument.markdown(identity, report, execution);
        }

        public String html() {
            return ReportDocument.html(identity, report, execution);
        }
    }

    public ReportService(ProjectStore projects, DocumentStore documents, RequirementStore requirements, TestDesignStore design, TestCaseStore cases,
                         BundleStore bundles, ExecutionStore executions, DefectStore defects) {
        this.projects = projects;
        this.documents = documents;
        this.requirements = requirements;
        this.design = design;
        this.cases = cases;
        this.bundles = bundles;
        this.executions = executions;
        this.defects = defects;
    }

    public CoverageReport coverage(UUID project) {
        return coverage(project, cases.list(project));
    }

    private CoverageReport coverage(UUID project, List<TestCase> testCases) {
        return CoverageCalculator.report(
            requirements.list(project).stream().map(r -> new CoverageCalculator.RequirementView(r.code(), r.title(), r.priority(), r.status())).toList(),
            design.list(project).stream().map(c -> new CoverageCalculator.ConditionView(c.requirementCode(), c.technique(),
                c.items().stream().map(i -> new CoverageCalculator.ItemView(i.code(), i.kind(), i.description())).toList())).toList(),
            testCases.stream().map(t -> new CoverageCalculator.CaseView(t.code(), t.status(), t.requirementCodes(), t.coverageItemCodes())).toList());
    }

    public TestPlan plan(UUID project) {
        var p = projects.getUnscoped(project);
        return TestPlan.build(new TestPlan.ProjectInfo(p.name(), p.description().isBlank() ? "No description yet." : p.description(), p.sutNotes()),
            documents.list(project).stream().map(d -> new TestPlan.DocumentRef(d.filename(), d.kind())).toList(),
            requirements.list(project).stream().map(ReportService::ref).toList(),
            design.list(project).stream().map(c -> new TestPlan.ConditionRef(c.requirementCode(), c.technique())).toList(),
            bundles.frameworks(project), ExitCriteria.DEFAULT);
    }

    public TestCompletionReport completion(UUID project) {
        int openHigh = (int) requirements.findings(project).stream().filter(f -> f.severity() == Priority.HIGH && !f.resolved()).count();
        List<TestCase> testCases = cases.list(project);
        var results = testCases.stream().filter(TestCase::live)
            .map(t -> new TestCompletionReport.CaseResult(t.code(), t.priority(), t.executionStatus())).toList();
        return TestCompletionReport.build(coverage(project, testCases), results, openHigh, ExitCriteria.DEFAULT);
    }

    public FullReport full(UUID project) {
        TestCompletionReport completion = completion(project);
        var p = projects.getUnscoped(project);
        Map<UUID, Suite> suites = cases.suites(project).stream().collect(Collectors.toMap(Suite::id, Function.identity()));
        List<Requirement> approved = requirements.list(project).stream().filter(r -> r.status() == ReviewStatus.APPROVED).toList();
        var caseInfo = cases.list(project).stream().filter(TestCase::live).map(t -> {
            Suite s = suites.get(t.suiteId());
            return new ExecutionReport.CaseInfo(t.code(), t.title(), s == null ? "No suite" : s.name(),
                s == null ? TestLevel.SYSTEM : s.testLevel(), t.technique(), t.priority(), t.requirementCodes(),
                t.executionStatus(), t.actualResult(), t.executedAt());
        }).toList();
        var log = executions.list(project).stream().map(e -> new ExecutionReport.ExecutionInfo(e.testCaseCode(), e.status(), e.durationMs(), e.attempts(),
            e.flaky(), e.build(), e.environment(), e.source() != ExecutionStore.Source.MANUAL, e.executedAt())).toList();
        var defectInfo = defects.list(project).stream().map(d -> new ExecutionReport.DefectInfo(d.code(), d.title(), d.testCaseCode(), d.severity(),
            d.priority(), d.status(), d.updatedAt())).toList();
        ExecutionReport execution = ExecutionReport.build(caseInfo,
            approved.stream().map(r -> new ExecutionReport.RequirementInfo(r.code(), r.title(), r.feature(), r.priority())).toList(), log, defectInfo, completion);
        return new FullReport(completion, execution, new ReportDocument.Identity(p.name(), p.description(), p.sutNotes(), DbTime.now()));
    }

    private static TestPlan.RequirementRef ref(Requirement r) {
        return new TestPlan.RequirementRef(r.code(), r.title(), r.type(), r.qualityCharacteristic(), r.feature(), r.likelihood(), r.impact(),
            r.priority(), r.status());
    }
}
