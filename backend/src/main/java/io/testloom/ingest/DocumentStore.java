package io.testloom.ingest;

import io.testloom.common.DbTime;
import io.testloom.common.NotFoundException;
import io.testloom.core.model.DocumentKind;
import io.testloom.core.text.Chunker;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentStore {

    public record DocumentInfo(UUID id, String filename, DocumentKind kind, int charCount, Instant createdAt) {
    }

    /** A piece of a document small enough for one model call, labelled with where it came from. */
    public record Part(String source, String text) {
    }

    private final JdbcClient db;

    public DocumentStore(JdbcClient db) {
        this.db = db;
    }

    public List<DocumentInfo> list(UUID project) {
        return db.sql("SELECT id, filename, kind, char_count, created_at FROM source_document WHERE project_id = ? ORDER BY created_at").param(project)
            .query((rs, n) -> new DocumentInfo(rs.getObject("id", UUID.class), rs.getString("filename"), DocumentKind.valueOf(rs.getString("kind")),
                rs.getInt("char_count"), rs.getTimestamp("created_at").toInstant())).list();
    }

    public boolean any(UUID project) {
        return db.sql("SELECT 1 FROM source_document WHERE project_id = ? LIMIT 1").param(project).query(Integer.class).optional().isPresent();
    }

    /** Every document of the project split into parts of at most maxChars, in upload order. */
    public List<Part> parts(UUID project, int maxChars) {
        List<Part> parts = new ArrayList<>();
        db.sql("SELECT filename, kind, content FROM source_document WHERE project_id = ? ORDER BY created_at").param(project).query(rs -> {
            String source = rs.getString("filename") + " (" + rs.getString("kind") + ")";
            Chunker.split(rs.getString("content"), maxChars).forEach(text -> parts.add(new Part(source, text)));
        });
        return parts;
    }

    public DocumentInfo add(UUID project, String filename, DocumentKind kind, String text) {
        UUID id = UUID.randomUUID();
        Instant now = DbTime.now();
        db.sql("INSERT INTO source_document (id, project_id, filename, kind, content, char_count, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
            .params(id, project, filename, kind.name(), text, text.length(), Timestamp.from(now)).update();
        return new DocumentInfo(id, filename, kind, text.length(), now);
    }

    public void delete(UUID id, UUID owner) {
        int n = db.sql("DELETE FROM source_document WHERE id = ? AND project_id IN (SELECT id FROM project WHERE owner_id = ?)").params(id, owner).update();
        if (n == 0) {
            throw new NotFoundException("This document does not exist or is not yours.");
        }
    }
}
