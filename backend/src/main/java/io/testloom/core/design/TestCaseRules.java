package io.testloom.core.design;

import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Polarity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Checks a generated test case against ISTQB CTFL v4.0 test case rules: it traces to the test basis,
 * every step has an expected result, and invalid partitions (4.2.1) and invalid transitions (4.2.4) are tested
 * one at a time so that one failure cannot mask another.
 */
public final class TestCaseRules {

    public record Step(String action, String testData, String expectedResult) {
    }

    public record CaseInput(String code, Polarity polarity, List<String> requirementCodes, List<String> coverageItemCodes, List<Step> steps) {
    }

    /** Where a coverage item belongs: its test condition and kind. */
    public record ItemRef(String conditionCode, CoverageItemKind kind) {
    }

    private TestCaseRules() {
    }

    public static List<String> check(CaseInput tc, Map<String, ItemRef> items) {
        List<String> errors = new ArrayList<>();
        if (tc.requirementCodes().isEmpty()) {
            errors.add(tc.code() + " traces to no requirement.");
        }
        if (tc.steps().isEmpty()) {
            errors.add(tc.code() + " has no steps.");
        }
        for (int i = 0; i < tc.steps().size(); i++) {
            if (tc.steps().get(i).expectedResult() == null || tc.steps().get(i).expectedResult().isBlank()) {
                errors.add(tc.code() + " step " + (i + 1) + " has no expected result (every step needs a test oracle).");
            }
        }

        Map<String, TreeSet<String>> invalidByCondition = new TreeMap<>();
        TreeSet<String> invalidTransitions = new TreeSet<>();
        boolean coversInvalid = false;
        boolean coversValidOnly = false;
        for (String code : tc.coverageItemCodes()) {
            ItemRef ref = items.get(code);
            if (ref == null) {
                errors.add(tc.code() + " names coverage item " + code + ", which does not exist.");
                continue;
            }
            boolean invalid = ref.kind() == CoverageItemKind.INVALID_PARTITION || ref.kind() == CoverageItemKind.INVALID_TRANSITION;
            if (invalid) {
                coversInvalid = true;
                if (tc.polarity() == Polarity.POSITIVE) {
                    errors.add(tc.code() + " is positive but covers invalid item " + code + ".");
                }
            }
            if (ref.kind() == CoverageItemKind.VALID_PARTITION || ref.kind() == CoverageItemKind.VALID_TRANSITION) {
                coversValidOnly = true;
            }
            if (ref.kind() == CoverageItemKind.INVALID_PARTITION) {
                invalidByCondition.computeIfAbsent(ref.conditionCode(), k -> new TreeSet<>()).add(code);
            }
            if (ref.kind() == CoverageItemKind.INVALID_TRANSITION) {
                invalidTransitions.add(code);
            }
        }
        if (invalidTransitions.size() > 1) {
            errors.add(tc.code() + " tries invalid transitions " + String.join(", ", invalidTransitions)
                + " in one test; try one invalid transition per test so one failure cannot mask another (4.2.4).");
        }
        invalidByCondition.forEach((condition, codes) -> {
            if (codes.size() > 1) {
                errors.add(tc.code() + " combines invalid partitions " + String.join(", ", codes) + " of " + condition
                    + "; test each invalid partition on its own so one failure cannot mask another.");
            }
        });
        // Only partition and transition items say what is valid; a negative boundary or error-guess test is fine on its own.
        if (tc.polarity() == Polarity.NEGATIVE && coversValidOnly && !coversInvalid) {
            errors.add(tc.code() + " is negative but covers no invalid partition or invalid transition.");
        }
        return errors;
    }
}
