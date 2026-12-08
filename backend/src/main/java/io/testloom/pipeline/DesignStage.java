package io.testloom.pipeline;

import io.testloom.config.TestLoomProperties;
import io.testloom.core.design.TechniqueRules;
import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import io.testloom.requirement.RequirementStore;
import io.testloom.requirement.RequirementStore.Requirement;
import io.testloom.testcase.TestDesignStore;
import io.testloom.testcase.TestDesignStore.Condition;
import io.testloom.testcase.TestDesignStore.Item;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Test design: conditions, the technique for each, and the coverage items that technique defines (CTFL ch. 4). */
@Component
public class DesignStage implements Stage {

    public record Reply(List<Cond> conditions) {
    }

    public record Cond(String requirementCode, String description, Technique technique, String rationale, List<CItem> coverageItems) {
    }

    public record CItem(CoverageItemKind kind, String description, String testData, String expected) {
    }

    static final int BATCH = 8;

    private final RequirementStore requirements;
    private final TestDesignStore design;
    private final TransactionTemplate tx;
    private final int maxTokens;

    public DesignStage(RequirementStore requirements, TestDesignStore design, TransactionTemplate tx, TestLoomProperties p) {
        this.requirements = requirements;
        this.design = design;
        this.tx = tx;
        this.maxTokens = p.llm().maxOutputTokens();
    }

    @Override
    public StageName name() {
        return StageName.DESIGN;
    }

    @Override
    public String run(Context ctx) {
        List<Requirement> approved = requirements.list(ctx.projectId()).stream().filter(r -> r.status() == ReviewStatus.APPROVED).toList();
        if (approved.isEmpty()) {
            throw new StageException("Approve at least one requirement before generating tests.");
        }
        Set<String> designed = design.list(ctx.projectId()).stream().map(Condition::requirementCode).collect(Collectors.toSet());
        List<Requirement> todo = approved.stream().filter(r -> !designed.contains(r.code())).toList();
        if (todo.isEmpty()) {
            return "Every approved requirement already has test conditions";
        }
        List<Reply> replies = new ArrayList<>();
        for (int i = 0; i < todo.size(); i += BATCH) {
            List<Requirement> batch = todo.subList(i, Math.min(todo.size(), i + BATCH));
            ctx.progress().accept("Designing tests for " + batch.get(0).code() + " to " + batch.get(batch.size() - 1).code());
            replies.add(StructuredCaller.call(ctx.llm(), Prompts.DESIGN, prompt(batch), maxTokens, Reply.class, r -> validate(r, batch)));
        }
        int[] counts = new int[2];
        tx.executeWithoutResult(s -> {
            int cSeq = design.nextConditionSeq(ctx.projectId());
            int iSeq = design.nextItemSeq(ctx.projectId());
            for (Reply reply : replies) {
                for (Cond c : reply.conditions()) {
                    UUID id = UUID.randomUUID();
                    design.insertCondition(ctx.projectId(), cSeq, new Condition(id, "TCN-%03d".formatted(cSeq), c.requirementCode(), c.description().trim(),
                        c.technique(), c.rationale() == null ? "" : c.rationale().trim(), List.of()));
                    cSeq++;
                    for (CItem it : c.coverageItems()) {
                        design.insertItem(ctx.projectId(), id, iSeq, new Item(UUID.randomUUID(), "CI-%03d".formatted(iSeq), it.kind(), it.description().trim(),
                            it.testData() == null ? "" : it.testData().trim(), it.expected() == null ? "" : it.expected().trim()));
                        iSeq++;
                        counts[1]++;
                    }
                    counts[0]++;
                }
            }
        });
        return counts[0] + " test conditions with " + counts[1] + " coverage items";
    }

    static String prompt(List<Requirement> batch) {
        StringBuilder sb = new StringBuilder("Design test conditions for these approved requirements:\n");
        for (Requirement r : batch) {
            sb.append("\n").append(r.code()).append(" [").append(r.type()).append(r.qualityCharacteristic() == null ? "" : ", " + r.qualityCharacteristic())
                .append(", risk ").append(r.priority()).append("] ").append(r.title())
                .append("\n  Feature: ").append(r.feature()).append("\n  ").append(r.statement()).append('\n');
            r.acceptanceCriteria().forEach(a -> sb.append("  - acceptance criterion: ").append(a).append('\n'));
        }
        return sb.toString();
    }

    static List<String> validate(Reply reply, List<Requirement> batch) {
        List<String> errors = new ArrayList<>();
        if (reply.conditions() == null) {
            return List.of("\"conditions\" is required.");
        }
        Map<String, Requirement> byCode = batch.stream().collect(Collectors.toMap(Requirement::code, Function.identity()));
        for (int i = 0; i < reply.conditions().size(); i++) {
            Cond c = reply.conditions().get(i);
            String at = "conditions[" + i + "]";
            Requirement req = c.requirementCode() == null ? null : byCode.get(c.requirementCode());
            if (req == null) {
                errors.add(at + ".requirementCode " + c.requirementCode() + " is not one of " + String.join(", ", byCode.keySet()) + ".");
            }
            if (c.technique() == null) {
                errors.add(at + ".technique is missing or not an ISTQB technique this tool uses.");
                continue;
            }
            if (c.description() == null || c.description().isBlank()) {
                errors.add(at + ".description is required.");
            }
            List<CItem> items = c.coverageItems() == null ? List.of() : c.coverageItems();
            for (int j = 0; j < items.size(); j++) {
                CItem it = items.get(j);
                if (it.kind() == null || it.description() == null || it.description().isBlank()) {
                    errors.add(at + ".coverageItems[" + j + "] needs a kind and a description.");
                } else if (it.kind() != CoverageItemKind.STATE && (it.expected() == null || it.expected().isBlank())) {
                    errors.add(at + ".coverageItems[" + j + "] needs the expected result (test oracle).");
                }
            }
            TechniqueRules.check(c.technique(), items.stream().map(CItem::kind).filter(Objects::nonNull).toList())
                .forEach(e -> errors.add(at + ": " + e));
            if (req != null && c.technique() == Technique.ACCEPTANCE_CRITERIA && items.size() < req.acceptanceCriteria().size()) {
                errors.add(at + ": " + req.code() + " has " + req.acceptanceCriteria().size() + " acceptance criteria; give one coverage item for each.");
            }
        }
        Set<String> covered = reply.conditions().stream().map(Cond::requirementCode).collect(Collectors.toSet());
        Set<String> acceptanceTested = reply.conditions().stream().filter(c -> c.technique() == Technique.ACCEPTANCE_CRITERIA)
            .map(Cond::requirementCode).collect(Collectors.toSet());
        for (Requirement r : batch) {
            int criteria = r.acceptanceCriteria().size();
            if (!covered.contains(r.code())) {
                errors.add(r.code() + " has no test condition; give it at least one.");
            } else if (criteria > 0 && !acceptanceTested.contains(r.code())) {
                errors.add(r.code() + " has " + criteria + (criteria == 1 ? " acceptance criterion" : " acceptance criteria")
                    + " but no ACCEPTANCE_CRITERIA condition; add one with an item for each criterion.");
            }
        }
        return errors;
    }
}
