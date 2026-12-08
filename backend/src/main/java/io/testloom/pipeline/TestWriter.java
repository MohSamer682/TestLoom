package io.testloom.pipeline;

import io.testloom.config.TestLoomProperties;
import io.testloom.core.automation.AutomationSuitability;
import io.testloom.core.design.TestCaseRules;
import io.testloom.core.design.TestCaseRules.ItemRef;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Polarity;
import io.testloom.core.model.Priority;
import io.testloom.core.model.RequirementType;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.model.TestType;
import io.testloom.requirement.RequirementStore;
import io.testloom.requirement.RequirementStore.Requirement;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.Step;
import io.testloom.testcase.TestCaseStore.TestCase;
import io.testloom.testcase.TestDesignStore;
import io.testloom.testcase.TestDesignStore.Condition;
import io.testloom.testcase.TestDesignStore.Item;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Writes manual test cases for the coverage items no test covers yet; shared by the Write and Gap-fill stages. */
@Component
public class TestWriter {

    public record Reply(List<Case> testCases) {
    }

    public record Case(String title, String objective, String preconditions, String postconditions, List<Step> steps, Polarity polarity,
                       Technique technique, List<String> requirementCodes, List<String> coverageItemCodes, Automation automation) {
    }

    public record Automation(Priority executionFrequency, Priority featureStability, boolean needsHumanJudgement, boolean repeatsWithManyDataSets) {
    }

    record Placed(Item item, Condition condition) {
    }

    static final int BATCH = 6;

    private final RequirementStore requirements;
    private final TestDesignStore design;
    private final TestCaseStore cases;
    private final TransactionTemplate tx;
    private final int maxTokens;

    public TestWriter(RequirementStore requirements, TestDesignStore design, TestCaseStore cases, TransactionTemplate tx, TestLoomProperties p) {
        this.requirements = requirements;
        this.design = design;
        this.cases = cases;
        this.tx = tx;
        this.maxTokens = p.llm().maxOutputTokens();
    }

    /** Uncovered items of approved requirements, in design order. */
    public List<Placed> uncovered(UUID project) {
        Set<String> approved = requirements.list(project).stream().filter(r -> r.status() == ReviewStatus.APPROVED).map(Requirement::code).collect(Collectors.toSet());
        Set<String> hit = cases.coveredItemCodes(project);
        return design.list(project).stream().filter(c -> approved.contains(c.requirementCode()))
            .flatMap(c -> c.items().stream().map(i -> new Placed(i, c))).filter(p -> !hit.contains(p.item().code())).toList();
    }

    /** Returns the number of test cases written. */
    public int write(Stage.Context ctx, List<Placed> todo) {
        Map<String, Requirement> reqs = requirements.list(ctx.projectId()).stream().collect(Collectors.toMap(Requirement::code, Function.identity()));
        Map<String, ItemRef> allItems = new HashMap<>();
        design.list(ctx.projectId()).forEach(c -> c.items().forEach(i -> allItems.put(i.code(), new ItemRef(c.code(), i.kind()))));

        Map<Condition, List<Item>> byCondition = new LinkedHashMap<>();
        todo.forEach(p -> byCondition.computeIfAbsent(p.condition(), k -> new ArrayList<>()).add(p.item()));
        List<Map.Entry<Condition, List<Item>>> groups = new ArrayList<>(byCondition.entrySet());

        List<Reply> replies = new ArrayList<>();
        for (int i = 0; i < groups.size(); i += BATCH) {
            var batch = groups.subList(i, Math.min(groups.size(), i + BATCH));
            ctx.progress().accept("Writing tests for " + batch.get(0).getKey().code() + (batch.size() > 1 ? " to " + batch.get(batch.size() - 1).getKey().code() : ""));
            replies.add(StructuredCaller.call(ctx.llm(), Prompts.WRITE, prompt(batch, reqs), maxTokens, Reply.class, r -> validate(r, batch, reqs, allItems)));
        }
        int[] written = {0};
        tx.executeWithoutResult(s -> {
            int seq = cases.nextSeq(ctx.projectId());
            for (Reply reply : replies) {
                for (Case c : reply.testCases()) {
                    List<Requirement> traced = c.requirementCodes().stream().map(reqs::get).toList();
                    Requirement lead = traced.get(0);
                    Priority priority = traced.stream().map(Requirement::priority).min(Comparator.naturalOrder()).orElse(Priority.MEDIUM);
                    var assessment = AutomationSuitability.assess(new AutomationSuitability.Factors(c.automation().executionFrequency(),
                        c.automation().featureStability(), priority, c.automation().needsHumanJudgement() || c.technique() == Technique.EXPLORATORY,
                        c.automation().repeatsWithManyDataSets()));
                    UUID suite = suiteFor(ctx.projectId(), lead, c.technique());
                    cases.insert(ctx.projectId(), seq, new TestCase(UUID.randomUUID(), "TC-%03d".formatted(seq), suite, c.title().trim(), text(c.objective()),
                        text(c.preconditions()), text(c.postconditions()), c.steps(), priority, c.polarity(), c.technique(), c.requirementCodes(),
                        c.coverageItemCodes(), assessment.candidate(), String.join(" ", assessment.reasons()), ReviewStatus.NEEDS_REVIEW,
                        ExecutionStatus.NOT_RUN, "", null));
                    seq++;
                    written[0]++;
                }
            }
        });
        return written[0];
    }

