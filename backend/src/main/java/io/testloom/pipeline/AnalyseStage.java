package io.testloom.pipeline;

import io.testloom.config.TestLoomProperties;
import io.testloom.core.model.FindingCategory;
import io.testloom.core.model.Priority;
import io.testloom.core.model.QualityCharacteristic;
import io.testloom.core.model.RequirementType;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.risk.RiskLevel;
import io.testloom.core.text.Chunker;
import io.testloom.ingest.DocumentStore;
import io.testloom.project.ProjectStore;
import io.testloom.requirement.RequirementStore;
import io.testloom.requirement.RequirementStore.Finding;
import io.testloom.requirement.RequirementStore.Requirement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Test analysis and review of the test basis: requirements with risk, plus defects found in the documents. */
@Component
public class AnalyseStage implements Stage {

    public record Reply(List<Req> requirements, List<Find> findings) {
    }

    public record Req(String ref, String title, String statement, RequirementType type, QualityCharacteristic qualityCharacteristic, String feature,
                      Priority likelihood, Priority impact, String priorityRationale, String sourceRef, List<String> acceptanceCriteria) {
    }

    public record Find(String requirementRef, FindingCategory category, Priority severity, String description, String suggestion) {
    }

    private final DocumentStore documents;
    private final ProjectStore projects;
    private final RequirementStore requirements;
    private final TransactionTemplate tx;
    private final int chunkChars;
    private final int maxTokens;

    public AnalyseStage(DocumentStore documents, ProjectStore projects, RequirementStore requirements, TransactionTemplate tx, TestLoomProperties p) {
        this.documents = documents;
        this.projects = projects;
        this.requirements = requirements;
        this.tx = tx;
        this.chunkChars = p.llm() == null || p.llm().chunkChars() <= 0 ? 24000 : p.llm().chunkChars();
        this.maxTokens = p.llm() == null || p.llm().maxOutputTokens() <= 0 ? 8000 : p.llm().maxOutputTokens();
    }

    @Override
    public StageName name() {
        return StageName.ANALYSE;
    }

    @Override
    public String run(Context ctx) {
        List<DocumentStore.DocumentText> docs = documents.texts(ctx.projectId());
        if (docs.isEmpty()) {
            throw new StageException("Add at least one document before analysing.");
        }
        var project = projects.getUnscoped(ctx.projectId());
        List<String[]> chunks = new ArrayList<>();
        for (var d : docs) {
            for (String c : Chunker.split(d.content(), chunkChars)) {
                chunks.add(new String[] {d.filename() + " (" + d.kind() + ")", c});
            }
        }
        List<Reply> replies = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            ctx.progress().accept("Reading part " + (i + 1) + " of " + chunks.size());
            String user = "Project: " + project.name() + "\n" + project.description() + "\n\nDocument: " + chunks.get(i)[0]
                + " — part " + (i + 1) + " of " + chunks.size() + "\n\n<<<\n" + chunks.get(i)[1] + "\n>>>";
            replies.add(StructuredCaller.call(ctx.llm(), Prompts.ANALYSE, user, maxTokens, Reply.class, AnalyseStage::validate));
        }
        int total = replies.stream().mapToInt(r -> r.requirements().size()).sum();
        if (total == 0) {
            throw new StageException("No testable requirements were found in the documents.");
        }
        int[] counts = new int[2];
        tx.executeWithoutResult(s -> {
            if (ctx.replace()) {
                requirements.clearAnalysis(ctx.projectId());
            }
            int seq = requirements.nextSeq(ctx.projectId());
            for (Reply reply : replies) {
                Map<String, String> codes = new HashMap<>();
                for (Req r : reply.requirements()) {
                    String code = "REQ-%03d".formatted(seq);
                    codes.put(r.ref(), code);
                    requirements.insert(ctx.projectId(), seq++, new Requirement(UUID.randomUUID(), code, r.title().trim(), r.statement().trim(), r.type(),
                        r.type() == RequirementType.NON_FUNCTIONAL ? r.qualityCharacteristic() : null, r.feature().trim(), r.likelihood(), r.impact(),
                        RiskLevel.of(r.likelihood(), r.impact()), blank(r.priorityRationale()), r.sourceRef().trim(),
                        r.acceptanceCriteria() == null ? List.of() : r.acceptanceCriteria(), ReviewStatus.NEEDS_REVIEW));
                    counts[0]++;
                }
                for (Find f : reply.findings()) {
                    requirements.insertFinding(ctx.projectId(), new Finding(UUID.randomUUID(), f.requirementRef() == null ? null : codes.get(f.requirementRef()),
                        f.category(), f.severity(), f.description().trim(), blank(f.suggestion()), false));
                    counts[1]++;
                }
            }
        });
        return counts[0] + " requirements and " + counts[1] + " review findings";
    }

    static List<String> validate(Reply reply) {
        List<String> errors = new ArrayList<>();
        if (reply.requirements() == null || reply.findings() == null) {
            errors.add("Both \"requirements\" and \"findings\" arrays are required (use [] when empty).");
            return errors;
        }
        Set<String> refs = new HashSet<>();
        for (int i = 0; i < reply.requirements().size(); i++) {
            Req r = reply.requirements().get(i);
            String at = "requirements[" + i + "]";
            if (r.ref() == null || r.ref().isBlank() || !refs.add(r.ref())) {
                errors.add(at + ".ref must be a unique id such as R" + (i + 1) + ".");
            }
            if (missing(r.title()) || r.title().length() > 200) {
                errors.add(at + ".title is required and at most 200 characters.");
            }
            if (missing(r.statement())) {
                errors.add(at + ".statement is required.");
            }
            if (r.type() == null) {
                errors.add(at + ".type must be FUNCTIONAL, NON_FUNCTIONAL or BUSINESS_RULE.");
            } else if (r.type() == RequirementType.NON_FUNCTIONAL && r.qualityCharacteristic() == null) {
                errors.add(at + " is NON_FUNCTIONAL, so qualityCharacteristic must be an ISO 25010 characteristic.");
            }
            if (missing(r.feature()) || r.feature().length() > 120) {
                errors.add(at + ".feature is required and at most 120 characters.");
            }
            if (r.likelihood() == null || r.impact() == null) {
                errors.add(at + " needs likelihood and impact, each HIGH, MEDIUM or LOW.");
            }
            if (missing(r.sourceRef()) || r.sourceRef().length() > 200) {
                errors.add(at + ".sourceRef is required and at most 200 characters.");
            }
        }
        for (int i = 0; i < reply.findings().size(); i++) {
            Find f = reply.findings().get(i);
            String at = "findings[" + i + "]";
            if (f.category() == null || f.severity() == null || missing(f.description())) {
                errors.add(at + " needs category, severity and description.");
            }
            if (f.requirementRef() != null && !refs.contains(f.requirementRef())) {
                errors.add(at + ".requirementRef " + f.requirementRef() + " is not the ref of a requirement in this reply.");
            }
        }
        return errors;
    }

    private static boolean missing(String s) {
        return s == null || s.isBlank();
    }

    private static String blank(String s) {
        return s == null ? "" : s.trim();
    }
}
