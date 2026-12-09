package io.testloom.project;

import io.testloom.common.NotFoundException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ProjectStore {

    public record Counts(int documents, int requirements, int testCases) {
    }

    public record ProjectView(UUID id, String name, String description, String sutNotes, Instant createdAt, Counts counts) {
    }

    private static final String SELECT = """
        SELECT p.id, p.name, p.description, p.sut_notes, p.created_at,
          (SELECT COUNT(*) FROM source_document d WHERE d.project_id = p.id) AS documents,
          (SELECT COUNT(*) FROM requirement r WHERE r.project_id = p.id) AS requirements,
          (SELECT COUNT(*) FROM test_case t WHERE t.project_id = p.id) AS test_cases
        FROM project p WHERE p.owner_id = :owner
        """;

    private final JdbcClient db;

    public ProjectStore(JdbcClient db) {
        this.db = db;
    }

    public List<ProjectView> list(UUID owner) {
        return db.sql(SELECT + " ORDER BY p.created_at DESC").param("owner", owner).query(this::row).list();
    }

    public ProjectView get(UUID id, UUID owner) {
        return db.sql(SELECT + " AND p.id = :id").param("owner", owner).param("id", id).query(this::row).optional()
            .orElseThrow(ProjectStore::missing);
    }

    /** For callers that already checked ownership (a controller, or a run when it started). */
    public ProjectView getUnscoped(UUID id) {
        UUID owner = db.sql("SELECT owner_id FROM project WHERE id = ?").param(id).query(UUID.class).single();
        return get(id, owner);
    }

    /** Every project-scoped endpoint calls this first, so another user's data reads as "not found". */
    public void requireOwned(UUID id, UUID owner) {
        boolean mine = db.sql("SELECT COUNT(*) FROM project WHERE id = ? AND owner_id = ?").params(id, owner).query(Integer.class).single() > 0;
        if (!mine) {
            throw missing();
        }
    }

    public ProjectView create(UUID owner, String name, String description, String sutNotes) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO project (id, owner_id, name, description, sut_notes, created_at) VALUES (?, ?, ?, ?, ?, ?)")
            .params(id, owner, name, description, sutNotes, Timestamp.from(Instant.now())).update();
        return get(id, owner);
    }

    public void delete(UUID id, UUID owner) {
        if (db.sql("DELETE FROM project WHERE id = ? AND owner_id = ?").params(id, owner).update() == 0) {
            throw missing();
        }
    }

    private ProjectView row(ResultSet rs, int n) throws SQLException {
        return new ProjectView(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("description"), rs.getString("sut_notes"),
            rs.getTimestamp("created_at").toInstant(), new Counts(rs.getInt("documents"), rs.getInt("requirements"), rs.getInt("test_cases")));
    }

    static NotFoundException missing() {
        return new NotFoundException("This project does not exist or is not yours.");
    }
}
