package io.testloom.workflow;

import io.testloom.workflow.BusinessAnalysis.Feature;
import io.testloom.workflow.BusinessAnalysis.Functionality;
import io.testloom.workflow.BusinessAnalysis.Module;
import io.testloom.workflow.TestSuitePlan.Case;
import io.testloom.workflow.TestSuitePlan.Step;
import io.testloom.workflow.TestSuitePlan.Suite;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks the model's drafts in code and gives every item a stable id. The model is told these rules too, but a
 * reply is only saved when it passes them here; the errors go back to the model for one retry.
 */
public final class WorkflowRules {

    private WorkflowRules() {
    }

    // ---- Business analysis ----

    public static List<String> validate(BusinessAnalysis a) {
        List<String> errors = new ArrayList<>();
        if (a.modules() == null || a.modules().isEmpty()) {
            errors.add("\"modules\" must list at least one module.");
            return errors;
        }
        for (int m = 0; m < a.modules().size(); m++) {
            Module module = a.modules().get(m);
            String at = "modules[" + m + "]";
            if (missing(module.name()) || module.name().length() > 120) {
                errors.add(at + ".name is required and at most 120 characters.");
            }
            if (module.features() == null || module.features().isEmpty()) {
                errors.add(at + " needs at least one feature.");
                continue;
            }
            for (int f = 0; f < module.features().size(); f++) {
                Feature feature = module.features().get(f);
                String fat = at + ".features[" + f + "]";
                if (missing(feature.name()) || feature.name().length() > 120) {
                    errors.add(fat + ".name is required and at most 120 characters.");
                }
                if (feature.priority() == null) {
                    errors.add(fat + ".priority must be HIGH, MEDIUM or LOW.");
                }
                if (feature.functionalities() == null || feature.functionalities().isEmpty()) {
                    errors.add(fat + " needs at least one functionality.");
                    continue;
                }
                for (int n = 0; n < feature.functionalities().size(); n++) {
                    Functionality fn = feature.functionalities().get(n);
                    String nat = fat + ".functionalities[" + n + "]";
                    if (missing(fn.name()) || fn.name().length() > 160) {
                        errors.add(nat + ".name is required and at most 160 characters.");
                    }
                    if (missing(fn.description())) {
                        errors.add(nat + ".description is required: say what the system does.");
                    }
                    if (missing(fn.sourceRef())) {
                        errors.add(nat + ".sourceRef is required: the section or a short quote of the requirement it comes from.");
                    }
                }
            }
        }
        return errors;
    }

    /** Keeps ids the model reused correctly, gives new or broken ones the next free number, and trims text. */
    public static BusinessAnalysis normalize(BusinessAnalysis a) {
        Ids modules = new Ids("MOD", a.modules().stream().map(Module::id).toList());
        Ids features = new Ids("FEAT", a.features().stream().map(Feature::id).toList());
        Ids fns = new Ids("FN", a.functionalities().stream().map(Functionality::id).toList());
        List<Module> out = new ArrayList<>();
        for (Module m : a.modules()) {
            List<Feature> fs = new ArrayList<>();
            for (Feature f : m.features()) {
                List<Functionality> ns = new ArrayList<>();
                for (Functionality n : f.functionalities()) {
                    ns.add(new Functionality(fns.next(n.id()), trim(n.name()), trim(n.description()), trim(n.actor()), trim(n.sourceRef()),
                        lines(n.businessRules())));
                }
                fs.add(new Feature(features.next(f.id()), trim(f.name()), trim(f.description()), f.priority(), ns));
            }
            out.add(new Module(modules.next(m.id()), trim(m.name()), trim(m.description()), fs));
        }
        return new BusinessAnalysis(trim(a.summary()), out, lines(a.openQuestions()));
    }

    public static Set<String> ids(BusinessAnalysis a) {
        Set<String> ids = new LinkedHashSet<>();
        for (Module m : a.modules()) {
            ids.add(m.id());
            for (Feature f : m.features()) {
                ids.add(f.id());
                f.functionalities().forEach(n -> ids.add(n.id()));
            }
        }
        return ids;
    }

    // ---- Test plan ----

    public record PlanHeader(String objective, String scope, String approach, List<String> entryCriteria, List<String> exitCriteria) {
    }

    public static List<String> validate(PlanHeader h) {
        List<String> errors = new ArrayList<>();
        if (missing(h.objective()) || missing(h.scope()) || missing(h.approach())) {
            errors.add("objective, scope and approach are all required.");
        }
        if (h.entryCriteria() == null || h.entryCriteria().isEmpty() || h.exitCriteria() == null || h.exitCriteria().isEmpty()) {
            errors.add("entryCriteria and exitCriteria each need at least one criterion.");
        }
        return errors;
    }

    public static List<String> validate(TestSuitePlan plan, BusinessAnalysis analysis) {
        List<String> errors = validate(new PlanHeader(plan.objective(), plan.scope(), plan.approach(), plan.entryCriteria(), plan.exitCriteria()));
        errors.addAll(validateSuites(plan.suites(), analysis, analysis.features()));
        return errors;
    }

