package io.testloom.scaffold;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.testloom.common.NotFoundException;
import io.testloom.core.model.Framework;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BundleStore {

    public record BundleFile(String path, String content, boolean generated) {
    }

    public record Summary(UUID id, Framework framework, Instant createdAt, int fileCount, List<String> automatedCaseCodes, List<String> warnings) {
    }

    public record Bundle(UUID id, Framework framework, Instant createdAt, int fileCount, List<String> automatedCaseCodes, List<String> warnings,
                         List<BundleFile> files) {
    }

    private final JdbcClient db;
    private final ObjectMapper json;

    public BundleStore(JdbcClient db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public UUID insert(UUID project, Framework framework, List<BundleFile> files, List<String> codes, List<String> warnings) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO automation_bundle (id, project_id, framework, files, automated_codes, warnings, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
            .params(id, project, framework.name(), write(files), write(codes), write(warnings), Timestamp.from(Instant.now())).update();
        return id;
    }

    public List<Summary> list(UUID project) {
        return db.sql("SELECT * FROM automation_bundle WHERE project_id = ? ORDER BY created_at DESC").param(project).query(this::row).list().stream()
            .map(b -> new Summary(b.id(), b.framework(), b.createdAt(), b.fileCount(), b.automatedCaseCodes(), b.warnings())).toList();
    }

    public Bundle owned(UUID id, UUID owner) {
        return db.sql("SELECT b.* FROM automation_bundle b JOIN project p ON p.id = b.project_id WHERE b.id = ? AND p.owner_id = ?").params(id, owner)
            .query(this::row).optional().orElseThrow(() -> new NotFoundException("This automation project does not exist or is not yours."));
    }

    private Bundle row(ResultSet rs, int n) throws SQLException {
        List<BundleFile> files = read(rs.getString("files"), new TypeReference<>() { });
        return new Bundle(rs.getObject("id", UUID.class), Framework.valueOf(rs.getString("framework")), rs.getTimestamp("created_at").toInstant(), files.size(),
            read(rs.getString("automated_codes"), new TypeReference<>() { }), read(rs.getString("warnings"), new TypeReference<>() { }), files);
    }

    private String write(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private <T> T read(String s, TypeReference<T> t) {
        try {
            return json.readValue(s, t);
        } catch (Exception e) {
            throw new IllegalStateException("Stored JSON is unreadable", e);
        }
    }
}
