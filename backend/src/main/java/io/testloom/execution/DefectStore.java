package io.testloom.execution;

import io.testloom.common.NotFoundException;
import io.testloom.common.Sequences;
import io.testloom.core.model.DefectSeverity;
import io.testloom.core.model.DefectStatus;
import io.testloom.core.model.Priority;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Defect reports with the content ISTQB CTFL v4.0 section 5.5 lists. */
@Repository
public class DefectStore {

    public record Defect(UUID id, String code, String title, String description, String testCaseCode, DefectSeverity severity, Priority priority,
                         DefectStatus status, String steps, String expected, String actual, String build, String environment,
                         Instant createdAt, Instant updatedAt) {
    }

    private final JdbcClient db;

    public DefectStore(JdbcClient db) {
        this.db = db;
    }

    public List<Defect> list(UUID project) {
        return db.sql("SELECT * FROM defect WHERE project_id = ? ORDER BY seq").param(project).query(this::row).list();
    }

    public Defect owned(UUID id, UUID owner) {
        return db.sql("SELECT d.* FROM defect d JOIN project p ON p.id = d.project_id WHERE d.id = ? AND p.owner_id = ?").params(id, owner)
            .query(this::row).optional().orElseThrow(() -> new NotFoundException("This defect does not exist or is not yours."));
    }

    /** Saves a new defect and gives it the next DEF code of the project. */
    public Defect insert(UUID project, Defect d) {
        int seq = Sequences.next(db, "defect", project);
        Defect saved = new Defect(d.id(), "DEF-%03d".formatted(seq), d.title(), d.description(), d.testCaseCode(), d.severity(), d.priority(),
            d.status(), d.steps(), d.expected(), d.actual(), d.build(), d.environment(), d.createdAt(), d.updatedAt());
        db.sql("""
            INSERT INTO defect (id, project_id, seq, code, title, description, test_case_code, severity, priority, status, steps, expected, actual,
              build, environment, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(saved.id(), project, seq, saved.code(), saved.title(), saved.description(), saved.testCaseCode(), saved.severity().name(),
                saved.priority().name(), saved.status().name(), saved.steps(), saved.expected(), saved.actual(), saved.build(), saved.environment(),
                Timestamp.from(saved.createdAt()), Timestamp.from(saved.updatedAt()))
            .update();
        return saved;
    }

    public void update(Defect d) {
        db.sql("""
            UPDATE defect SET title = ?, description = ?, severity = ?, priority = ?, status = ?, steps = ?, expected = ?, actual = ?,
              build = ?, environment = ?, updated_at = ? WHERE id = ?""")
            .params(d.title(), d.description(), d.severity().name(), d.priority().name(), d.status().name(), d.steps(), d.expected(), d.actual(),
                d.build(), d.environment(), Timestamp.from(d.updatedAt()), d.id())
            .update();
    }

    private Defect row(ResultSet rs, int n) throws SQLException {
        return new Defect(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"), rs.getString("description"),
            rs.getString("test_case_code"), DefectSeverity.valueOf(rs.getString("severity")), Priority.valueOf(rs.getString("priority")),
            DefectStatus.valueOf(rs.getString("status")), rs.getString("steps"), rs.getString("expected"), rs.getString("actual"),
            rs.getString("build"), rs.getString("environment"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }
}
