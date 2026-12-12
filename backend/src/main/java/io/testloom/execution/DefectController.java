package io.testloom.execution;

import static io.testloom.common.PatchFields.optional;
import static io.testloom.common.PatchFields.text;

import io.testloom.auth.CurrentUser;
import io.testloom.common.BadRequestException;
import io.testloom.common.DbTime;
import io.testloom.core.model.DefectSeverity;
import io.testloom.core.model.DefectStatus;
import io.testloom.core.model.Priority;
import io.testloom.execution.DefectStore.Defect;
import io.testloom.project.ProjectStore;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.Step;
import io.testloom.testcase.TestCaseStore.TestCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.web.bind.annotation.*;

/** Defect reports (CTFL 5.5). Logged from a failed test, the report starts with the test's steps, expected and actual result. */
@RestController
@RequestMapping("/api")
public class DefectController {

    public record NewDefect(@NotBlank @Size(max = 200) String title, @Size(max = 8000) String description, @Size(max = 16) String testCaseCode,
                            @NotNull DefectSeverity severity, Priority priority, @Size(max = 8000) String steps, @Size(max = 4000) String expected,
                            @Size(max = 4000) String actual, @Size(max = 80) String build, @Size(max = 80) String environment) {
    }

    public record Patch(@Size(max = 200) String title, @Size(max = 8000) String description, DefectSeverity severity, Priority priority,
                        DefectStatus status, @Size(max = 8000) String steps, @Size(max = 4000) String expected, @Size(max = 4000) String actual,
                        @Size(max = 80) String build, @Size(max = 80) String environment) {
    }

    private final DefectStore defects;
    private final TestCaseStore cases;
    private final ProjectStore projects;
    private final CurrentUser user;

    public DefectController(DefectStore defects, TestCaseStore cases, ProjectStore projects, CurrentUser user) {
        this.defects = defects;
        this.cases = cases;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/projects/{id}/defects")
    public List<Defect> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return defects.list(id);
    }

    @PostMapping("/projects/{id}/defects")
    public Defect create(@PathVariable UUID id, @Valid @RequestBody NewDefect d) {
        projects.requireOwned(id, user.id());
        TestCase t = null;
        if (d.testCaseCode() != null && !d.testCaseCode().isBlank()) {
            t = cases.list(id).stream().filter(c -> c.code().equals(d.testCaseCode().trim())).findFirst()
                .orElseThrow(() -> new BadRequestException("There is no test case " + d.testCaseCode().trim() + " in this project."));
        }
        Instant now = DbTime.now();
        return defects.insert(id, new Defect(UUID.randomUUID(), null, d.title().trim(), optional(d.description(), ""), t == null ? null : t.code(),
            d.severity(), d.priority() != null ? d.priority() : t != null ? t.priority() : Priority.MEDIUM, DefectStatus.OPEN,
            filled(d.steps(), t == null ? "" : steps(t)), filled(d.expected(), t == null ? "" : expected(t)),
            filled(d.actual(), t == null ? "" : t.actualResult()), blank(d.build()), blank(d.environment()), now, now));
    }

    @PatchMapping("/defects/{id}")
    public Defect patch(@PathVariable UUID id, @Valid @RequestBody Patch p) {
        Defect d = defects.owned(id, user.id());
        Defect updated = new Defect(d.id(), d.code(), text(p.title(), d.title(), "A defect needs a title."), optional(p.description(), d.description()),
            d.testCaseCode(), p.severity() != null ? p.severity() : d.severity(), p.priority() != null ? p.priority() : d.priority(),
            p.status() != null ? p.status() : d.status(), optional(p.steps(), d.steps()), optional(p.expected(), d.expected()),
            optional(p.actual(), d.actual()), p.build() != null ? blank(p.build()) : d.build(),
            p.environment() != null ? blank(p.environment()) : d.environment(), d.createdAt(), DbTime.now());
        defects.update(updated);
        return updated;
    }

    private static String steps(TestCase t) {
        List<Step> steps = t.steps();
        return IntStream.range(0, steps.size()).mapToObj(i -> (i + 1) + ". " + steps.get(i).action()
            + (steps.get(i).testData() == null || steps.get(i).testData().isBlank() ? "" : " (data: " + steps.get(i).testData() + ")"))
            .collect(Collectors.joining("\n"));
    }

    private static String expected(TestCase t) {
        return t.steps().isEmpty() ? "" : t.steps().getLast().expectedResult();
    }

    private static String filled(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
