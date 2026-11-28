package io.testloom.testcase;

import io.testloom.auth.CurrentUser;
import io.testloom.common.BadRequestException;
import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import io.testloom.project.ProjectStore;
import io.testloom.testcase.TestCaseStore.Step;
import io.testloom.testcase.TestCaseStore.Suite;
import io.testloom.testcase.TestCaseStore.TestCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TestCaseController {

    public record ItemView(String code, CoverageItemKind kind, String description, String testData, String expected, boolean covered) {
    }

    public record ConditionView(UUID id, String code, String requirementCode, String description, Technique technique, String rationale,
                                List<ItemView> coverageItems) {
    }

    public record Patch(@Size(max = 200) String title, @Size(max = 4000) String objective, @Size(max = 4000) String preconditions,
                        @Size(max = 4000) String postconditions, List<Step> steps, ReviewStatus status, ExecutionStatus executionStatus,
                        @Size(max = 4000) String actualResult) {
    }

    private final TestCaseStore cases;
    private final TestDesignStore design;
    private final ProjectStore projects;
    private final CurrentUser user;

    public TestCaseController(TestCaseStore cases, TestDesignStore design, ProjectStore projects, CurrentUser user) {
        this.cases = cases;
        this.design = design;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/projects/{id}/conditions")
    public List<ConditionView> conditions(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        Set<String> hit = cases.list(id).stream().filter(t -> t.status() != ReviewStatus.REJECTED)
            .flatMap(t -> t.coverageItemCodes().stream()).collect(Collectors.toSet());
        return design.list(id).stream().map(c -> new ConditionView(c.id(), c.code(), c.requirementCode(), c.description(), c.technique(), c.rationale(),
            c.items().stream().map(i -> new ItemView(i.code(), i.kind(), i.description(), i.testData(), i.expected(), hit.contains(i.code()))).toList())).toList();
    }

    @GetMapping("/projects/{id}/suites")
    public List<Suite> suites(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return cases.suites(id);
    }

    @GetMapping("/projects/{id}/test-cases")
    public List<TestCase> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return cases.list(id);
    }

    @PostMapping("/projects/{id}/test-cases/approve-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveAll(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        cases.approveAll(id);
    }

    @PatchMapping("/test-cases/{id}")
    public TestCase patch(@PathVariable UUID id, @Valid @RequestBody Patch p) {
        TestCase t = cases.owned(id, user.id());
        List<Step> steps = p.steps() != null ? p.steps() : t.steps();
        if (steps.isEmpty()) {
            throw new BadRequestException("A test case needs at least one step.");
        }
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.action() == null || s.action().isBlank() || s.expectedResult() == null || s.expectedResult().isBlank()) {
                throw new BadRequestException("Step " + (i + 1) + " needs an action and an expected result.");
            }
        }
        ExecutionStatus exec = p.executionStatus() != null ? p.executionStatus() : t.executionStatus();
        String actual = p.actualResult() != null ? p.actualResult().trim() : t.actualResult();
        if (exec != t.executionStatus() && exec != ExecutionStatus.NOT_RUN && t.status() == ReviewStatus.REJECTED) {
            throw new BadRequestException("A rejected test case cannot be executed. Approve it first.");
        }
        if (exec == ExecutionStatus.FAILED && actual.isBlank()) {
            throw new BadRequestException("Record the actual result for a failed test, so the defect can be reported.");
        }
        Instant executedAt = exec == ExecutionStatus.NOT_RUN ? null : exec != t.executionStatus() ? Instant.now() : t.executedAt();
        TestCase updated = new TestCase(t.id(), t.code(), t.suiteId(), text(p.title(), t.title()), text(p.objective(), t.objective()),
            p.preconditions() != null ? p.preconditions().trim() : t.preconditions(), p.postconditions() != null ? p.postconditions().trim() : t.postconditions(),
            steps, t.priority(), t.polarity(), t.technique(), t.requirementCodes(), t.coverageItemCodes(), t.automationCandidate(), t.automationRationale(),
            p.status() != null ? p.status() : t.status(), exec, actual, executedAt);
        cases.update(updated);
        return updated;
    }

    private static String text(String value, String current) {
        if (value == null) {
            return current;
        }
        if (value.isBlank()) {
            throw new BadRequestException("The title and objective cannot be emptied.");
        }
        return value.trim();
    }
}
