package io.testloom.pipeline;

import io.testloom.common.NotFoundException;
import io.testloom.core.model.Framework;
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
public class RunStore {

    public record StageView(StageName name, RunStatus status, String detail, int inputTokens, int outputTokens) {
    }

    public record RunView(UUID id, RunKind kind, RunStatus status, String error, List<StageView> stages, Instant startedAt, Instant finishedAt) {
    }

    private final JdbcClient db;

    public RunStore(JdbcClient db) {
        this.db = db;
    }

    public UUID create(UUID project, UUID key, RunKind kind, Framework framework, boolean replace, List<StageName> stages) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO pipeline_run (id, project_id, provider_key_id, kind, framework, replace_data, status, started_at) VALUES (?, ?, ?, ?, ?, ?, 'RUNNING', ?)")
            .params(id, project, key, kind.name(), framework == null ? null : framework.name(), replace, Timestamp.from(Instant.now())).update();
        for (int i = 0; i < stages.size(); i++) {
            db.sql("INSERT INTO run_stage (id, run_id, position, name, status, detail, input_tokens, output_tokens) VALUES (?, ?, ?, ?, 'QUEUED', '', 0, 0)")
                .params(UUID.randomUUID(), id, i, stages.get(i).name()).update();
        }
        return id;
    }

    public boolean running(UUID project) {
        return db.sql("SELECT COUNT(*) FROM pipeline_run WHERE project_id = ? AND status = 'RUNNING'").param(project).query(Integer.class).single() > 0;
    }

    public void stage(UUID run, int position, RunStatus status, String detail, int in, int out) {
        db.sql("UPDATE run_stage SET status = ?, detail = ?, input_tokens = ?, output_tokens = ? WHERE run_id = ? AND position = ?")
            .params(status.name(), detail.length() > 300 ? detail.substring(0, 297) + "..." : detail, in, out, run, position).update();
    }

    public void finish(UUID run, RunStatus status, String error) {
        db.sql("UPDATE pipeline_run SET status = ?, error = ?, finished_at = ? WHERE id = ?")
            .params(status.name(), error, Timestamp.from(Instant.now()), run).update();
    }

    /** Runs left RUNNING by a server restart can never finish; mark them failed so a new run can start. */
    public int failOrphans() {
        db.sql("UPDATE run_stage SET status = 'FAILED' WHERE status IN ('RUNNING', 'QUEUED') AND run_id IN (SELECT id FROM pipeline_run WHERE status = 'RUNNING')").update();
        return db.sql("UPDATE pipeline_run SET status = 'FAILED', error = 'The server restarted during this run. Start it again.', finished_at = ? WHERE status = 'RUNNING'")
            .param(Timestamp.from(Instant.now())).update();
    }

    public RunView get(UUID run) {
        return db.sql("SELECT * FROM pipeline_run WHERE id = ?").param(run).query(this::row).optional()
            .orElseThrow(() -> new NotFoundException("This run does not exist or is not yours."));
    }

    public RunView owned(UUID run, UUID owner) {
        return db.sql("SELECT r.* FROM pipeline_run r JOIN project p ON p.id = r.project_id WHERE r.id = ? AND p.owner_id = ?").params(run, owner)
            .query(this::row).optional().orElseThrow(() -> new NotFoundException("This run does not exist or is not yours."));
    }

    public Optional<RunView> latest(UUID project) {
        return db.sql("SELECT * FROM pipeline_run WHERE project_id = ? ORDER BY started_at DESC LIMIT 1").param(project).query(this::row).optional();
    }

    private RunView row(ResultSet rs, int n) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        Timestamp finished = rs.getTimestamp("finished_at");
        List<StageView> stages = db.sql("SELECT * FROM run_stage WHERE run_id = ? ORDER BY position").param(id)
            .query((s, i) -> new StageView(StageName.valueOf(s.getString("name")), RunStatus.valueOf(s.getString("status")), s.getString("detail"),
                s.getInt("input_tokens"), s.getInt("output_tokens"))).list();
        return new RunView(id, RunKind.valueOf(rs.getString("kind")), RunStatus.valueOf(rs.getString("status")), rs.getString("error"), stages,
            rs.getTimestamp("started_at").toInstant(), finished == null ? null : finished.toInstant());
    }
}
