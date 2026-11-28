package io.testloom.export;

import io.testloom.auth.CurrentUser;
import io.testloom.core.export.CsvWriter;
import io.testloom.project.ProjectStore;
import io.testloom.requirement.RequirementStore;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.Suite;
import io.testloom.testcase.TestCaseStore.TestCase;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Test cases in a layout test management tools import (one row per step), plus requirements and traceability. */
@RestController
@RequestMapping("/api/projects/{id}")
public class ExportController {

    static final List<String> CASE_HEADER = List.of("Suite", "Test level", "Test case", "Title", "Objective", "Priority", "Technique", "Polarity",
        "Requirements", "Coverage items", "Preconditions", "Step", "Action", "Test data", "Expected result", "Postconditions", "Review status",
        "Execution status", "Actual result", "Automation candidate");

    private final TestCaseStore cases;
    private final RequirementStore requirements;
    private final ProjectStore projects;
    private final CurrentUser user;

    public ExportController(TestCaseStore cases, RequirementStore requirements, ProjectStore projects, CurrentUser user) {
        this.cases = cases;
        this.requirements = requirements;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> csv(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        StringBuilder out = new StringBuilder("﻿").append(CsvWriter.row(CASE_HEADER)).append("\r\n");
        caseRows(id).forEach(r -> out.append(CsvWriter.row(r)).append("\r\n"));
        return file(out.toString().getBytes(StandardCharsets.UTF_8), "text/csv; charset=utf-8", "test-cases.csv");
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> xlsx(@PathVariable UUID id) throws IOException {
        projects.requireOwned(id, user.id());
        var reqs = requirements.list(id);
        var all = cases.list(id);
        try (var wb = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            sheet(wb.createSheet("Test cases"), CASE_HEADER, caseRows(id));
            sheet(wb.createSheet("Requirements"), List.of("Code", "Title", "Statement", "Type", "Quality characteristic", "Feature", "Likelihood", "Impact",
                    "Risk level", "Risk rationale", "Source", "Acceptance criteria", "Review status"),
                reqs.stream().map(r -> List.of(r.code(), r.title(), r.statement(), r.type().name(), r.qualityCharacteristic() == null ? "" : r.qualityCharacteristic().name(),
                    r.feature(), r.likelihood().name(), r.impact().name(), r.priority().name(), r.priorityRationale(), r.sourceRef(),
                    String.join("\n", r.acceptanceCriteria()), r.status().name())).toList());
            sheet(wb.createSheet("Traceability"), List.of("Requirement", "Title", "Risk level", "Test cases", "Count"),
                reqs.stream().map(r -> {
                    List<String> codes = all.stream().filter(t -> t.status() != io.testloom.core.model.ReviewStatus.REJECTED && t.requirementCodes().contains(r.code()))
                        .map(TestCase::code).toList();
                    return List.of(r.code(), r.title(), r.priority().name(), String.join(", ", codes), String.valueOf(codes.size()));
                }).toList());
            sheet(wb.createSheet("Review findings"), List.of("Requirement", "Category", "Severity", "Description", "Suggestion", "Resolved"),
                requirements.findings(id).stream().map(f -> List.of(f.requirementCode() == null ? "" : f.requirementCode(), f.category().name(),
                    f.severity().name(), f.description(), f.suggestion(), f.resolved() ? "Yes" : "No")).toList());
            wb.write(out);
            return file(out.toByteArray(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "testloom-export.xlsx");
        }
    }

    private List<List<String>> caseRows(UUID project) {
        Map<UUID, Suite> suites = cases.suites(project).stream().collect(Collectors.toMap(Suite::id, Function.identity()));
        return cases.list(project).stream().flatMap(t -> {
            Suite s = suites.get(t.suiteId());
            return java.util.stream.IntStream.range(0, Math.max(1, t.steps().size())).mapToObj(i -> {
                var step = t.steps().isEmpty() ? null : t.steps().get(i);
                boolean first = i == 0;
                return List.of(s.name(), s.testLevel().name(), t.code(), first ? t.title() : "", first ? t.objective() : "", first ? t.priority().name() : "",
                    first ? t.technique().name() : "", first ? t.polarity().name() : "", first ? String.join(" ", t.requirementCodes()) : "",
                    first ? String.join(" ", t.coverageItemCodes()) : "", first ? t.preconditions() : "", String.valueOf(i + 1),
                    step == null ? "" : step.action(), step == null || step.testData() == null ? "" : step.testData(), step == null ? "" : step.expectedResult(),
                    first ? t.postconditions() : "", first ? t.status().name() : "", first ? t.executionStatus().name() : "", first ? t.actualResult() : "",
                    first ? (t.automationCandidate() ? "Yes" : "No") : "");
            });
        }).toList();
    }

    private static void sheet(Sheet sheet, List<String> header, List<List<String>> rows) {
        var h = sheet.createRow(0);
        for (int i = 0; i < header.size(); i++) {
            h.createCell(i).setCellValue(header.get(i));
        }
        for (int r = 0; r < rows.size(); r++) {
            var row = sheet.createRow(r + 1);
            for (int c = 0; c < rows.get(r).size(); c++) {
                // setCellValue(String) always stores text, so a value starting with "=" is never run as a formula.
                row.createCell(c).setCellValue(rows.get(r).get(c));
            }
        }
        sheet.createFreezePane(0, 1);
    }

    private static ResponseEntity<byte[]> file(byte[] body, String type, String name) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"").body(body);
    }
}
