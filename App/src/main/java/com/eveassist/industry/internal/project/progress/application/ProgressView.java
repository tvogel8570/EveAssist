package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.inventory.StockSource;
import java.time.Instant;
import java.util.List;

/**
 * Where a project stands.
 *
 * @param reading              a read of the corporations is running
 * @param built                the items the project makes, parents before parts
 * @param bought               the items it buys
 * @param containers           the linked containers, with what is known of each
 * @param sources              where reading each corporation stands
 * @param assetsOn             whether the Corporation assets feature is on, without which there is no stock
 * @param assetsAsOf           the oldest time of the asset data among the linked containers, or null when none is known
 * @param archived             an archived project holds no containers, so nothing is counted
 * @param ownedBlueprints      an item is typed as owned, which cannot be worked out yet, so there are no rows
 * @param warnings             what could not be applied, as costing says it
 */
public record ProgressView(String projectName, boolean reading, List<ProgressRow> built, List<ProgressRow> bought, List<LinkedContainer> containers,
        List<StockSource> sources, boolean assetsOn, Instant assetsAsOf, boolean archived, boolean ownedBlueprints,
        List<ProjectWarning> warnings) {
}
