package com.eveassist.identity;

import java.util.Optional;

/** An account's display name, for admin pages, which may show it. */
public interface AccountNames {

    Optional<String> displayName(AccountId account);
}
