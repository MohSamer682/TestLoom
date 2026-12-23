package io.testloom.workflow;

import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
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
     * reach the situation; only EDGE cases have one.
     */
    public record Case(String id, String title, List<String> functionalityIds, CaseType type, List<PlanTestType> testTypes, String edgeReason,
                       Technique technique, Priority priority, String preconditions, String testData, List<Step> steps) {

        /** Plans saved before cases had test types are read with none. */
        public Case {
            testTypes = testTypes == null ? List.of() : testTypes.stream().filter(Objects::nonNull).distinct().sorted().toList();
        }
    }

    public record Step(String action, String expected) {
    }

    public List<Case> cases() {
        return suites.stream().flatMap(s -> s.cases().stream()).toList();
    }
}
