package io.testloom.testcase;

import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Technique;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Test conditions and their coverage items (CTFL 1.4.1 test analysis and design). */
@Repository
public class TestDesignStore {

    public record Item(UUID id, String code, CoverageItemKind kind, String description, String testData, String expected) {
    }

    public record Condition(UUID id, String code, String requirementCode, String description, Technique technique, String rationale, List<Item> items) {
    }

    private final JdbcClient db;

    public TestDesignStore(JdbcClient db) {
        this.db = db;
    }

    public List<Condition> list(UUID project) {
        Map<UUID, List<Item>> items = new LinkedHashMap<>();
        db.sql("SELECT * FROM coverage_item WHERE project_id = ? ORDER BY seq").param(project).query(rs -> {
            items.computeIfAbsent(rs.getObject("condition_id", UUID.class), k -> new ArrayList<>()).add(new Item(rs.getObject("id", UUID.class),
                rs.getString("code"), CoverageItemKind.valueOf(rs.getString("kind")), rs.getString("description"), rs.getString("test_data"), rs.getString("expected")));
        });
        return db.sql("SELECT * FROM test_condition WHERE project_id = ? ORDER BY seq").param(project)
            .query((rs, n) -> {
                UUID id = rs.getObject("id", UUID.class);
                return new Condition(id, rs.getString("code"), rs.getString("requirement_code"), rs.getString("description"),
                    Technique.valueOf(rs.getString("technique")), rs.getString("rationale"), items.getOrDefault(id, List.of()));
            }).list();
    }

    public int nextConditionSeq(UUID project) {
        return db.sql("SELECT COALESCE(MAX(seq), 0) + 1 FROM test_condition WHERE project_id = ?").param(project).query(Integer.class).single();
    }

    public int nextItemSeq(UUID project) {
        return db.sql("SELECT COALESCE(MAX(seq), 0) + 1 FROM coverage_item WHERE project_id = ?").param(project).query(Integer.class).single();
    }

    public void insertCondition(UUID project, int seq, Condition c) {
        db.sql("INSERT INTO test_condition (id, project_id, requirement_code, seq, code, description, technique, rationale) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(c.id(), project, c.requirementCode(), seq, c.code(), c.description(), c.technique().name(), c.rationale()).update();
    }

    public void insertItem(UUID project, UUID condition, int seq, Item i) {
        db.sql("INSERT INTO coverage_item (id, project_id, condition_id, seq, code, kind, description, test_data, expected) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(i.id(), project, condition, seq, i.code(), i.kind().name(), i.description(), i.testData(), i.expected()).update();
    }
}