    /**
     * Checks suites written for some of the analysis's features: each suite tests one of them, each case traces to
     * functionalities of its suite's feature, and every functionality in scope has at least one case.
     */
    public static List<String> validateSuites(List<Suite> suites, BusinessAnalysis analysis, List<Feature> scope) {
        List<String> errors = new ArrayList<>();
        if (suites == null || suites.isEmpty()) {
            errors.add("\"suites\" must list at least one suite.");
            return errors;
        }
        Map<String, Feature> inScope = new HashMap<>();
        scope.forEach(f -> inScope.put(f.id(), f));
        Set<String> withSuite = new HashSet<>();
        Set<String> covered = new HashSet<>();
        for (int s = 0; s < suites.size(); s++) {
            Suite suite = suites.get(s);
            String at = "suites[" + s + "]";
            Feature feature = suite.featureId() == null ? null : inScope.get(suite.featureId());
            if (feature == null) {
                errors.add(at + ".featureId " + suite.featureId() + " is not one of " + String.join(", ", inScope.keySet()) + ".");
            } else {
                withSuite.add(feature.id());
            }
            if (missing(suite.name())) {
                errors.add(at + ".name is required.");
            }
            if (suite.cases() == null || suite.cases().isEmpty()) {
                errors.add(at + " needs at least one test case.");
                continue;
            }
            Set<String> allowed = new HashSet<>();
            if (feature != null) {
                feature.functionalities().forEach(n -> allowed.add(n.id()));
            }
            for (int c = 0; c < suite.cases().size(); c++) {
                Case tc = suite.cases().get(c);
                String cat = at + ".cases[" + c + "]";
                if (missing(tc.title())) {
                    errors.add(cat + ".title is required.");
                }
                if (tc.type() == null || tc.priority() == null) {
                    errors.add(cat + " needs type (POSITIVE, NEGATIVE, BOUNDARY or EDGE) and priority (HIGH, MEDIUM or LOW).");
                }
                if (tc.functionalityIds() == null || tc.functionalityIds().isEmpty()) {
                    errors.add(cat + ".functionalityIds must name the functionalities this case checks.");
                } else {
                    for (String id : tc.functionalityIds()) {
                        if (feature != null && !allowed.contains(id)) {
                            errors.add(cat + ".functionalityIds has " + id + ", which is not a functionality of " + feature.id() + ".");
                        } else {
                            covered.add(id);
                        }
                    }
                }
                if (tc.steps() == null || tc.steps().isEmpty()) {
                    errors.add(cat + " needs at least one step.");
                } else {
                    for (int i = 0; i < tc.steps().size(); i++) {
                        Step step = tc.steps().get(i);
                        if (missing(step.action()) || missing(step.expected())) {
                            errors.add(cat + ".steps[" + i + "] needs an action and an observable expected result.");
                        }
                    }
                }
            }
        }
        for (Feature f : scope) {
            if (!withSuite.contains(f.id())) {
                errors.add("Feature " + f.id() + " (" + f.name() + ") has no suite.");
            }
            for (Functionality n : f.functionalities()) {
                if (!covered.contains(n.id())) {
                    errors.add("Functionality " + n.id() + " (" + n.name() + ") has no test case.");
                }
            }
        }
        return errors;
    }

    public static TestSuitePlan normalize(TestSuitePlan plan) {
        Ids suites = new Ids("TS", plan.suites().stream().map(Suite::id).toList());
        Ids cases = new Ids("TC", plan.cases().stream().map(Case::id).toList());
        List<Suite> out = new ArrayList<>();
        for (Suite s : plan.suites()) {
            List<Case> cs = new ArrayList<>();
            for (Case c : s.cases()) {
                cs.add(new Case(cases.next(c.id()), trim(c.title()), List.copyOf(new LinkedHashSet<>(c.functionalityIds())), c.type(), c.priority(),
                    trim(c.preconditions()), trim(c.testData()),
                    c.steps().stream().map(st -> new Step(trim(st.action()), trim(st.expected()))).toList()));
            }
            out.add(new Suite(suites.next(s.id()), s.featureId(), trim(s.name()), trim(s.description()), cs));
        }
        return new TestSuitePlan(trim(plan.objective()), trim(plan.scope()), trim(plan.approach()), lines(plan.entryCriteria()),
            lines(plan.exitCriteria()), out);
    }

    public static Set<String> ids(TestSuitePlan plan) {
        Set<String> ids = new LinkedHashSet<>();
        for (Suite s : plan.suites()) {
            ids.add(s.id());
            s.cases().forEach(c -> ids.add(c.id()));
        }
        return ids;
    }

    /** Functionality coverage of a plan, counted here rather than taken from the model. */
    public record Coverage(int functionalities, int covered, List<String> uncovered) {
    }

    public static Coverage coverage(TestSuitePlan plan, BusinessAnalysis analysis) {
        Set<String> covered = new HashSet<>();
        plan.cases().forEach(c -> covered.addAll(c.functionalityIds()));
        List<String> all = analysis.functionalities().stream().map(Functionality::id).toList();
        List<String> uncovered = all.stream().filter(id -> !covered.contains(id)).toList();
        return new Coverage(all.size(), all.size() - uncovered.size(), uncovered);
    }

    // ---- helpers ----

    /** Hands out PREFIX-n ids: the first well-formed use of an id keeps it, the rest get the next unused number. */
    static final class Ids {
        private final String prefix;
        private final Pattern shape;
        private final Set<String> taken = new HashSet<>();
        private final Set<String> reserved = new HashSet<>();
        private int max;

        Ids(String prefix, Collection<String> proposed) {
            this.prefix = prefix;
            this.shape = Pattern.compile(Pattern.quote(prefix) + "-([1-9]\\d{0,5})");
            for (String id : proposed) {
                var m = id == null ? null : shape.matcher(id.trim());
                if (m != null && m.matches()) {
                    reserved.add(id.trim());
                    max = Math.max(max, Integer.parseInt(m.group(1)));
                }
            }
        }

        String next(String proposed) {
            String id = proposed == null ? "" : proposed.trim();
            if (reserved.contains(id) && taken.add(id)) {
                return id;
            }
            String fresh;
            do {
                fresh = prefix + "-" + (++max);
            } while (reserved.contains(fresh));
            taken.add(fresh);
            return fresh;
        }
    }

    private static boolean missing(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static List<String> lines(List<String> list) {
        return list == null ? List.of() : list.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
    }
}
