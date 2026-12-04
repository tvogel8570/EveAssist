package com.eveassist.industry.internal.analysis.web;

import com.eveassist.industry.internal.analysis.application.ItemMark;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * An item's mark as its row shows it: a filled star, and the margin it had when it was marked, when that differs from the
 * margin the row shows now (documentation/requirements/market-analysis.md, Marking items).
 *
 * @param current the item's margin in the result now, or null when it has none
 */
record MarkView(ItemMark mark, BigDecimal current) {

    private static final java.time.format.DateTimeFormatter MARKED_AT =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(java.time.ZoneOffset.UTC);

    /**
     * When the item was marked, as the page writes a time (UTC). Formatted here: the star is drawn through a fragment, whose
     * expressions Thymeleaf runs in a restricted mode that refuses a bean such as @utcTime.
     */
    public String markedAt() {
        return MARKED_AT.format(mark.markedAt());
    }

    /** Whether the margin as the page shows it, to one decimal, is not what it was when the item was marked. */
    public boolean moved() {
        var then = mark.marginWhenMarked();
        if (then == null || current == null) {
            return then != current;
        }
        return then.setScale(1, RoundingMode.HALF_UP).compareTo(current.setScale(1, RoundingMode.HALF_UP)) != 0;
    }
}
