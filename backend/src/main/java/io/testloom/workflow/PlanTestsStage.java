package io.testloom.workflow;

import io.testloom.config.TestLoomProperties;
import io.testloom.pipeline.Stage;
import io.testloom.pipeline.StageName;
import io.testloom.pipeline.StructuredCaller;
import io.testloom.workflow.BusinessAnalysis.Feature;
import io.testloom.workflow.BusinessAnalysis.Module;
import io.testloom.workflow.TestSuitePlan.Suite;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The test manager: writes the plan header, then module by module its suites and cases, on the approved analysis. */
@Component
public class PlanTestsStage implements Stage {

    public record SuitesReply(List<Suite> suites) {
    }

    private final WorkflowStore store;
    private final WorkflowService workflow;
    private final TransactionTemplate tx;
    private final int maxTokens;

    public PlanTestsStage(WorkflowStore store, WorkflowService workflow, TransactionTemplate tx, TestLoomProperties p) {
        this.store = store;
        this.workflow = workflow;
        this.tx = tx;
        this.maxTokens = p.llm().maxOutputTokens();
    }

    @Override
    public StageName name() {
        return StageName.PLAN_TESTS;
    }

    @Override
    public void check(UUID projectId) {
        workflow.approvedAnalysis(projectId);
    }

    @Override
    public String run(Context ctx) {
        var doc = workflow.approvedAnalysis(ctx.projectId());
        BusinessAnalysis analysis = workflow.analysis(doc);
        String analysisJson = workflow.write(analysis);
        ctx.progress().accept("Writing the plan's scope and approach");
        WorkflowRules.PlanHeader header = StructuredCaller.call(ctx.llm(), WorkflowPrompts.PLAN_HEADER,
            "Approved business analysis:\n" + analysisJson, maxTokens, WorkflowRules.PlanHeader.class, WorkflowRules::validate);
        List<Suite> suites = new ArrayList<>();
        for (int i = 0; i < analysis.modules().size(); i++) {
            Module module = analysis.modules().get(i);
            ctx.progress().accept("Writing suites for " + module.name() + " (" + (i + 1) + " of " + analysis.modules().size() + ")");
            for (List<Feature> features : WorkflowRules.batches(module.features())) {
                String user = "Approved business analysis, for context:\n" + analysisJson + "\n\nWrite the suites for module " + module.id()
                    + " (" + module.name() + "):\n" + workflow.write(new Module(module.id(), module.name(), module.description(), features));
                SuitesReply reply = StructuredCaller.call(ctx.llm(), WorkflowPrompts.PLAN_SUITES, user, maxTokens, SuitesReply.class,
                    r -> WorkflowRules.validateSuites(r.suites(), analysis, features));
                suites.addAll(reply.suites());
            }
        }
        TestSuitePlan plan = WorkflowRules.normalize(new TestSuitePlan(header.objective(), header.scope(), header.approach(),
            header.entryCriteria(), header.exitCriteria(), suites));
        tx.executeWithoutResult(s -> {
            store.save(ctx.projectId(), WorkflowStage.TEST_PLAN, workflow.write(plan), doc.version());
            store.clearComments(ctx.projectId(), WorkflowStage.TEST_PLAN);
        });
        long edge = plan.cases().stream().filter(c -> c.type() == TestSuitePlan.CaseType.EDGE).count();
        return plan.suites().size() + " suites and " + plan.cases().size() + " test cases, " + edge + " of them edge cases";
    }
}
