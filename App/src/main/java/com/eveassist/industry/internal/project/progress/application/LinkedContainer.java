package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.inventory.StockContainer;

/**
 * A container linked to a project.
 *
 * @param found the container as last read, or null when it is no longer among the corporation's assets: trashed,
 *              repackaged, or the corporation dropped. The link stays.
 */
public record LinkedContainer(long eveCorporationId, long itemId, StockContainer found) {
}
