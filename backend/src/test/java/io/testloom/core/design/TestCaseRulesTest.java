package io.testloom.core.design;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.design.TestCaseRules.CaseInput;
import io.testloom.core.design.TestCaseRules.ItemRef;
import io.testloom.core.design.TestCaseRules.Step;
import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Polarity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TestCaseRulesTest {

    private static final Map<String, ItemRef> ITEMS = Map.of(
        "CI-001", new ItemRef("TC0-001", CoverageItemKind.VALID_PARTITION),
        "CI-002", new ItemRef("TC0-001", CoverageItemKind.INVALID_PARTITION),
        "CI-003", new ItemRef("TC0-001", CoverageItemKind.INVALID_PARTITION),
        "CI-004", new ItemRef("TC0-002", CoverageItemKind.INVALID_PARTITION),
        "CI-005", new ItemRef("TC0-003", CoverageItemKind.BOUNDARY_VALUE),
        "CI-006", new ItemRef("TC0-004", CoverageItemKind.INVALID_TRANSITION),
        "CI-007", new ItemRef("TC0-004", CoverageItemKind.INVALID_TRANSITION));

    private static final List<Step> STEPS = List.of(new Step("Enter 17 in Age", "17", "Error: must be 18 or over"));

    private static CaseInput tc(Polarity polarity, List<String> reqs, List<String> items, List<Step> steps) {
        return new CaseInput("TC-001", polarity, reqs, items, steps);
    }

    @Test
    void acceptsAWellFormedNegativeTest() {
        assertTrue(TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-002"), STEPS), ITEMS).isEmpty());
    }

    @Test
    void needsARequirement() {
        assertEquals(List.of("TC-001 traces to no requirement."),
            TestCaseRules.check(tc(Polarity.POSITIVE, List.of(), List.of("CI-001"), STEPS), ITEMS));
    }

    @Test
    void needsAnExpectedResultOnEveryStep() {
        assertEquals(List.of("TC-001 step 2 has no expected result (every step needs a test oracle)."),
            TestCaseRules.check(tc(Polarity.POSITIVE, List.of("REQ-001"), List.of("CI-001"),
                List.of(STEPS.get(0), new Step("Click Save", "", " "))), ITEMS));
        assertEquals(List.of("TC-001 has no steps."),
            TestCaseRules.check(tc(Polarity.POSITIVE, List.of("REQ-001"), List.of("CI-001"), List.of()), ITEMS));
    }

    @Test
    void rejectsTwoInvalidPartitionsOfOneConditionInOneTest() {
        assertEquals(List.of("TC-001 combines invalid partitions CI-002, CI-003 of TC0-001; test each invalid partition on its own so one failure cannot mask another."),
            TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-002", "CI-003"), STEPS), ITEMS));
    }

    @Test
    void allowsInvalidPartitionsFromDifferentConditions() {
        assertTrue(TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-002", "CI-004"), STEPS), ITEMS).isEmpty());
    }

    @Test
    void positiveTestCannotCoverAnInvalidItem() {
        assertEquals(List.of("TC-001 is positive but covers invalid item CI-002."),
            TestCaseRules.check(tc(Polarity.POSITIVE, List.of("REQ-001"), List.of("CI-001", "CI-002"), STEPS), ITEMS));
    }

    @Test
    void negativeTestMustCoverAnInvalidItemWhenItCoversPartitions() {
        assertEquals(List.of("TC-001 is negative but covers no invalid partition or invalid transition."),
            TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-001"), STEPS), ITEMS));
        assertTrue(TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-005"), STEPS), ITEMS).isEmpty());
    }

    @Test
    void rejectsUnknownCoverageItems() {
        assertEquals(List.of("TC-001 names coverage item CI-999, which does not exist."),
            TestCaseRules.check(tc(Polarity.POSITIVE, List.of("REQ-001"), List.of("CI-001", "CI-999"), STEPS), ITEMS));
    }

    @Test
    void triesOneInvalidTransitionPerTest() {
        assertTrue(TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-006"), STEPS), ITEMS).isEmpty());
        assertEquals(List.of("TC-001 tries invalid transitions CI-006, CI-007 in one test; try one invalid transition per test so one failure cannot mask another (4.2.4)."),
            TestCaseRules.check(tc(Polarity.NEGATIVE, List.of("REQ-001"), List.of("CI-006", "CI-007"), STEPS), ITEMS));
    }
}
