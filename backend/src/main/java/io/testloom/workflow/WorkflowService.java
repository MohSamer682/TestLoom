package io.testloom.workflow;

import static io.testloom.core.text.Text.missing;

import com.fasterxml.jackson.core.type.TypeReference;
import io.testloom.common.BadRequestException;
import io.testloom.common.ConflictException;
import io.testloom.common.JsonColumns;
import io.testloom.common.NotFoundException;
import io.testloom.workflow.WorkflowStore.Comment;
import io.testloom.workflow.WorkflowStore.Doc;
import io.testloom.workflow.WorkflowStore.Status;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The approval gates of the analyst flow: the analysis is approved before a test plan is built on it, and a
 * draft with open comments cannot be approved until the model has applied them or they are withdrawn.
 */
@Service
public class WorkflowService {

    public record StageView(WorkflowStage stage, int version, Status status, Object content, Integer basedOn, boolean stale,
                            Instant updatedAt, Instant approvedAt, List<Comment> comments, WorkflowRules.Coverage coverage) {
    }

    public record WorkflowView(StageView analysis, StageView testPlan) {
    }

    private final WorkflowStore store;
    private final JsonColumns json;

    public WorkflowService(WorkflowStore store, JsonColumns json) {
        this.store = store;
        this.json = json;
    }

    public WorkflowView view(UUID project) {
        Optional<Doc> analysisDoc = store.find(project, WorkflowStage.ANALYSIS);
        Optional<Doc> planDoc = store.find(project, WorkflowStage.TEST_PLAN);
        BusinessAnalysis analysis = analysisDoc.map(this::analysis).orElse(null);
        StageView a = analysisDoc.map(d -> new StageView(d.stage(), d.version(), d.status(), analysis, null, false, d.updatedAt(), d.approvedAt(),
            store.comments(project, WorkflowStage.ANALYSIS), null)).orElse(null);
        StageView p = planDoc.map(d -> {
            TestSuitePlan plan = plan(d);
            return new StageView(d.stage(), d.version(), d.status(), plan, d.basedOn(), stale(d, analysisDoc), d.updatedAt(), d.approvedAt(),
                store.comments(project, WorkflowStage.TEST_PLAN), analysis == null ? null : WorkflowRules.coverage(plan, analysis));
        }).orElse(null);
        return new WorkflowView(a, p);
    }

    public Comment comment(UUID project, WorkflowStage stage, String targetId, String body) {
        Doc doc = store.find(project, stage).orElseThrow(() -> new BadRequestException("There is no draft to comment on yet."));
        if (missing(body)) {
            throw new BadRequestException("Write what should change.");
        }
        if (body.length() > 4000) {
            throw new BadRequestException("Keep a comment under 4000 characters.");
        }
        String target = missing(targetId) ? null : targetId.trim();
        Set<String> ids = stage == WorkflowStage.ANALYSIS ? WorkflowRules.ids(analysis(doc)) : WorkflowRules.ids(plan(doc));
        if (target != null && !ids.contains(target)) {
            throw new BadRequestException(target + " is not an item of this draft.");
        }
        return store.addComment(project, stage, target, body.trim());
    }

    public void deleteComment(UUID project, UUID comment) {
        if (!store.deleteOpen(project, comment)) {
            throw new NotFoundException("This comment does not exist or was already applied.");
        }
    }

    public void approve(UUID project, WorkflowStage stage) {
        Doc doc = store.find(project, stage).orElseThrow(() -> new BadRequestException("There is no draft to approve yet."));
        int open = store.open(project, stage).size();
        if (open > 0) {
            throw new ConflictException("Apply or withdraw the " + (open == 1 ? "open comment" : open + " open comments") + " before approving.");
        }
        if (stage == WorkflowStage.TEST_PLAN) {
            Optional<Doc> analysis = store.find(project, WorkflowStage.ANALYSIS);
            requireApproved(analysis);
            if (stale(doc, analysis)) {
                throw new ConflictException("The analysis changed after this plan was drafted. Update the plan to match it first.");
            }
        }
        store.approve(project, stage);
    }

    // ---- preconditions for the runs ----

    /** The analysis a test plan may be built on: it must exist and be approved. */
    public Doc approvedAnalysis(UUID project) {
        Optional<Doc> analysis = store.find(project, WorkflowStage.ANALYSIS);
        requireApproved(analysis);
        return analysis.get();
    }

    public Doc requireDraft(UUID project, WorkflowStage stage) {
        return store.find(project, stage).orElseThrow(() -> new BadRequestException(
            stage == WorkflowStage.ANALYSIS ? "Run the business analysis first." : "Draft the test plan first."));
    }

    private static void requireApproved(Optional<Doc> analysis) {
        if (analysis.isEmpty()) {
            throw new BadRequestException("Run the business analysis first.");
        }
        if (analysis.get().status() != Status.APPROVED) {
            throw new BadRequestException("Approve the business analysis before building the test plan on it.");
        }
    }

    private static boolean stale(Doc plan, Optional<Doc> analysis) {
        return analysis.map(a -> stale(plan, a)).orElse(true);
    }

    /** True when the plan was drafted on another version of the analysis than this one. */
    static boolean stale(Doc plan, Doc analysis) {
        return plan.basedOn() == null || plan.basedOn() != analysis.version();
    }

    // ---- reading and writing the documents ----

    public BusinessAnalysis analysis(Doc doc) {
        return json.read(doc.content(), new TypeReference<BusinessAnalysis>() { });
    }

    public TestSuitePlan plan(Doc doc) {
        return json.read(doc.content(), new TypeReference<TestSuitePlan>() { });
    }

    public String write(Object document) {
        return json.write(document);
    }
}
