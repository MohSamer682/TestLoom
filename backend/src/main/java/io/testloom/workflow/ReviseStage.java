package io.testloom.workflow;

import io.testloom.common.BadRequestException;
import io.testloom.config.TestLoomProperties;
import io.testloom.pipeline.Stage;
import io.testloom.pipeline.StageName;
import io.testloom.pipeline.StructuredCaller;
import io.testloom.workflow.WorkflowStore.Comment;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends a draft and the tester's open comments to the model, which returns the whole revised draft and what it
 * did for each comment. The revision is checked like a first draft, saved as a new version, and the comments
 * are marked applied with the model's answer.
 */
public abstract class ReviseStage<T> implements Stage {

    public record Resolution(String comment, String change) {
    }

    protected final WorkflowStore store;
    protected final WorkflowService workflow;
    private final TransactionTemplate tx;
    private final int maxTokens;

    protected ReviseStage(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
        this.store = store;
        this.workflow = workflow;
        this.tx = tx;
        this.maxTokens = p.llm().maxOutputTokens();
    }

    protected abstract WorkflowStage stage();

    /** Calls the model with the system prompt, the prompt and a validator that also checks the resolutions. */
    protected abstract Revision<T> call(Context ctx, String user, int maxTokens, Set<String> commentKeys);

    protected abstract T current(UUID project);

    protected abstract String context(UUID project);

    protected abstract T normalize(T document);

    protected abstract Integer basedOn(UUID project);

    protected boolean mayReviseWithoutComments(UUID project) {
        return false;
    }

    protected record Revision<T>(T document, List<Resolution> resolutions) {
    }

    @Override
    public void check(UUID projectId) {
        workflow.requireDraft(projectId, stage());
        if (store.open(projectId, stage()).isEmpty() && !mayReviseWithoutComments(projectId)) {
            throw new BadRequestException("Add a comment saying what should change first.");
        }
    }

    @Override
    public String run(Context ctx) {
        check(ctx.projectId());
        List<Comment> open = store.open(ctx.projectId(), stage());
        Map<String, Comment> keyed = new LinkedHashMap<>();
        for (Comment c : open) {
            keyed.put("C" + (keyed.size() + 1), c);
        }
        StringBuilder user = new StringBuilder(context(ctx.projectId()));
        user.append("Current draft:\n").append(workflow.write(current(ctx.projectId()))).append("\n\n");
        if (keyed.isEmpty()) {
            user.append("There are no comments. Update the draft so that it matches the analysis above, and reply with an empty resolutions list.\n");
        } else {
            user.append("Comments to apply:\n");
            keyed.forEach((key, c) -> user.append("- ").append(key).append(" on ")
                .append(c.targetId() == null ? "the whole draft" : c.targetId()).append(": ").append(c.body()).append('\n'));
        }
        ctx.progress().accept("Applying " + (keyed.isEmpty() ? "the analysis changes" : keyed.size() == 1 ? "1 comment" : keyed.size() + " comments"));
        Revision<T> revision = call(ctx, user.toString(), maxTokens, keyed.keySet());
        T document = normalize(revision.document());
        Map<String, String> changes = new LinkedHashMap<>();
        revision.resolutions().forEach(r -> changes.put(r.comment().trim(), r.change() == null ? "" : r.change().trim()));
        tx.executeWithoutResult(s -> {
            int version = store.save(ctx.projectId(), stage(), workflow.write(document), basedOn(ctx.projectId()));
            keyed.forEach((key, c) -> store.markApplied(c.id(), changes.get(key), version));
        });
        return keyed.isEmpty() ? "Updated to match the analysis" : "Applied " + (keyed.size() == 1 ? "1 comment" : keyed.size() + " comments");
    }

    /** Every comment must come back with a resolution, and only those comments. */
    static List<String> resolutionErrors(List<Resolution> resolutions, Set<String> keys) {
        List<String> errors = new ArrayList<>();
        if (resolutions == null) {
            errors.add("\"resolutions\" is required (one entry per comment).");
            return errors;
        }
        Set<String> seen = new HashSet<>();
        for (Resolution r : resolutions) {
            if (r.comment() == null || !keys.contains(r.comment().trim())) {
                errors.add("resolutions has comment " + r.comment() + ", which is not one of " + String.join(", ", keys) + ".");
            } else if (r.change() == null || r.change().isBlank()) {
                errors.add("The resolution of " + r.comment() + " must say what changed.");
            } else {
                seen.add(r.comment().trim());
            }
        }
        for (String key : keys) {
            if (!seen.contains(key)) {
                errors.add("Comment " + key + " has no resolution.");
            }
        }
        return errors;
    }

