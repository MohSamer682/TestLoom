package io.testloom.report;

import io.testloom.auth.CurrentUser;
import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.plan.TestPlan;
import io.testloom.core.report.TestCompletionReport;
import io.testloom.project.ProjectStore;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{id}")
public class ReportController {

    public record PlanView(TestPlan plan, String markdown) {
    }

    public record CompletionView(TestCompletionReport report, String markdown) {
    }

    private final ReportService reports;
    private final ProjectStore projects;
    private final CurrentUser user;

    public ReportController(ReportService reports, ProjectStore projects, CurrentUser user) {
        this.reports = reports;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/coverage")
    public CoverageReport coverage(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return reports.coverage(id);
    }

    @GetMapping("/test-plan")
    public PlanView plan(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        TestPlan plan = reports.plan(id);
        return new PlanView(plan, plan.toMarkdown());
    }

    @GetMapping("/test-report")
    public CompletionView report(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        TestCompletionReport r = reports.completion(id);
        return new CompletionView(r, r.toMarkdown());
    }
}
