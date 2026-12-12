package io.testloom.workflow;

import io.testloom.core.model.Priority;
import java.util.List;

/**
 * What the business analyst draws out of the test basis: the system's functionalities, grouped into features,
 * grouped into modules. Ids (MOD-1, FEAT-1, FN-1) are assigned by the server and kept across revisions.
 */
public record BusinessAnalysis(String summary, List<Module> modules, List<String> openQuestions) {

    public record Module(String id, String name, String description, List<Feature> features) {
    }

    /** priority is the feature's risk level, likelihood x impact (CTFL 5.2.1), worked out in code by WorkflowRules.normalize. */
    public record Feature(String id, String name, String description, Priority likelihood, Priority impact, Priority priority,
                          List<Functionality> functionalities) {
    }

    public record Functionality(String id, String name, String description, String actor, String sourceRef, List<String> businessRules) {
    }

    public List<Feature> features() {
        return modules.stream().flatMap(m -> m.features().stream()).toList();
    }

    public List<Functionality> functionalities() {
        return features().stream().flatMap(f -> f.functionalities().stream()).toList();
    }
}
