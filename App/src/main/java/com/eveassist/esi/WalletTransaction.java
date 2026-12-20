package com.eveassist.esi;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One purchase or sale from a character's wallet transactions.
 *
 * @param personal     false when it was made for a corporation
 * @param journalRefId the wallet journal entry ESI names for it
 */
public record WalletTransaction(long transactionId, Instant date, int typeId, long locationId, long quantity,
        BigDecimal unitPrice, boolean buy, boolean personal, long journalRefId) {
}
