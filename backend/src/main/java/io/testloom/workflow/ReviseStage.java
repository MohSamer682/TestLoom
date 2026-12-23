package io.testloom.workflow;

import static io.testloom.core.text.Text.clean;
import static io.testloom.core.text.Text.missing;

import io.testloom.common.BadRequestException;
import io.testloom.config.TestLoomProperties;
import io.testloom.pipeline.Stage;
import io.testloom.pipeline.StageName;
import io.testloom.pipeline.StructuredCaller;
import io.testloom.workflow.BusinessAnalysis.Feature;
import io.testloom.workflow.TestSuitePlan.Suite;
import io.testloom.workflow.WorkflowStore.Comment;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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

    /** The model's reply: the whole revised document and what it did for each comment. */
    protected interface Reply<T> {

        T document();

        List<Resolution> resolutions();
    }

    /**
     * What a revision works on, read once per run: the draft in parts that each fit one reply, how to put the parts
     * back together, the text the prompt opens with, the analysis version it builds on, and whether it may be revised
     * with no comment.
     */
    protected record Draft<T>(List<Part<T>> parts, Function<List<T>, T> merge, String context, Integer basedOn, boolean revisableWithoutComments) {
    }

    /** One part of a draft: the ids of the items in it, a line telling the model which part it is, and the rules its revision must pass. */
    protected record Part<T>(T document, Set<String> ids, String note, Function<T, List<String>> rules) {
    }

    protected final WorkflowService workflow;
    private final WorkflowStore store;
    private final TransactionTemplate tx;
    private final int maxTokens;
    private final WorkflowStage stage;
    private final String prompt;
    private final String what;
    private final Class<? extends Reply<T>> replyType;

    protected ReviseStage(WorkflowStage stage, String prompt, String what, Class<? extends Reply<T>> replyType,
                          WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
        this.stage = stage;
        this.prompt = prompt;
        this.what = what;
        this.replyType = replyType;
        this.store = store;
        this.workflow = workflow;
        this.tx = tx;
        this.maxTokens = p.llm().maxOutputTokens();
    }

    /** Reads the draft, refusing with a message for the tester when it cannot be revised yet. */
    protected abstract Draft<T> load(UUID project);

    protected abstract T normalize(T document);

    @Override
    public void check(UUID projectId) {
        ready(projectId, load(projectId));
    }

    private List<Comment> ready(UUID project, Draft<T> draft) {
        List<Comment> open = store.open(project, stage);
        if (open.isEmpty() && !draft.revisableWithoutComments()) {
            throw new BadRequestException("Add a comment saying what should change first.");
        }
        return open;
    }

    @Override
    public String run(Context ctx) {
        Draft<T> draft = load(ctx.projectId());
        Map<String, Comment> keyed = new LinkedHashMap<>();
        for (Comment c : ready(ctx.projectId(), draft)) {
            keyed.put("C" + (keyed.size() + 1), c);
        }
        String applying = "Applying " + (keyed.isEmpty() ? "the analysis changes" : keyed.size() == 1 ? "1 comment" : keyed.size() + " comments");
        List<T> revised = new ArrayList<>();
        Map<String, Set<String>> changes = new LinkedHashMap<>();
        int total = draft.parts().size();
        for (int i = 0; i < total; i++) {
            Part<T> part = draft.parts().get(i);
            Map<String, Comment> here = new LinkedHashMap<>(keyed);
            here.values().removeIf(c -> c.targetId() != null && !part.ids().contains(c.targetId()));
            if (here.isEmpty() && !draft.revisableWithoutComments()) {
                revised.add(part.document());
                continue;
            }
            ctx.progress().accept(applying + (total == 1 ? "" : " (part " + (i + 1) + " of " + total + ")"));
            Reply<T> revision = ask(ctx, replyType, prompt(draft, part, here), part, here.keySet());
            revised.add(revision.document());
            revision.resolutions().forEach(r -> changes.computeIfAbsent(r.comment().trim(), k -> new LinkedHashSet<>()).add(clean(r.change())));
        }
        T document = normalize(draft.merge().apply(revised));
        tx.executeWithoutResult(s -> {
            int version = store.save(ctx.projectId(), stage, workflow.write(document), draft.basedOn());
            keyed.forEach((key, c) -> store.markApplied(c.id(),
                String.join(" ", changes.getOrDefault(key, Set.of("The item this comment was about is no longer in the draft."))), version));
        });
        return keyed.isEmpty() ? "Updated to match the analysis" : "Applied " + (keyed.size() == 1 ? "1 comment" : keyed.size() + " comments");
    }

    private String prompt(Draft<T> draft, Part<T> part, Map<String, Comment> comments) {
        StringBuilder user = new StringBuilder(draft.context()).append(part.note());
        user.append("Current draft:\n").append(workflow.write(part.document())).append("\n\n");
        if (comments.isEmpty()) {
            user.append("There are no comments. Update the draft so that it matches the analysis above, and reply with an empty resolutions list.\n");
        } else {
            user.append("Comments to apply:\n");
            comments.forEach((key, c) -> user.append("- ").append(key).append(" on ")
                .append(c.targetId() == null ? "the whole draft" : c.targetId()).append(": ").append(c.body()).append('\n'));
        }
        return user.toString();
    }

    /** The revised document is checked like a first draft, and every comment needs its resolution. */
    private <R extends Reply<T>> R ask(Context ctx, Class<R> type, String user, Part<T> part, Set<String> keys) {
        return StructuredCaller.call(ctx.llm(), prompt, user, maxTokens, type, reply -> {
            if (reply.document() == null) {
                return List.of("\"document\" must hold the complete revised " + what + ".");
            }
            List<String> errors = new ArrayList<>(part.rules().apply(reply.document()));
            errors.addAll(resolutionErrors(reply.resolutions(), keys));
            return errors;
        });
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
            } else if (missing(r.change())) {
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

        public record Reply(BusinessAnalysis document, List<Resolution> resolutions) implements ReviseStage.Reply<BusinessAnalysis> {
        }

        public Analysis(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
            super(WorkflowStage.ANALYSIS, WorkflowPrompts.REVISE_ANALYSIS, "analysis", Reply.class, store, workflow, tx, p);
        }

        @Override
        public StageName name() {
            return StageName.REVISE_ANALYSIS;
        }

        @Override
        protected Draft<BusinessAnalysis> load(UUID project) {
            BusinessAnalysis current = workflow.analysis(workflow.requireDraft(project, WorkflowStage.ANALYSIS));
            return new Draft<>(List.of(new Part<>(current, WorkflowRules.ids(current), "", WorkflowRules::validate)), parts -> parts.get(0), "", null, false);
        }

        @Override
        protected BusinessAnalysis normalize(BusinessAnalysis document) {
            return WorkflowRules.normalize(document);
        }
    }

    @Component
    public static class Plan extends ReviseStage<TestSuitePlan> {

        public record Reply(TestSuitePlan document, List<Resolution> resolutions) implements ReviseStage.Reply<TestSuitePlan> {
        }

        public Plan(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
            super(WorkflowStage.TEST_PLAN, WorkflowPrompts.REVISE_PLAN, "plan with its suites", Reply.class, store, workflow, tx, p);
        }

        @Override
        public StageName name() {
            return StageName.REVISE_TEST_PLAN;
        }

        /** A plan drafted on an older analysis can be brought up to date without a comment. */
        @Override
        protected Draft<TestSuitePlan> load(UUID project) {
            WorkflowStore.Doc analysisDoc = workflow.approvedAnalysis(project);
            WorkflowStore.Doc planDoc = workflow.requireDraft(project, WorkflowStage.TEST_PLAN);
            boolean stale = WorkflowService.stale(planDoc, analysisDoc);
            BusinessAnalysis analysis = workflow.analysis(analysisDoc);
            String note = stale ? " It changed after this plan was drafted: bring the plan in line with it." : "";
            String context = "Approved business analysis (the plan must cover it)." + note + "\n" + workflow.write(analysis) + "\n\n";
            return new Draft<>(parts(workflow.plan(planDoc), analysis), Plan::merge, context, analysisDoc.version(), stale);
        }

        /** The plan cut by features; each part carries the header, so the model sees what the plan aims for. */
        private static List<Part<TestSuitePlan>> parts(TestSuitePlan plan, BusinessAnalysis analysis) {
            List<List<Feature>> batches = WorkflowRules.batches(analysis.features());
            List<Part<TestSuitePlan>> parts = new ArrayList<>();
            Set<String> known = new HashSet<>();
            analysis.features().forEach(f -> known.add(f.id()));
            for (int i = 0; i < batches.size(); i++) {
                List<Feature> scope = batches.get(i);
                Set<String> features = new LinkedHashSet<>();
                scope.forEach(f -> features.add(f.id()));
                // Suites of features the analysis dropped go with the first part, where the model removes them.
                boolean first = i == 0;
                TestSuitePlan document = withSuites(plan, plan.suites().stream()
                    .filter(s -> features.contains(s.featureId()) || first && !known.contains(s.featureId())).toList());
                String note = batches.size() == 1 ? "" : "The draft below is part " + (i + 1) + " of " + batches.size()
                    + " of the plan: the suites of features " + String.join(", ", features) + ". Reply with this part only"
                    + (first ? ".\n\n" : ", and leave the header as it is.\n\n");
                parts.add(new Part<>(document, WorkflowRules.ids(document), note, reply -> reply.suites() == null
                    ? List.of("\"document\" must hold the complete revised plan with its suites.")
                    : WorkflowRules.validate(reply, analysis, scope)));
            }
            return parts;
        }

        private static TestSuitePlan withSuites(TestSuitePlan header, List<Suite> suites) {
            return new TestSuitePlan(header.objective(), header.scope(), header.approach(), header.entryCriteria(), header.exitCriteria(), suites);
        }

        private static TestSuitePlan merge(List<TestSuitePlan> parts) {
            return withSuites(parts.get(0), parts.stream().flatMap(p -> p.suites().stream()).toList());
        }

        @Override
        protected TestSuitePlan normalize(TestSuitePlan document) {
            return WorkflowRules.normalize(document);
        }
    }
}
