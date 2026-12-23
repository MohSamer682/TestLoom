package io.testloom.workflow;

import static io.testloom.core.text.Text.clean;
import static io.testloom.core.text.Text.missing;

import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.risk.RiskLevel;
import io.testloom.workflow.BusinessAnalysis.Feature;
import io.testloom.workflow.BusinessAnalysis.Functionality;
import io.testloom.workflow.BusinessAnalysis.Module;
import io.testloom.workflow.TestSuitePlan.Case;
import io.testloom.workflow.TestSuitePlan.Step;
import io.testloom.workflow.TestSuitePlan.Suite;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
                if (feature.likelihood() == null || feature.impact() == null) {
                    errors.add(fat + " needs likelihood and impact (HIGH, MEDIUM or LOW): its risk level is likelihood x impact.");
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
                    ns.add(new Functionality(fns.next(n.id()), clean(n.name()), clean(n.description()), clean(n.actor()), clean(n.sourceRef()),
                        lines(n.businessRules())));
                }
                fs.add(new Feature(features.next(f.id()), clean(f.name()), clean(f.description()), f.likelihood(), f.impact(), risk(f), ns));
            }
            out.add(new Module(modules.next(m.id()), clean(m.name()), clean(m.description()), fs));
        }
        return new BusinessAnalysis(clean(a.summary()), out, lines(a.openQuestions()));
    }

    /** Risk level from likelihood and impact when both are given; an older draft without them keeps its priority. */
    private static Priority risk(Feature f) {
        return f.likelihood() != null && f.impact() != null ? RiskLevel.of(f.likelihood(), f.impact()) : f.priority();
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
            return errors;
        }
        for (int i = 0; i < h.exitCriteria().size(); i++) {
            if (!measurable(h.exitCriteria().get(i))) {
                errors.add("exitCriteria[" + i + "] is not measurable: give a number or percentage, or say all, every or no (CTFL 5.1.3).");
            }
        }
        return errors;
    }

    /** Checks a plan, or the part of one that holds the suites of the features in scope. */
    public static List<String> validate(TestSuitePlan plan, BusinessAnalysis analysis, List<Feature> scope) {
        List<String> errors = validate(new PlanHeader(plan.objective(), plan.scope(), plan.approach(), plan.entryCriteria(), plan.exitCriteria()));
        errors.addAll(validateSuites(plan.suites(), analysis, scope));
        return errors;
    }

    /**
     * Checks suites written for some of the analysis's features: each suite tests one of them and has a regression
     * case, each case traces to its suite's feature and names its test types, and every functionality in scope has
     * a case for normal use and one for an edge situation.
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
        Set<String> challenged = new HashSet<>();
        Set<String> edged = new HashSet<>();
        Set<String> known = new HashSet<>();
        analysis.functionalities().forEach(n -> known.add(n.id()));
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
                if (tc.technique() == null) {
                    errors.add(cat + ".technique must name the ISTQB test technique the case was derived with.");
                } else if (tc.type() == TestSuitePlan.CaseType.BOUNDARY && !BOUNDARY.contains(tc.technique())) {
                    errors.add(cat + " is a BOUNDARY case, so its technique is BVA_2_VALUE or BVA_3_VALUE.");
                }
                if (tc.type() == TestSuitePlan.CaseType.BOUNDARY && missing(tc.testData())) {
                    errors.add(cat + " is a BOUNDARY case: testData must give the exact boundary values.");
                }
                if (tc.testTypes().isEmpty()) {
                    errors.add(cat + ".testTypes must name at least one of " + TEST_TYPES + ".");
                }
                if (tc.type() == TestSuitePlan.CaseType.EDGE && missing(tc.edgeReason())) {
                    errors.add(cat + " is an EDGE case: edgeReason must say why users rarely reach this situation.");
                }
                if (tc.type() == TestSuitePlan.CaseType.EDGE && tc.technique() != null && !EDGE.contains(tc.technique())) {
                    errors.add(cat + " is an EDGE case, so its technique is ERROR_GUESSING (an anticipated failure), BVA_2_VALUE or "
                        + "BVA_3_VALUE (an extreme value at a stated limit) or STATE_TRANSITION (an unexpected order of events).");
                }
                errors.addAll(levelErrors(cat, tc));
                boolean crossesFeatures = tc.testTypes().contains(PlanTestType.INTEGRATION) || tc.testTypes().contains(PlanTestType.END_TO_END);
                if (tc.functionalityIds() == null || tc.functionalityIds().isEmpty()) {
                    errors.add(cat + ".functionalityIds must name the functionalities this case checks.");
                } else {
                    for (String id : tc.functionalityIds()) {
                        if (allowed.contains(id)) {
                            covered.add(id);
                            if (tc.type() == TestSuitePlan.CaseType.NEGATIVE || tc.type() == TestSuitePlan.CaseType.BOUNDARY) {
                                challenged.add(id);
                            } else if (tc.type() == TestSuitePlan.CaseType.EDGE) {
                                edged.add(id);
                            }
                        } else if (feature != null && !(crossesFeatures && known.contains(id))) {
                            errors.add(cat + ".functionalityIds has " + id + ", which is not a functionality of " + feature.id() + ".");
                        }
                    }
                    if (feature != null && tc.functionalityIds().stream().noneMatch(allowed::contains)) {
                        errors.add(cat + ".functionalityIds must name at least one functionality of " + feature.id() + ".");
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
            if (suite.cases().stream().noneMatch(tc -> tc.testTypes().contains(PlanTestType.REGRESSION))) {
                errors.add(at + " has no REGRESSION case: mark the cases to repeat after every change (CTFL 2.2.3).");
            }
        }
        for (Feature f : scope) {
            if (!withSuite.contains(f.id())) {
                errors.add("Feature " + f.id() + " (" + f.name() + ") has no suite.");
            }
            for (Functionality n : f.functionalities()) {
                if (!covered.contains(n.id())) {
                    errors.add("Functionality " + n.id() + " (" + n.name() + ") has no test case.");
                    continue;
                }
                if (!edged.contains(n.id())) {
                    errors.add("Functionality " + n.id() + " (" + n.name() + ") has no EDGE case: add one for a situation users rarely "
                        + "or never expect to reach.");
                }
                if (n.businessRules() != null && !n.businessRules().isEmpty() && !challenged.contains(n.id())) {
                    errors.add("Functionality " + n.id() + " (" + n.name() + ") has business rules but only positive cases: add a NEGATIVE "
                        + "or BOUNDARY case that breaks a rule (invalid partition or boundary, CTFL 4.2).");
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
                cs.add(new Case(cases.next(c.id()), clean(c.title()), List.copyOf(new LinkedHashSet<>(c.functionalityIds())), c.type(), c.testTypes(),
                    c.level(), null, c.type() == TestSuitePlan.CaseType.EDGE ? clean(c.edgeReason()) : "", c.technique(), c.priority(),
                    clean(c.preconditions()), clean(c.testData()),
                    c.steps().stream().map(st -> new Step(clean(st.action()), clean(st.expected()))).toList()));
            }
            out.add(new Suite(suites.next(s.id()), s.featureId(), clean(s.name()), clean(s.description()), cs));
        }
        return new TestSuitePlan(clean(plan.objective()), clean(plan.scope()), clean(plan.approach()), lines(plan.entryCriteria()),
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

    /**
     * Splits features into groups small enough for one reply: a group closes once the next feature would take it past
     * the limit. A single larger feature still gets a group of its own.
     */
    public static List<List<Feature>> batches(List<Feature> features) {
        List<List<Feature>> out = new ArrayList<>();
        int size = 0;
        for (Feature f : features) {
            int n = f.functionalities().size();
            if (out.isEmpty() || size + n > MAX_FUNCTIONALITIES_PER_REPLY) {
                out.add(new ArrayList<>());
                size = 0;
            }
            out.get(out.size() - 1).add(f);
            size += n;
        }
        return out;
    }

    // ---- helpers ----

    /** About six cases each fit the output limit (testloom.llm.max-output-tokens) with room to spare. */
    static final int MAX_FUNCTIONALITIES_PER_REPLY = 6;

    private static final String TEST_TYPES = Arrays.stream(PlanTestType.values()).map(Enum::name).collect(Collectors.joining(", "));

    private static final Set<Technique> BOUNDARY = Set.of(Technique.BVA_2_VALUE, Technique.BVA_3_VALUE);

    /** ISTQB has no "edge case"; a rare or unexpected situation is found by error guessing, extreme boundary values or state transitions. */
    private static final Set<Technique> EDGE = Set.of(Technique.ERROR_GUESSING, Technique.BVA_2_VALUE, Technique.BVA_3_VALUE, Technique.STATE_TRANSITION);

    /** Levels a plan case can have: black-box testing from documents cannot reach component (unit) testing. */
    private static final Set<TestLevel> PLAN_LEVELS = Set.of(TestLevel.COMPONENT_INTEGRATION, TestLevel.SYSTEM, TestLevel.SYSTEM_INTEGRATION,
        TestLevel.ACCEPTANCE);

    /** The case's ISTQB test level (CTFL 2.2.1) must agree with its INTEGRATION and ACCEPTANCE labels. */
    static List<String> levelErrors(String at, Case tc) {
        List<String> errors = new ArrayList<>();
        TestLevel level = tc.level();
        boolean acceptance = tc.testTypes().contains(PlanTestType.ACCEPTANCE);
        boolean integration = tc.testTypes().contains(PlanTestType.INTEGRATION);
        boolean integrationLevel = level == TestLevel.COMPONENT_INTEGRATION || level == TestLevel.SYSTEM_INTEGRATION;
        if (!PLAN_LEVELS.contains(level)) {
            errors.add(at + ".level must be SYSTEM, COMPONENT_INTEGRATION, SYSTEM_INTEGRATION or ACCEPTANCE.");
        } else if (acceptance != (level == TestLevel.ACCEPTANCE)) {
            errors.add(at + (acceptance ? " is labelled ACCEPTANCE, so its level is ACCEPTANCE." : " has level ACCEPTANCE, so testTypes includes ACCEPTANCE."));
        } else if (!acceptance && integration != integrationLevel) {
            errors.add(at + (integration
                ? " is labelled INTEGRATION, so its level is COMPONENT_INTEGRATION (between this system's own modules) or SYSTEM_INTEGRATION (with an external system or service)."
                : " has an integration level, so testTypes includes INTEGRATION."));
        }
        return errors;
    }

    private static final Pattern MEASURABLE = Pattern.compile("\\d|%|\\b(all|every|each|no|none|zero)\\b", Pattern.CASE_INSENSITIVE);

    /** A criterion someone can check off: it holds a number or percentage, or a quantifier such as all, every or no. */
    static boolean measurable(String criterion) {
        return criterion != null && MEASURABLE.matcher(criterion).find();
    }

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
            String id = clean(proposed);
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

    private static List<String> lines(List<String> list) {
        return list == null ? List.of() : list.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
    }
}
