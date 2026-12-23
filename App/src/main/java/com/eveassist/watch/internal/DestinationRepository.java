package com.eveassist.watch.internal;

import com.eveassist.identity.AccountId;
import com.eveassist.secrets.SealedSecret;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The accounts' destinations. Every method is limited to one account. */
@Repository
public class DestinationRepository {

    /** A destination without its secrets. {@code rules} is how many rules send to it. */
    public record Destination(UUID id, ServiceType service, String name, int rules) {
    }

    private final JdbcClient jdbc;

    DestinationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Destination> of(AccountId account) {
        return jdbc.sql("""
                SELECT d.public_id, d.service, d.name,
                       (SELECT count(*) FROM watch_rule r WHERE r.destination_id = d.id) AS rules
                FROM watch_destination d WHERE d.account_id = ? ORDER BY d.name""")
                .param(account.value())
                .query((rs, row) -> new Destination(rs.getObject(1, UUID.class), ServiceType.valueOf(rs.getString(2)),
                        rs.getString(3), rs.getInt(4)))
                .list();
    }

    public Optional<Destination> find(AccountId account, UUID id) {
        return of(account).stream().filter(destination -> destination.id().equals(id)).findFirst();
    }

    public void create(AccountId account, UUID id, ServiceType service, String name) {
        jdbc.sql("INSERT INTO watch_destination (public_id, account_id, service, name) VALUES (?, ?, ?, ?)")
                .params(id, account.value(), service.name(), name).update();
    }

    public void delete(AccountId account, UUID id) {
        jdbc.sql("DELETE FROM watch_destination WHERE public_id = ? AND account_id = ?").params(id, account.value())
                .update();
    }

    public void saveSecret(AccountId account, UUID id, String name, SealedSecret secret) {
        jdbc.sql("""
                INSERT INTO watch_destination_setting (destination_id, name, ciphertext, nonce, key_id)
                SELECT id, ?, ?, ?, ? FROM watch_destination WHERE public_id = ? AND account_id = ?
                ON CONFLICT (destination_id, name) DO UPDATE SET value = NULL, ciphertext = excluded.ciphertext,
                    nonce = excluded.nonce, key_id = excluded.key_id""")
                .params(name, secret.ciphertext(), secret.nonce(), secret.keyId(), id, account.value()).update();
    }

    public Optional<SealedSecret> secret(AccountId account, UUID id, String name) {
        return jdbc.sql("""
                SELECT s.ciphertext, s.nonce, s.key_id FROM watch_destination_setting s
                JOIN watch_destination d ON d.id = s.destination_id
                WHERE d.public_id = ? AND d.account_id = ? AND s.name = ? AND s.ciphertext IS NOT NULL""")
                .params(id, account.value(), name)
                .query((rs, row) -> new SealedSecret(rs.getBytes(1), rs.getBytes(2), rs.getString(3))).optional();
    }
}
