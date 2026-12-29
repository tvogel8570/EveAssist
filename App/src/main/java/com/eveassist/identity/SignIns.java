package com.eveassist.identity;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Who is signed in, and when an account was last signed in to, for the background work that depends on either. */
public interface SignIns {

    Optional<Instant> lastSignedIn(AccountId account);

    /** The accounts with a session that has not ended: not signed out, and used within the session's lifetime. */
    Set<AccountId> signedInNow();
}
