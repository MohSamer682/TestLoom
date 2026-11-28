package io.testloom.report;

import io.testloom.core.coverage.CoverageCalculator;
import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.model.Framework;
import io.testloom.core.model.Priority;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.plan.ExitCriteria;
import io.testloom.core.plan.TestPlan;
import io.testloom.core.report.TestCompletionReport;
import io.testloom.ingest.DocumentStore;
import io.testloom.project.ProjectStore;
import io.testloom.requirement.RequirementStore;
import io.testloom.requirement.RequirementStore.Requirement;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestDesignStore;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Coverage, the test plan and the test completion report, each counted from stored data. */
@Service
public class ReportService {

    private final ProjectStore projects;
    private final DocumentStore documents;
    private final RequirementStore requirements;
    private final TestDesignStore design;
    private final TestCaseStore cases;
    private final JdbcClient db;

    public ReportService(ProjectStore projects, DocumentStore documents, RequirementStore requirements, TestDesignStore design, TestCaseStore cases, JdbcClient db) {
        this.projects = projects;
        this.documents = documents;
        this.requirements = requirements;
        this.design = design;
        this.cases = cases;
        this.db = db;
    }

    public CoverageReport coverage(UUID project) {
        return CoverageCalculator.report(
            requirements.list(project).stream().map(r -> new CoverageCalculator.RequirementView(r.code(), r.title(), r.priority(), r.status())).toList(),
            design.list(project).stream().map(c -> new CoverageCalculator.ConditionView(c.requirementCode(), c.technique(),
                c.items().stream().map(i -> new CoverageCalculator.ItemView(i.code(), i.kind(), i.description())).toList())).toList(),
            cases.list(project).stream().map(t -> new CoverageCalculator.CaseView(t.code(), t.status(), t.requirementCodes(), t.coverageItemCodes())).toList());
    }

    public TestPlan plan(UUID project, UUID owner) {
        var p = projects.get(project, owner);
        List<Framework> frameworks = db.sql("SELECT DISTINCT framework FROM automation_bundle WHERE project_id = ? ORDER BY framework").param(project)
            .query(String.class).list().stream().map(Framework::valueOf).toList();
        return TestPlan.build(new TestPlan.ProjectInfo(p.name(), p.description().isBlank() ? "No description yet." : p.description(), p.sutNotes()),
            documents.list(project).stream().map(d -> new TestPlan.DocumentRef(d.filename(), d.kind())).toList(),
            requirements.list(project).stream().map(ReportService::ref).toList(),
            design.list(project).stream().map(c -> new TestPlan.ConditionRef(c.requirementCode(), c.technique())).toList(),
            frameworks, ExitCriteria.DEFAULT);
    }

    public TestCompletionReport completion(UUID project) {
        int openHigh = (int) requirements.findings(project).stream().filter(f -> f.severity() == Priority.HIGH && !f.resolved()).count();
        var results = cases.list(project).stream().filter(t -> t.status() != ReviewStatus.REJECTED)
            .map(t -> new TestCompletionReport.CaseResult(t.code(), t.priority(), t.executionStatus())).toList();
        return TestCompletionReport.build(coverage(project), results, openHigh, ExitCriteria.DEFAULT);
    }

    private static TestPlan.RequirementRef ref(Requirement r) {
        return new TestPlan.RequirementRef(r.code(), r.title(), r.type(), r.qualityCharacteristic(), r.feature(), r.priority(), r.status());
    }
}
