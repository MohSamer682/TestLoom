package io.testloom.workflow;

import io.testloom.common.DbTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WorkflowStore {

    public enum Status {
        DRAFT, APPROVED
    }

    public enum CommentStatus {
        OPEN, APPLIED
    }

    public record Doc(WorkflowStage stage, int version, Status status, String content, Integer basedOn, Instant updatedAt, Instant approvedAt) {
    }

    public record Comment(UUID id, WorkflowStage stage, String targetId, String body, CommentStatus status, String resolution,
                          Integer appliedVersion, Instant createdAt) {
    }

    private final JdbcClient db;

    public WorkflowStore(JdbcClient db) {
        this.db = db;
    }

    public Optional<Doc> find(UUID project, WorkflowStage stage) {
        return db.sql("SELECT * FROM workflow_doc WHERE project_id = ? AND stage = ?").params(project, stage.name()).query(this::doc).optional();
    }

    /** Saves a new version as a draft; an approval never carries over to changed content. */
    public int save(UUID project, WorkflowStage stage, String content, Integer basedOn) {
        Timestamp now = Timestamp.from(Instant.now());
        Optional<Doc> current = find(project, stage);
        if (current.isEmpty()) {
            db.sql("INSERT INTO workflow_doc (project_id, stage, version, content, status, based_on, updated_at) VALUES (?, ?, 1, ?, 'DRAFT', ?, ?)")
                .params(project, stage.name(), content, basedOn, now).update();
            return 1;
        }
        int version = current.get().version() + 1;
        db.sql("UPDATE workflow_doc SET version = ?, content = ?, status = 'DRAFT', based_on = ?, updated_at = ?, approved_at = NULL "
                + "WHERE project_id = ? AND stage = ?")
            .params(version, content, basedOn, now, project, stage.name()).update();
        return version;
    }

    public void approve(UUID project, WorkflowStage stage) {
        db.sql("UPDATE workflow_doc SET status = 'APPROVED', approved_at = ? WHERE project_id = ? AND stage = ?")
            .params(Timestamp.from(Instant.now()), project, stage.name()).update();
    }

    public List<Comment> comments(UUID project, WorkflowStage stage) {
        return db.sql("SELECT * FROM workflow_comment WHERE project_id = ? AND stage = ? ORDER BY created_at, id")
            .params(project, stage.name()).query(this::comment).list();
    }

    public List<Comment> open(UUID project, WorkflowStage stage) {
        return db.sql("SELECT * FROM workflow_comment WHERE project_id = ? AND stage = ? AND status = 'OPEN' ORDER BY created_at, id")
            .params(project, stage.name()).query(this::comment).list();
    }

    public Comment addComment(UUID project, WorkflowStage stage, String targetId, String body) {
        UUID id = UUID.randomUUID();
        Instant now = DbTime.now();
        db.sql("INSERT INTO workflow_comment (id, project_id, stage, target_id, body, status, created_at) VALUES (?, ?, ?, ?, ?, 'OPEN', ?)")
            .params(id, project, stage.name(), targetId, body, Timestamp.from(now)).update();
        return new Comment(id, stage, targetId, body, CommentStatus.OPEN, null, null, now);
    }

    /** Only open comments can be withdrawn; applied ones are the record of what changed. */
    public boolean deleteOpen(UUID project, UUID comment) {
        return db.sql("DELETE FROM workflow_comment WHERE id = ? AND project_id = ? AND status = 'OPEN'").params(comment, project).update() > 0;
    }

    public void markApplied(UUID comment, String resolution, int version) {
        db.sql("UPDATE workflow_comment SET status = 'APPLIED', resolution = ?, applied_version = ? WHERE id = ?")
            .params(resolution, version, comment).update();
    }

    /** A fresh draft starts a fresh conversation. */
    public void clearComments(UUID project, WorkflowStage stage) {
        db.sql("DELETE FROM workflow_comment WHERE project_id = ? AND stage = ?").params(project, stage.name()).update();
    }

    private Doc doc(ResultSet rs, int n) throws SQLException {
        Timestamp approved = rs.getTimestamp("approved_at");
        int based = rs.getInt("based_on");
        Integer basedOn = rs.wasNull() ? null : based;
        return new Doc(WorkflowStage.valueOf(rs.getString("stage")), rs.getInt("version"), Status.valueOf(rs.getString("status")),
            rs.getString("content"), basedOn, rs.getTimestamp("updated_at").toInstant(),
            approved == null ? null : approved.toInstant());
    }

    private Comment comment(ResultSet rs, int n) throws SQLException {
        int applied = rs.getInt("applied_version");
        Integer appliedVersion = rs.wasNull() ? null : applied;
        return new Comment(rs.getObject("id", UUID.class), WorkflowStage.valueOf(rs.getString("stage")), rs.getString("target_id"),
            rs.getString("body"), CommentStatus.valueOf(rs.getString("status")), rs.getString("resolution"), appliedVersion,
            rs.getTimestamp("created_at").toInstant());
    }
}