    private UUID suiteFor(UUID project, Requirement lead, Technique technique) {
        boolean nonFunctional = lead.type() == RequirementType.NON_FUNCTIONAL;
        boolean acceptance = technique == Technique.ACCEPTANCE_CRITERIA;
        String base = nonFunctional ? words(lead.qualityCharacteristic().name()) : lead.feature();
        String name = acceptance ? base + " (acceptance)" : base;
        name = name.length() > 120 ? name.substring(0, 120) : name;
        TestLevel level = acceptance ? TestLevel.ACCEPTANCE : TestLevel.SYSTEM;
        TestType type = nonFunctional ? TestType.NON_FUNCTIONAL : TestType.FUNCTIONAL;
        String description = (acceptance ? "Acceptance" : "System") + " tests, " + (nonFunctional ? "non-functional" : "functional") + ", for " + base;
        return cases.suite(project, name, description.length() > 300 ? description.substring(0, 300) : description, level, type);
    }

    static String words(String constant) {
        String s = constant.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String prompt(List<Map.Entry<Condition, List<Item>>> batch, Map<String, Requirement> reqs) {
        StringBuilder sb = new StringBuilder("Write test cases that cover these coverage items:\n");
        for (var e : batch) {
            Condition c = e.getKey();
            Requirement r = reqs.get(c.requirementCode());
            sb.append("\n").append(c.code()).append(" for ").append(r.code()).append(" (").append(r.title()).append("; risk ").append(r.priority()).append(")\n")
                .append("  Feature: ").append(r.feature()).append("\n  Requirement: ").append(r.statement());
            if (!r.acceptanceCriteria().isEmpty()) {
                sb.append("\n  Acceptance criteria: ").append(String.join(" | ", r.acceptanceCriteria()));
            }
            sb.append("\n  Condition: ").append(c.description())
                .append("\n  Technique: ").append(c.technique()).append('\n');
            for (Item i : e.getValue()) {
                sb.append("  - ").append(i.code()).append(" ").append(i.kind()).append(": ").append(i.description());
                if (!i.testData().isEmpty()) {
                    sb.append(" | data: ").append(i.testData());
                }
                if (!i.expected().isEmpty()) {
                    sb.append(" | expected: ").append(i.expected());
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    static List<String> validate(Reply reply, List<Map.Entry<Condition, List<Item>>> batch, Map<String, Requirement> reqs, Map<String, ItemRef> allItems) {
        if (reply.testCases() == null || reply.testCases().isEmpty()) {
            return List.of("\"testCases\" must list at least one test case.");
        }
        Map<String, Technique> batchItems = new HashMap<>();
        Map<String, String> itemRequirement = new HashMap<>();
        batch.forEach(e -> e.getValue().forEach(i -> {
            batchItems.put(i.code(), e.getKey().technique());
            itemRequirement.put(i.code(), e.getKey().requirementCode());
        }));
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < reply.testCases().size(); i++) {
            Case c = reply.testCases().get(i);
            String at = "testCases[" + i + "]";
            if (c.title() == null || c.title().isBlank() || c.title().length() > 200) {
                errors.add(at + ".title is required and at most 200 characters.");
            }
            if (c.polarity() == null || c.technique() == null || c.automation() == null
                    || c.automation().executionFrequency() == null || c.automation().featureStability() == null) {
                errors.add(at + " needs polarity, technique and automation (executionFrequency, featureStability).");
                continue;
            }
            List<String> reqCodes = c.requirementCodes() == null ? List.of() : c.requirementCodes();
            List<String> itemCodes = c.coverageItemCodes() == null ? List.of() : c.coverageItemCodes();
            reqCodes.stream().filter(code -> !reqs.containsKey(code) || reqs.get(code).status() != ReviewStatus.APPROVED)
                .forEach(code -> errors.add(at + " cites " + code + ", which is not an approved requirement."));
            if (itemCodes.isEmpty()) {
                errors.add(at + " covers no coverage item.");
            }
            for (String code : itemCodes) {
                if (!batchItems.containsKey(code)) {
                    if (allItems.containsKey(code)) {
                        errors.add(at + " names " + code + ", which is not in this request.");
                    }
                    continue; // unknown codes are reported by TestCaseRules
                }
                if (batchItems.get(code) != c.technique()) {
                    errors.add(at + " is " + c.technique() + " but " + code + " belongs to a " + batchItems.get(code) + " condition.");
                }
                if (!reqCodes.contains(itemRequirement.get(code))) {
                    errors.add(at + " covers " + code + " but does not list its requirement " + itemRequirement.get(code) + ".");
                }
            }
            // Requirement coverage is counted from these links, so a code the test does not exercise would report false coverage.
            Set<String> exercised = itemCodes.stream().map(itemRequirement::get).filter(Objects::nonNull).collect(Collectors.toSet());
            reqCodes.stream().filter(code -> reqs.containsKey(code) && !exercised.contains(code))
                .forEach(code -> errors.add(at + " lists " + code + " but covers none of its coverage items; list only the requirements it tests."));
            if (c.steps() != null) {
                for (int j = 0; j < c.steps().size(); j++) {
                    if (c.steps().get(j).action() == null || c.steps().get(j).action().isBlank()) {
                        errors.add(at + " step " + (j + 1) + " has no action.");
                    }
                }
            }
            List<TestCaseRules.Step> steps = c.steps() == null ? List.of()
                : c.steps().stream().map(s -> new TestCaseRules.Step(s.action(), s.testData(), s.expectedResult())).toList();
            errors.addAll(TestCaseRules.check(new TestCaseRules.CaseInput(at, c.polarity(), reqCodes, itemCodes, steps), allItems));
        }
        return errors;
    }

    private static String text(String s) {
        return s == null ? "" : s.trim();
    }
}
