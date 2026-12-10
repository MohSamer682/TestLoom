package io.testloom.llm;

import io.testloom.common.DbTime;
import io.testloom.common.NotFoundException;
import io.testloom.core.security.SecretCipher;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ProviderKeyStore {

    public record KeyView(UUID id, String label, Provider provider, String baseUrl, String model, String last4, Instant createdAt) {
    }

    /** Only the server ever holds this; it is never serialised to a client. */
    public record KeySecret(Provider provider, String baseUrl, String model, String apiKey) {
    }

    private final JdbcClient db;
    private final SecretCipher cipher;

    public ProviderKeyStore(JdbcClient db, SecretCipher cipher) {
        this.db = db;
        this.cipher = cipher;
    }

    public List<KeyView> list(UUID owner) {
        return db.sql("SELECT id, label, provider, base_url, model, last4, created_at FROM provider_key WHERE owner_id = ? ORDER BY created_at")
            .param(owner).query((rs, n) -> new KeyView(rs.getObject("id", UUID.class), rs.getString("label"), Provider.valueOf(rs.getString("provider")),
                rs.getString("base_url"), rs.getString("model"), rs.getString("last4"), rs.getTimestamp("created_at").toInstant())).list();
    }

    public KeyView create(UUID owner, String label, Provider provider, String baseUrl, String model, String apiKey) {
        UUID id = UUID.randomUUID();
        Instant now = DbTime.now();
        String last4 = apiKey.substring(apiKey.length() - 4);
        db.sql("INSERT INTO provider_key (id, owner_id, label, provider, base_url, model, secret, last4, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, owner, label, provider.name(), baseUrl, model, cipher.encrypt(apiKey), last4, Timestamp.from(now))
            .update();
        return new KeyView(id, label, provider, baseUrl, model, last4, now);
    }

    public KeySecret secret(UUID id, UUID owner) {
        return db.sql("SELECT provider, base_url, model, secret FROM provider_key WHERE id = ? AND owner_id = ?").params(id, owner)
            .query((rs, n) -> new KeySecret(Provider.valueOf(rs.getString("provider")), rs.getString("base_url"), rs.getString("model"), cipher.decrypt(rs.getString("secret"))))
            .optional().orElseThrow(ProviderKeyStore::missing);
    }

    public void delete(UUID id, UUID owner) {
        if (db.sql("DELETE FROM provider_key WHERE id = ? AND owner_id = ?").params(id, owner).update() == 0) {
            throw missing();
        }
    }

    static NotFoundException missing() {
        return new NotFoundException("This AI key does not exist or is not yours.");
    }
}
