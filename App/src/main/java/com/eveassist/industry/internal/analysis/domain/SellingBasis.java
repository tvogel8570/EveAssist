package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.industry.internal.project.domain.PriceSide;
import java.math.BigDecimal;

/**
 * How the products would be sold: the price they fetch, and the fees a user starts with on choosing it (decided with the
 * developer on 2026-11-29), which the user can then change. A market order's fees come from the seller's
 * {@link TradingProfile}.
 */
public enum SellingBasis {
    /** A sell order, at the Jita sell price: sales tax and broker fee. */
    SELL_ORDER(PriceSide.SELL),
    /** Selling to buy orders, at the Jita buy price: sales tax only. */
    BUY_ORDER(PriceSide.BUY),
    /** A contract, at the Jita split price: a flat fee. */
    CONTRACT(PriceSide.SPLIT),
    /** No fees, at the Jita sell price. */
    NONE(PriceSide.SELL);

    private static final BigDecimal CONTRACT_FEE = new BigDecimal("10000");

    private final PriceSide side;

    SellingBasis(PriceSide side) {
        this.side = side;
    }

    public PriceSide side() {
        return side;
    }

    /** What choosing this basis fills in for a seller with that profile. */
    public Fees startingFees(TradingProfile seller) {
        var zero = BigDecimal.ZERO;
        return switch (this) {
            case SELL_ORDER -> new Fees(seller.salesTaxPercent(), seller.brokerFeePercent(), zero);
            case BUY_ORDER -> new Fees(seller.salesTaxPercent(), zero, zero);
            case CONTRACT -> new Fees(zero, zero, CONTRACT_FEE);
            case NONE -> new Fees(zero, zero, zero);
        };
    }

    /** The starting fees of the {@linkplain TradingProfile#ASSUMED assumed seller}. */
    public Fees startingFees() {
        return startingFees(TradingProfile.ASSUMED);
    }
}