    @Component
    public static class Analysis extends ReviseStage<BusinessAnalysis> {

        public record Reply(BusinessAnalysis document, List<Resolution> resolutions) {
        }

        public Analysis(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
            super(store, workflow, tx, p);
        }

        @Override
        public StageName name() {
            return StageName.REVISE_ANALYSIS;
        }

        @Override
        protected WorkflowStage stage() {
            return WorkflowStage.ANALYSIS;
        }

        @Override
        protected Revision<BusinessAnalysis> call(Context ctx, String user, int maxTokens, Set<String> keys) {
            Reply r = StructuredCaller.call(ctx.llm(), WorkflowPrompts.REVISE_ANALYSIS, user, maxTokens, Reply.class, reply -> {
                if (reply.document() == null) {
                    return List.of("\"document\" must hold the complete revised analysis.");
                }
                List<String> errors = new ArrayList<>(WorkflowRules.validate(reply.document()));
                errors.addAll(resolutionErrors(reply.resolutions(), keys));
                return errors;
            });
            return new Revision<>(r.document(), r.resolutions());
        }

        @Override
        protected BusinessAnalysis current(UUID project) {
            return workflow.analysis(workflow.requireDraft(project, WorkflowStage.ANALYSIS));
        }

        @Override
        protected String context(UUID project) {
            return "";
        }

        @Override
        protected BusinessAnalysis normalize(BusinessAnalysis document) {
            return WorkflowRules.normalize(document);
        }

        @Override
        protected Integer basedOn(UUID project) {
            return null;
        }
    }

    @Component
    public static class Plan extends ReviseStage<TestSuitePlan> {

        public record Reply(TestSuitePlan document, List<Resolution> resolutions) {
        }

        public Plan(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
            super(store, workflow, tx, p);
        }

        @Override
        public StageName name() {
            return StageName.REVISE_TEST_PLAN;
        }

        @Override
        protected WorkflowStage stage() {
            return WorkflowStage.TEST_PLAN;
        }

        @Override
        public void check(UUID projectId) {
            workflow.approvedAnalysis(projectId);
            super.check(projectId);
        }

        /** A plan drafted on an older analysis can be brought up to date without a comment. */
        @Override
        protected boolean mayReviseWithoutComments(UUID project) {
            return workflow.planIsStale(project);
        }

        @Override
        protected Revision<TestSuitePlan> call(Context ctx, String user, int maxTokens, Set<String> keys) {
            BusinessAnalysis analysis = workflow.analysis(workflow.approvedAnalysis(ctx.projectId()));
            Reply r = StructuredCaller.call(ctx.llm(), WorkflowPrompts.REVISE_PLAN, user, maxTokens, Reply.class, reply -> {
                if (reply.document() == null || reply.document().suites() == null) {
                    return List.of("\"document\" must hold the complete revised plan with its suites.");
                }
                List<String> errors = new ArrayList<>(WorkflowRules.validate(reply.document(), analysis));
                errors.addAll(resolutionErrors(reply.resolutions(), keys));
                return errors;
            });
            return new Revision<>(r.document(), r.resolutions());
        }

        @Override
        protected TestSuitePlan current(UUID project) {
            return workflow.plan(workflow.requireDraft(project, WorkflowStage.TEST_PLAN));
        }

        @Override
        protected String context(UUID project) {
            String note = workflow.planIsStale(project) ? " It changed after this plan was drafted: bring the plan in line with it." : "";
            return "Approved business analysis (the plan must cover it)." + note + "\n"
                + workflow.write(workflow.analysis(workflow.approvedAnalysis(project))) + "\n\n";
        }

        @Override
        protected TestSuitePlan normalize(TestSuitePlan document) {
            return WorkflowRules.normalize(document);
        }

        @Override
        protected Integer basedOn(UUID project) {
            return workflow.approvedAnalysis(project).version();
        }
    }
}
