package io.testloom.report;

import io.testloom.auth.CurrentUser;
import io.testloom.core.coverage.CoverageReport;
import io.testloom.core.plan.TestPlan;
import io.testloom.core.report.ExecutionReport;
import io.testloom.core.report.TestCompletionReport;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import io.testloom.project.ProjectStore;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{id}")
public class ReportController {

    public record PlanView(TestPlan plan, String markdown) {
    }

    public record CompletionView(TestCompletionReport report, ExecutionReport execution, String markdown) {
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
        var full = reports.full(id);
        return new CompletionView(full.report(), full.execution(), full.markdown());
    }

    /** The same report as one self-contained HTML file, for sharing or printing to PDF. */
    @GetMapping("/test-report.html")
    public ResponseEntity<String> html(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return ResponseEntity.ok().contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"test-report.html\"").body(reports.full(id).html());
    }
}
