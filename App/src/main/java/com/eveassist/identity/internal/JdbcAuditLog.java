package com.eveassist.identity.internal;

import com.eveassist.identity.AccountId;
import com.eveassist.identity.AccountNames;
import com.eveassist.identity.AuditLog;
import com.eveassist.identity.Viewer;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The audit log and the display names it copies into an entry. */
@Repository
class JdbcAuditLog implements AuditLog, AccountNames {

    private static final String DELETED = "(deleted account)";

    private final JdbcClient jdbc;

    JdbcAuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(Viewer admin, String action, AccountId subject) {
        jdbc.sql("""
                INSERT INTO admin_audit (admin_account_id, admin_name, action, account_id, account_name)
                VALUES (?, ?, ?, ?, ?)""")
                .params(admin.accountId().value(), displayName(admin.accountId()).orElse(DELETED), action,
                        subject.value(), displayName(subject).orElse(DELETED))
                .update();
    }

    @Override
    public Optional<String> displayName(AccountId account) {
        return jdbc.sql("SELECT display_name FROM account WHERE public_id = ?").param(account.value())
                .query(String.class).optional();
    }

    int deleteBefore(java.time.Instant cutoff) {
        return jdbc.sql("DELETE FROM admin_audit WHERE at < ?")
                .param(OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC)).update();
    }
}
