package com.eveassist.industry.internal.project.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What a market analysis worked out for a product, kept when a project is started from it. Figures only: the project does not
 * know which analysis they came from.
 *
 * @param unitCost the cost of a unit, or null
 * @param marginPercent the margin, or null when the analysis had none
 */
@ValueObject
public record AnalysisFigures(BigDecimal unitCost, BigDecimal marginPercent) {
}
