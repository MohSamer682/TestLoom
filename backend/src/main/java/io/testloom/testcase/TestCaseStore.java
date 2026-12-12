package io.testloom.testcase;

import com.fasterxml.jackson.core.type.TypeReference;
import io.testloom.common.JsonColumns;
import io.testloom.common.NotFoundException;
import io.testloom.common.Sequences;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Polarity;
import io.testloom.core.model.Priority;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.model.TestType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TestCaseStore {

    public record Step(String action, String testData, String expectedResult) {
    }

    public record Suite(UUID id, String name, String description, TestLevel testLevel, TestType testType, int caseCount) {
    }

    public record TestCase(UUID id, String code, UUID suiteId, String title, String objective, String preconditions, String postconditions,
                           List<Step> steps, Priority priority, Polarity polarity, Technique technique, List<String> requirementCodes,
                           List<String> coverageItemCodes, boolean automationCandidate, String automationRationale, ReviewStatus status,
                           ExecutionStatus executionStatus, String actualResult, Instant executedAt) {

        /** Rejected test cases cover nothing and are never executed. */
        public boolean live() {
            return status != ReviewStatus.REJECTED;
        }
    }

    private final JdbcClient db;
    private final JsonColumns json;

    public TestCaseStore(JdbcClient db, JsonColumns json) {
        this.db = db;
        this.json = json;
    }

    public List<Suite> suites(UUID project) {
        return db.sql("""
            SELECT s.*, (SELECT COUNT(*) FROM test_case t WHERE t.suite_id = s.id) AS case_count
            FROM test_suite s WHERE s.project_id = ? ORDER BY s.name""").param(project)
            .query((rs, n) -> new Suite(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("description"),
                TestLevel.valueOf(rs.getString("test_level")), TestType.valueOf(rs.getString("test_type")), rs.getInt("case_count"))).list();
    }

    /** Finds or creates the suite with this name. */
    public UUID suite(UUID project, String name, String description, TestLevel level, TestType type) {
        return db.sql("SELECT id FROM test_suite WHERE project_id = ? AND name = ?").params(project, name).query(UUID.class).optional().orElseGet(() -> {
            UUID id = UUID.randomUUID();
            db.sql("INSERT INTO test_suite (id, project_id, name, description, test_level, test_type) VALUES (?, ?, ?, ?, ?, ?)")
                .params(id, project, name, description, level.name(), type.name()).update();
            return id;
        });
    }

    public List<TestCase> list(UUID project) {
        return db.sql("SELECT * FROM test_case WHERE project_id = ? ORDER BY seq").param(project).query(this::row).list();
    }

    /** Coverage items that at least one live test case covers. */
    public Set<String> coveredItemCodes(UUID project) {
        return list(project).stream().filter(TestCase::live).flatMap(t -> t.coverageItemCodes().stream()).collect(Collectors.toSet());
    }

    public TestCase owned(UUID id, UUID owner) {
        return db.sql("SELECT t.* FROM test_case t JOIN project p ON p.id = t.project_id WHERE t.id = ? AND p.owner_id = ?").params(id, owner)
            .query(this::row).optional().orElseThrow(() -> new NotFoundException("This test case does not exist or is not yours."));
    }

    public UUID projectOf(UUID testCase) {
        return db.sql("SELECT project_id FROM test_case WHERE id = ?").param(testCase).query(UUID.class).single();
    }

    public int nextSeq(UUID project) {
        return Sequences.next(db, "test_case", project);
    }

    public void insert(UUID project, int seq, TestCase t) {
        db.sql("""
            INSERT INTO test_case (id, project_id, suite_id, seq, code, title, objective, preconditions, postconditions, steps, priority, polarity,
              technique, requirement_codes, coverage_item_codes, automation_candidate, automation_rationale, status, execution_status, actual_result)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(t.id(), project, t.suiteId(), seq, t.code(), t.title(), t.objective(), t.preconditions(), t.postconditions(), json.write(t.steps()),
                t.priority().name(), t.polarity().name(), t.technique().name(), json.write(t.requirementCodes()), json.write(t.coverageItemCodes()),
                t.automationCandidate(), t.automationRationale(), t.status().name(), t.executionStatus().name(), t.actualResult())
            .update();
    }

    public void update(TestCase t) {
        db.sql("""
            UPDATE test_case SET title = ?, objective = ?, preconditions = ?, postconditions = ?, steps = ?, status = ?, execution_status = ?,
              actual_result = ?, executed_at = ? WHERE id = ?""")
            .params(t.title(), t.objective(), t.preconditions(), t.postconditions(), json.write(t.steps()), t.status().name(), t.executionStatus().name(),
                t.actualResult(), t.executedAt() == null ? null : Timestamp.from(t.executedAt()), t.id())
            .update();
    }

    /** Sets the latest result of a test case without touching anything else, as an imported CI run does. */
    public void recordResult(UUID project, String code, ExecutionStatus status, String actualResult, Instant executedAt) {
        db.sql("UPDATE test_case SET execution_status = ?, actual_result = ?, executed_at = ? WHERE project_id = ? AND code = ?")
            .params(status.name(), actualResult, Timestamp.from(executedAt), project, code).update();
    }

    public void approveAll(UUID project) {
        db.sql("UPDATE test_case SET status = 'APPROVED' WHERE project_id = ? AND status = 'NEEDS_REVIEW'").param(project).update();
    }

    private TestCase row(ResultSet rs, int n) throws SQLException {
        Timestamp executed = rs.getTimestamp("executed_at");
        return new TestCase(rs.getObject("id", UUID.class), rs.getString("code"), rs.getObject("suite_id", UUID.class), rs.getString("title"),
            rs.getString("objective"), rs.getString("preconditions"), rs.getString("postconditions"), json.read(rs.getString("steps"), new TypeReference<List<Step>>() { }),
            Priority.valueOf(rs.getString("priority")), Polarity.valueOf(rs.getString("polarity")), Technique.valueOf(rs.getString("technique")),
            json.read(rs.getString("requirement_codes"), new TypeReference<List<String>>() { }), json.read(rs.getString("coverage_item_codes"), new TypeReference<List<String>>() { }),
            rs.getBoolean("automation_candidate"), rs.getString("automation_rationale"), ReviewStatus.valueOf(rs.getString("status")),
            ExecutionStatus.valueOf(rs.getString("execution_status")), rs.getString("actual_result"), executed == null ? null : executed.toInstant());
    }
}
