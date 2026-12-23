package io.testloom.workflow;

import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.model.TestType;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the test manager builds on an approved analysis: one suite per feature (so suites sit inside the feature's
 * module), each with test cases traced to the functionalities they check. Ids (TS-1, TC-1) are server-assigned.
 */
public record TestSuitePlan(String objective, String scope, String approach, List<String> entryCriteria, List<String> exitCriteria,
                            List<Suite> suites) {

    public enum CaseType {
        POSITIVE, NEGATIVE, BOUNDARY, EDGE
    }

    public record Suite(String id, String featureId, String name, String description, List<Case> cases) {
    }

    /**
     * A test case with the parts ISO/IEC/IEEE 29119-3 asks for: id, objective (title), priority, traceability, technique,
     * preconditions, inputs and expected results. testTypes says which runs it belongs to. edgeReason says why users rarely
     * reach the situation; only EDGE cases have one. level is the ISTQB test level (CTFL 2.2.1) and istqbTypes the ISTQB
     * test types (2.2.2, 2.2.3); istqbTypes is always worked out here from testTypes, never taken from the model.
     */
    public record Case(String id, String title, List<String> functionalityIds, CaseType type, List<PlanTestType> testTypes, TestLevel level,
                       List<TestType> istqbTypes, String edgeReason, Technique technique, Priority priority, String preconditions,
                       String testData, List<Step> steps) {

        /** Plans saved before cases had test types or a level are read with none and with the level their labels imply. */
        public Case {
            testTypes = testTypes == null ? List.of() : testTypes.stream().filter(Objects::nonNull).distinct().sorted().toList();
            level = level == null ? impliedLevel(testTypes) : level;
            istqbTypes = istqbTypes(testTypes);
        }

        /** ACCEPTANCE wins, then INTEGRATION (between this system's own parts, so component integration), else system. */
        static TestLevel impliedLevel(List<PlanTestType> labels) {
            if (labels.contains(PlanTestType.ACCEPTANCE)) {
                return TestLevel.ACCEPTANCE;
            }
            return labels.contains(PlanTestType.INTEGRATION) ? TestLevel.COMPONENT_INTEGRATION : TestLevel.SYSTEM;
        }

        /** Functional unless every label is non-functional; always black-box (no code is part of the basis); regression when labelled so. */
        static List<TestType> istqbTypes(List<PlanTestType> labels) {
            List<TestType> types = new ArrayList<>();
            boolean nonFunctional = labels.stream().anyMatch(l -> l.qualityCharacteristic() != null);
            boolean onlyNonFunctional = nonFunctional && labels.stream()
                .filter(l -> l != PlanTestType.REGRESSION && l != PlanTestType.SMOKE && l != PlanTestType.API && l != PlanTestType.UI)
                .allMatch(l -> l.qualityCharacteristic() != null);
            if (!onlyNonFunctional) {
                types.add(TestType.FUNCTIONAL);
            }
            if (nonFunctional) {
                types.add(TestType.NON_FUNCTIONAL);
            }
            types.add(TestType.BLACK_BOX);
            if (labels.contains(PlanTestType.REGRESSION)) {
                types.add(TestType.REGRESSION);
            }
            return List.copyOf(types);
        }
    }

    public record Step(String action, String expected) {
    }

    public List<Case> cases() {
        return suites.stream().flatMap(s -> s.cases().stream()).toList();
    }
}
