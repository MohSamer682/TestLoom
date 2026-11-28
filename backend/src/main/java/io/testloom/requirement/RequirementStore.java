package io.testloom.requirement;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.testloom.common.NotFoundException;
import io.testloom.core.model.FindingCategory;
import io.testloom.core.model.Priority;
import io.testloom.core.model.QualityCharacteristic;
import io.testloom.core.model.RequirementType;
import io.testloom.core.model.ReviewStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RequirementStore {

    public record Requirement(UUID id, String code, String title, String statement, RequirementType type,
                              QualityCharacteristic qualityCharacteristic, String feature, Priority likelihood, Priority impact,
                              Priority priority, String priorityRationale, String sourceRef, List<String> acceptanceCriteria, ReviewStatus status) {
    }

    public record Finding(UUID id, String requirementCode, FindingCategory category, Priority severity, String description, String suggestion, boolean resolved) {
    }

    private final JdbcClient db;
    private final ObjectMapper json;

    public RequirementStore(JdbcClient db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public List<Requirement> list(UUID project) {
        return db.sql("SELECT * FROM requirement WHERE project_id = ? ORDER BY seq").param(project).query(this::row).list();
    }

    public Requirement owned(UUID id, UUID owner) {
        return db.sql("SELECT r.* FROM requirement r JOIN project p ON p.id = r.project_id WHERE r.id = ? AND p.owner_id = ?").params(id, owner)
            .query(this::row).optional().orElseThrow(() -> new NotFoundException("This requirement does not exist or is not yours."));
    }

    public UUID projectOf(UUID requirement) {
        return db.sql("SELECT project_id FROM requirement WHERE id = ?").param(requirement).query(UUID.class).single();
    }

    public int nextSeq(UUID project) {
        return db.sql("SELECT COALESCE(MAX(seq), 0) + 1 FROM requirement WHERE project_id = ?").param(project).query(Integer.class).single();
    }

    public void insert(UUID project, int seq, Requirement r) {
        db.sql("""
            INSERT INTO requirement (id, project_id, seq, code, title, statement, type, quality_characteristic, feature, likelihood, impact,
              priority, priority_rationale, source_ref, acceptance_criteria, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(r.id(), project, seq, r.code(), r.title(), r.statement(), r.type().name(),
                r.qualityCharacteristic() == null ? null : r.qualityCharacteristic().name(), r.feature(), r.likelihood().name(), r.impact().name(),
                r.priority().name(), r.priorityRationale(), r.sourceRef(), write(r.acceptanceCriteria()), r.status().name())
            .update();
    }

    public void update(Requirement r) {
        db.sql("""
            UPDATE requirement SET title = ?, statement = ?, type = ?, quality_characteristic = ?, feature = ?, likelihood = ?, impact = ?,
              priority = ?, priority_rationale = ?, acceptance_criteria = ?, status = ? WHERE id = ?""")
            .params(r.title(), r.statement(), r.type().name(), r.qualityCharacteristic() == null ? null : r.qualityCharacteristic().name(),
                r.feature(), r.likelihood().name(), r.impact().name(), r.priority().name(), r.priorityRationale(), write(r.acceptanceCriteria()),
                r.status().name(), r.id())
            .update();
    }

    public void approveAll(UUID project) {
        db.sql("UPDATE requirement SET status = 'APPROVED' WHERE project_id = ? AND status = 'NEEDS_REVIEW'").param(project).update();
    }

    public List<Finding> findings(UUID project) {
        return db.sql("SELECT * FROM finding WHERE project_id = ? ORDER BY CASE severity WHEN 'HIGH' THEN 0 WHEN 'MEDIUM' THEN 1 ELSE 2 END, requirement_code")
            .param(project).query((rs, n) -> new Finding(rs.getObject("id", UUID.class), rs.getString("requirement_code"),
                FindingCategory.valueOf(rs.getString("category")), Priority.valueOf(rs.getString("severity")), rs.getString("description"), rs.getString("suggestion"), rs.getBoolean("resolved")))
            .list();
    }

    public void resolveFinding(UUID id, UUID owner, boolean resolved) {
        int n = db.sql("UPDATE finding SET resolved = ? WHERE id = ? AND project_id IN (SELECT id FROM project WHERE owner_id = ?)")
            .params(resolved, id, owner).update();
        if (n == 0) {
            throw new NotFoundException("This finding does not exist or is not yours.");
        }
    }

    public void insertFinding(UUID project, Finding f) {
        db.sql("INSERT INTO finding (id, project_id, requirement_code, category, severity, description, suggestion) VALUES (?, ?, ?, ?, ?, ?, ?)")
            .params(f.id(), project, f.requirementCode(), f.category().name(), f.severity().name(), f.description(), f.suggestion()).update();
    }

    /** Clears everything derived from the documents, for a fresh analysis. */
    public void clearAnalysis(UUID project) {
        for (String table : List.of("automation_bundle", "test_case", "test_suite", "coverage_item", "test_condition", "finding", "requirement")) {
            db.sql("DELETE FROM " + table + " WHERE project_id = ?").param(project).update();
        }
    }

    private Requirement row(ResultSet rs, int n) throws SQLException {
        String qc = rs.getString("quality_characteristic");
        return new Requirement(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"), rs.getString("statement"),
            RequirementType.valueOf(rs.getString("type")), qc == null ? null : QualityCharacteristic.valueOf(qc), rs.getString("feature"),
            Priority.valueOf(rs.getString("likelihood")), Priority.valueOf(rs.getString("impact")), Priority.valueOf(rs.getString("priority")),
            rs.getString("priority_rationale"), rs.getString("source_ref"), read(rs.getString("acceptance_criteria")), ReviewStatus.valueOf(rs.getString("status")));
    }

    private String write(List<String> list) {
        try {
            return json.writeValueAsString(list == null ? List.of() : list);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> read(String s) {
        try {
            return json.readValue(s, new TypeReference<>() { });
        } catch (Exception e) {
            return List.of();
        }
    }
}
