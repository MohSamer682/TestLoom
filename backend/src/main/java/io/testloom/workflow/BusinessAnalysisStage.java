package io.testloom.workflow;

import io.testloom.config.TestLoomProperties;
import io.testloom.core.text.Chunker;
import io.testloom.ingest.DocumentStore;
import io.testloom.pipeline.Stage;
import io.testloom.pipeline.StageException;
import io.testloom.pipeline.StageName;
import io.testloom.pipeline.StructuredCaller;
import io.testloom.project.ProjectStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The business analyst: reads the documents part by part, growing one analysis of modules, features and
 * functionalities, and saves it as a new draft for the tester to review.
 */
@Component
public class BusinessAnalysisStage implements Stage {

    private final DocumentStore documents;
    private final ProjectStore projects;
    private final WorkflowStore store;
    private final WorkflowService workflow;
    private final TransactionTemplate tx;
    private final int chunkChars;
    private final int maxTokens;

    public BusinessAnalysisStage(DocumentStore documents, ProjectStore projects, WorkflowStore store, WorkflowService workflow,
                                 TransactionTemplate tx, TestLoomProperties p) {
        this.documents = documents;
        this.projects = projects;
        this.store = store;
        this.workflow = workflow;
        this.tx = tx;
        this.chunkChars = p.llm().chunkChars();
        this.maxTokens = p.llm().maxOutputTokens();
    }

    @Override
    public StageName name() {
        return StageName.BUSINESS_ANALYSIS;
    }

    @Override
    public void check(UUID projectId) {
        if (documents.texts(projectId).isEmpty()) {
            throw new io.testloom.common.BadRequestException("Add at least one requirements document first.");
        }
    }

    @Override
    public String run(Context ctx) {
        var project = projects.getUnscoped(ctx.projectId());
        List<String[]> parts = new ArrayList<>();
        for (var d : documents.texts(ctx.projectId())) {
            for (String text : Chunker.split(d.content(), chunkChars)) {
                parts.add(new String[] {d.filename() + " (" + d.kind() + ")", text});
            }
        }
        if (parts.isEmpty()) {
            throw new StageException("Add at least one requirements document first.");
        }
        BusinessAnalysis analysis = null;
        for (int i = 0; i < parts.size(); i++) {
            ctx.progress().accept("Reading part " + (i + 1) + " of " + parts.size());
            StringBuilder user = new StringBuilder("Project: " + project.name() + "\n" + project.description() + "\n\n");
            if (analysis != null) {
                user.append("Analysis of the earlier parts (extend it with this part and reply with the complete analysis):\n")
                    .append(workflow.write(analysis)).append("\n\n");
            }
            user.append("Document: ").append(parts.get(i)[0]).append(" — part ").append(i + 1).append(" of ").append(parts.size())
                .append("\n\n<<<\n").append(parts.get(i)[1]).append("\n>>>");
            analysis = WorkflowRules.normalize(StructuredCaller.call(ctx.llm(), WorkflowPrompts.BUSINESS_ANALYSIS, user.toString(), maxTokens,
                BusinessAnalysis.class, WorkflowRules::validate));
        }
        BusinessAnalysis result = analysis;
        tx.executeWithoutResult(s -> {
            store.save(ctx.projectId(), WorkflowStage.ANALYSIS, workflow.write(result), null);
            store.clearComments(ctx.projectId(), WorkflowStage.ANALYSIS);
        });
        return result.modules().size() + " modules, " + result.features().size() + " features and "
            + result.functionalities().size() + " functionalities";
    }
}
