package com.eveassist.inventory;

import com.eveassist.sde.TypeId;

/** How many units of one item a container holds. */
public record StockItem(long containerItemId, TypeId type, long quantity) {
}
