package io.testloom.ingest;

import io.testloom.common.NotFoundException;
import io.testloom.core.model.DocumentKind;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentStore {

    public record DocumentInfo(UUID id, String filename, DocumentKind kind, int charCount, Instant createdAt) {
    }

    public record DocumentText(String filename, DocumentKind kind, String content) {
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

    public List<DocumentText> texts(UUID project) {
        return db.sql("SELECT filename, kind, content FROM source_document WHERE project_id = ? ORDER BY created_at").param(project)
            .query((rs, n) -> new DocumentText(rs.getString("filename"), DocumentKind.valueOf(rs.getString("kind")), rs.getString("content"))).list();
    }

    public DocumentInfo add(UUID project, String filename, DocumentKind kind, String text) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO source_document (id, project_id, filename, kind, content, char_count, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
            .params(id, project, filename, kind.name(), text, text.length(), Timestamp.from(Instant.now())).update();
        return list(project).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    public void delete(UUID id, UUID owner) {
        int n = db.sql("DELETE FROM source_document WHERE id = ? AND project_id IN (SELECT id FROM project WHERE owner_id = ?)").params(id, owner).update();
        if (n == 0) {
            throw new NotFoundException("This document does not exist or is not yours.");
        }
    }
}
