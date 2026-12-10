package io.testloom.common;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Codes such as REQ-001 and TC-001 come from a per-project counter kept in each table's seq column. */
public final class Sequences {

    private Sequences() {
    }

    /** The next free seq of a project in a table; call it inside the transaction that inserts the rows. */
    public static int next(JdbcClient db, String table, UUID project) {
        return db.sql("SELECT COALESCE(MAX(seq), 0) + 1 FROM " + table + " WHERE project_id = ?").param(project).query(Integer.class).single();
    }
}
