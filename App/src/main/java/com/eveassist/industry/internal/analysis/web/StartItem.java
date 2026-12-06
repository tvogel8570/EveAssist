package com.eveassist.industry.internal.analysis.web;

import java.math.BigDecimal;

/**
 * A marked item as the dialog that starts a project lists it.
 *
 * @param quantity the units the analysis made, which the dialog lets the user change
 * @param marginPercent null when the analysis had no margin for the item
 * @param boughtParts how many parts the analysis bought for it
 */
record StartItem(int typeId, String name, long quantity, BigDecimal unitCost, BigDecimal marginPercent, int boughtParts) {
}
