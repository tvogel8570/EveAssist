package com.eveassist.identity.internal;

import com.eveassist.identity.AccountId;
import com.eveassist.identity.SignIns;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService implements SignIns {

    private final AccountRepository accounts;

    AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /** A Keycloak user EveAssist has not seen yet gets a new account. Accounts are never matched in any other way. */
    @Transactional
    public AccountDetails signedIn(String keycloakSub, String displayName) {
        accounts.insertIfAbsent(keycloakSub, displayName);
        accounts.signedInNow(keycloakSub);
        return accounts.findByKeycloakSub(keycloakSub).orElseThrow();
    }

    public Optional<AccountDetails> findByKeycloakSub(String keycloakSub) {
        return accounts.findByKeycloakSub(keycloakSub);
    }

    @Override
    public Optional<Instant> lastSignedIn(AccountId account) {
        return accounts.lastSignedIn(account);
    }

    @Override
    public Set<AccountId> signedInNow() {
        return accounts.signedInNow(Instant.now());
    }
}
