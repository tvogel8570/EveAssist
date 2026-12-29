package com.eveassist.esi;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One entry of a character's wallet journal. The parties and the free text are not read.
 *
 * @param contextId what {@code contextIdType} names, where ESI gave one
 */
public record WalletJournalEntry(long id, Instant date, String refType, BigDecimal amount, BigDecimal tax, Long contextId,
        String contextIdType) {
}
