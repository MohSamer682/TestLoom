package io.testloom.core.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.testloom.core.coverage.CoverageCalculator.CaseView;
import io.testloom.core.coverage.CoverageCalculator.ConditionView;
import io.testloom.core.coverage.CoverageCalculator.ItemView;
import io.testloom.core.coverage.CoverageCalculator.RequirementView;
import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Priority;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoverageCalculatorTest {

    private static RequirementView req(String code, ReviewStatus status) {
        return new RequirementView(code, "Title " + code, Priority.HIGH, status);
    }

    private static CaseView test(String code, ReviewStatus status, List<String> reqs, List<String> items) {
        return new CaseView(code, status, reqs, items);
    }

    @Test
    void countsRequirementsWithAtLeastOneTest() {
        var report = CoverageCalculator.report(
            List.of(req("REQ-001", ReviewStatus.APPROVED), req("REQ-002", ReviewStatus.APPROVED),
                    req("REQ-003", ReviewStatus.APPROVED), req("REQ-004", ReviewStatus.APPROVED)),
            List.of(),
            List.of(test("TC-001", ReviewStatus.APPROVED, List.of("REQ-001"), List.of()),
                    test("TC-002", ReviewStatus.NEEDS_REVIEW, List.of("REQ-002", "REQ-003"), List.of())));

        assertEquals(new Ratio(3, 4), report.requirements());
        assertEquals(List.of(), report.matrix().get(3).testCaseCodes());
    }

    @Test
    void leavesRejectedRequirementsAndTestsOut() {
        var report = CoverageCalculator.report(
            List.of(req("REQ-001", ReviewStatus.APPROVED), req("REQ-002", ReviewStatus.REJECTED)),
            List.of(),
            List.of(test("TC-001", ReviewStatus.REJECTED, List.of("REQ-001"), List.of())));

        assertEquals(new Ratio(0, 1), report.requirements());
        assertEquals(List.of(), report.testCaseCodes());
    }

    @Test
    void splitsStateTransitionCoverageIntoStatesValidAndAllTransitions() {
        var condition = new ConditionView("REQ-001", Technique.STATE_TRANSITION, List.of(
            new ItemView("CI-001", CoverageItemKind.STATE, "Draft"),
            new ItemView("CI-002", CoverageItemKind.VALID_TRANSITION, "Draft to Pending"),
            new ItemView("CI-003", CoverageItemKind.VALID_TRANSITION, "Pending to Approved"),
            new ItemView("CI-004", CoverageItemKind.INVALID_TRANSITION, "Rejected to Approved")));
        var report = CoverageCalculator.report(
            List.of(req("REQ-001", ReviewStatus.APPROVED)), List.of(condition),
            List.of(test("TC-001", ReviewStatus.APPROVED, List.of("REQ-001"), List.of("CI-001", "CI-002", "CI-003"))));

        var measures = report.techniques().get(0).measures();
        assertEquals(new Measure("All states", 1, 1), measures.get(0));
        assertEquals(new Measure("Valid transitions (0-switch)", 2, 2), measures.get(1));
        assertEquals(new Measure("All transitions", 2, 3), measures.get(2));
        assertEquals("CI-004", report.uncoveredItems().get(0).code());
    }

    @Test
    void ignoresConditionsOfRequirementsThatAreNotApproved() {
        var condition = new ConditionView("REQ-002", Technique.EQUIVALENCE_PARTITIONING,
            List.of(new ItemView("CI-001", CoverageItemKind.VALID_PARTITION, "In range")));
        var report = CoverageCalculator.report(
            List.of(req("REQ-002", ReviewStatus.NEEDS_REVIEW)), List.of(condition), List.of());

        assertEquals(new Ratio(0, 0), report.items());
        assertEquals(List.of(), report.techniques());
    }
}
