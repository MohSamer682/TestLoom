package io.testloom.core.coverage;

import io.testloom.core.coverage.CoverageReport.MatrixRow;
import io.testloom.core.coverage.CoverageReport.TechniqueCoverage;
import io.testloom.core.coverage.CoverageReport.UncoveredItem;
import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Priority;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts coverage. Only approved requirements count, and rejected test cases cover nothing.
 * Every number here comes from links stored in the database, never from the AI model.
 */
public final class CoverageCalculator {

    private CoverageCalculator() {
    }

    public record RequirementView(String code, String title, Priority priority, ReviewStatus status) {
    }

    public record ItemView(String code, CoverageItemKind kind, String description) {
    }

    public record ConditionView(String requirementCode, Technique technique, List<ItemView> items) {
    }

    public record CaseView(String code, ReviewStatus status, List<String> requirementCodes, List<String> coverageItemCodes) {
    }

    private record PlacedItem(ItemView item, String requirementCode, Technique technique) {
    }

    public static CoverageReport report(List<RequirementView> requirements, List<ConditionView> conditions, List<CaseView> cases) {
        List<RequirementView> approved = requirements.stream().filter(r -> r.status() == ReviewStatus.APPROVED).toList();
        Set<String> approvedCodes = new HashSet<>(approved.stream().map(RequirementView::code).toList());
        List<CaseView> live = cases.stream().filter(c -> c.status() != ReviewStatus.REJECTED).toList();

        Set<String> hit = new HashSet<>();
        live.forEach(c -> hit.addAll(c.coverageItemCodes()));

        List<PlacedItem> items = conditions.stream()
            .filter(c -> approvedCodes.contains(c.requirementCode()))
            .flatMap(c -> c.items().stream().map(i -> new PlacedItem(i, c.requirementCode(), c.technique())))
            .toList();

        List<MatrixRow> matrix = approved.stream()
            .map(r -> new MatrixRow(r.code(), r.title(), r.priority(),
                live.stream().filter(c -> c.requirementCodes().contains(r.code())).map(CaseView::code).toList()))
            .toList();

        Map<Technique, List<PlacedItem>> byTechnique = new LinkedHashMap<>();
        items.forEach(i -> byTechnique.computeIfAbsent(i.technique(), t -> new ArrayList<>()).add(i));
        List<TechniqueCoverage> techniques = byTechnique.entrySet().stream()
            .map(e -> new TechniqueCoverage(e.getKey(), measures(e.getKey(), e.getValue(), hit)))
            .toList();

        return new CoverageReport(
            new Ratio((int) matrix.stream().filter(m -> !m.testCaseCodes().isEmpty()).count(), matrix.size()),
            ratio(items, hit),
            techniques,
            matrix,
            live.stream().map(CaseView::code).toList(),
            items.stream().filter(i -> !hit.contains(i.item().code()))
                .map(i -> new UncoveredItem(i.item().code(), i.item().kind(), i.item().description(), i.requirementCode(), i.technique()))
                .toList());
    }

    private static List<Measure> measures(Technique technique, List<PlacedItem> items, Set<String> hit) {
        return switch (technique) {
            case EQUIVALENCE_PARTITIONING -> List.of(measure("Partitions", items, hit));
            case BVA_2_VALUE, BVA_3_VALUE -> List.of(measure("Boundary values", items, hit));
            case DECISION_TABLE -> List.of(measure("Decision rules (columns)", items, hit));
            case STATE_TRANSITION -> List.of(
                measure("All states", only(items, CoverageItemKind.STATE), hit),
                measure("Valid transitions (0-switch)", only(items, CoverageItemKind.VALID_TRANSITION), hit),
                measure("All transitions", only(items, CoverageItemKind.VALID_TRANSITION, CoverageItemKind.INVALID_TRANSITION), hit));
            case ACCEPTANCE_CRITERIA -> List.of(measure("Acceptance criteria", items, hit));
            case CHECKLIST_BASED -> List.of(measure("Checklist items", items, hit));
            case ERROR_GUESSING -> List.of(measure("Anticipated errors", items, hit));
            case EXPLORATORY -> List.of(measure("Charters", items, hit));
        };
    }

    private static List<PlacedItem> only(List<PlacedItem> items, CoverageItemKind... kinds) {
        List<CoverageItemKind> wanted = Arrays.asList(kinds);
        return items.stream().filter(i -> wanted.contains(i.item().kind())).toList();
    }

    private static Measure measure(String label, List<PlacedItem> items, Set<String> hit) {
        Ratio r = ratio(items, hit);
        return new Measure(label, r.covered(), r.total());
    }

    private static Ratio ratio(List<PlacedItem> items, Set<String> hit) {
        return new Ratio((int) items.stream().filter(i -> hit.contains(i.item().code())).count(), items.size());
    }
}
