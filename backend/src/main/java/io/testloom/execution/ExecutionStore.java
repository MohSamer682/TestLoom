package io.testloom.execution;

import io.testloom.core.model.ExecutionStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The test log: every result recorded by hand or imported from a CI run, oldest first. */
@Repository
public class ExecutionStore {

    public enum Source {
        MANUAL, JUNIT_XML, TESTNG_XML, MOCHAWESOME_JSON, ALLURE_JSON
    }

    public record Execution(UUID id, String testCaseCode, ExecutionStatus status, String actualResult, Long durationMs, int attempts,
                            boolean flaky, String build, String environment, Source source, Instant executedAt) {
    }

    private final JdbcClient db;

    public ExecutionStore(JdbcClient db) {
        this.db = db;
    }

    public List<Execution> list(UUID project) {
        return db.sql("SELECT * FROM test_execution WHERE project_id = ? ORDER BY executed_at, id").param(project).query(this::row).list();
    }

    public void add(UUID project, Execution e) {
        db.sql("""
            INSERT INTO test_execution (id, project_id, test_case_code, status, actual_result, duration_ms, attempts, flaky, build, environment, source, executed_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(e.id(), project, e.testCaseCode(), e.status().name(), e.actualResult(), e.durationMs(), e.attempts(), e.flaky(), e.build(),
                e.environment(), e.source().name(), Timestamp.from(e.executedAt()))
            .update();
    }

    private Execution row(ResultSet rs, int n) throws SQLException {
        long duration = rs.getLong("duration_ms");
        return new Execution(rs.getObject("id", UUID.class), rs.getString("test_case_code"), ExecutionStatus.valueOf(rs.getString("status")),
            rs.getString("actual_result"), rs.wasNull() ? null : duration, rs.getInt("attempts"), rs.getBoolean("flaky"), rs.getString("build"),
            rs.getString("environment"), Source.valueOf(rs.getString("source")), rs.getTimestamp("executed_at").toInstant());
    }
}
