package io.testloom.workflow;

import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import java.util.List;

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

    /** A test case with the parts ISO/IEC/IEEE 29119-3 asks for: id, objective (title), priority, traceability, technique, preconditions, inputs and expected results. */
    public record Case(String id, String title, List<String> functionalityIds, CaseType type, Technique technique, Priority priority,
                       String preconditions, String testData, List<Step> steps) {
    }

    public record Step(String action, String expected) {
    }

    public List<Case> cases() {
        return suites.stream().flatMap(s -> s.cases().stream()).toList();
    }
}
