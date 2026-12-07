package com.eveassist.industry.internal.project.quote.application;

import com.eveassist.industry.internal.project.costing.application.CostingDocumentV1;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Everything a quote was costed from, kept with the quote (format version 1), so that a new version can be made from it later. Unlike the
 * display documents, this one is read back into domain objects, which is why it has a mapper in each direction ({@code QuoteInputs}) and a
 * format of its own. Facilities are kept by their id **and by their values**, because a facility can change or be deleted after the quote
 * was issued, and the quote must stay what it was. The format version is a column. See {@link CostingDocumentV1} for how format versions work.
 */
public record QuoteInputsV1(
        List<Product> products, List<Integer> boughtParts, List<Item> items, Config config, List<Price> prices,
        List<FacilityValues> facilities) {

    public static final int FORMAT = 1;

    public QuoteInputsV1 {
        products = List.copyOf(products);
        boughtParts = List.copyOf(boughtParts);
        items = List.copyOf(items);
        prices = List.copyOf(prices);
        facilities = List.copyOf(facilities);
    }

    /** A product and the price of one that the buyer was given, in ISK with cents. The price is nothing until the quote is issued. */
    public record Product(int type, long quantity, BigDecimal unitPrice) {

        public Product(int type, long quantity) {
            this(type, quantity, null);
        }
    }

    /** The same inputs with the price of one of each product, in the order of the products. */
    QuoteInputsV1 withUnitPrices(List<BigDecimal> unitPrices) {
        var priced = new java.util.ArrayList<Product>();
        for (int i = 0; i < products.size(); i++) {
            priced.add(new Product(products.get(i).type(), products.get(i).quantity(), unitPrices.get(i)));
        }
        return new QuoteInputsV1(priced, boughtParts, items, config, prices, facilities);
    }

    /**
     * How one built item was made. {@code facility} is a facility's public id as text, or null for the project's default. {@code skills} of
     * an item are only in quotes stored before 2026-11-25, when the levels moved to the {@link Builder}. They are written empty now.
     *
     * @param decryptor for an item built from invented copies (2026-12-05), its decryptor choice: {@code cheapest}, {@code none}, or the
     *        chosen decryptor's type id; null for any other item, and in every quote stored before
     */
    public record Item(
            int type, String blueprintSource, int me, int te, BigDecimal blueprintCostPerRun, String facility, Policy policy,
            List<Skill> skills, String decryptor) {

        public Item {
            skills = List.copyOf(skills);
        }

        /** An item that is not invented, as every item of a quote stored before invention. */
        public Item(int type, String blueprintSource, int me, int te, BigDecimal blueprintCostPerRun, String facility, Policy policy,
                List<Skill> skills) {
            this(type, blueprintSource, me, te, blueprintCostPerRun, facility, policy, skills, null);
        }
    }

    /** How runs are split: a strategy, and the longest a job may take, or null for no bound. */
    public record Policy(String strategy, Long maxJobSeconds) {
    }

    public record Skill(int skill, int level) {
    }

    /**
     * The project's settings. The last two came with invention (2026-12-05), and a quote stored before has neither: it had no research
     * facility and built no item from invented copies by default, which is what they are read as.
     *
     * @param researchFacility the research facility's public id as text, or null for none
     * @param inventsByDefault whether an item with no row of its own was built from invented copies when its blueprint is invented
     */
    public record Config(
            String priceSide, BigDecimal iskPerHour, BigDecimal iskPerCubicMeter, BigDecimal contractFee, String quoteMode,
            BigDecimal marginPercent, BigDecimal premiumPercent, BigDecimal quoteStep, Policy defaultPolicy, String defaultFacility,
            Builder builder, String buyerName, String note, String researchFacility, Boolean inventsByDefault) {

        public Config {
            inventsByDefault = inventsByDefault != null && inventsByDefault;
        }

        /** The settings of a project that invents nothing. */
        public Config(
                String priceSide, BigDecimal iskPerHour, BigDecimal iskPerCubicMeter, BigDecimal contractFee, String quoteMode,
                BigDecimal marginPercent, BigDecimal premiumPercent, BigDecimal quoteStep, Policy defaultPolicy, String defaultFacility,
                Builder builder, String buyerName, String note) {
            this(priceSide, iskPerHour, iskPerCubicMeter, contractFee, quoteMode, marginPercent, premiumPercent, quoteStep, defaultPolicy,
                    defaultFacility, builder, buyerName, note, null, false);
        }
    }

    /**
     * The builder the quote was costed with. {@code skills} are the levels in the skills only some blueprints require. A quote stored before 2026-11-25
     * has none here: it kept them on each {@link Item}.
     */
    public record Builder(int industry, int advancedIndustry, BigDecimal implantTimePercent, List<Skill> skills) {

        public Builder {
            skills = skills == null ? List.of() : List.copyOf(skills);
        }
    }

    /**
     * The price of an item the quote was costed with. {@code typed} says that the user typed it (so it is one number on both sides, and a new version made from
     * the quote keeps it typed, which a refresh of the market prices then leaves). A document stored before typed prices existed has no such field, so it is read
     * as nothing and made false: it must be a {@code Boolean} for that, since a missing primitive makes the whole document unreadable.
     */
    public record Price(int type, BigDecimal sell, BigDecimal buy, Instant asOf, Boolean typed) {

        public Price {
            typed = typed != null && typed;
        }

        /** A price taken from the market, which is every price of a quote issued before typed prices existed. */
        public Price(int type, BigDecimal sell, BigDecimal buy, Instant asOf) {
            this(type, sell, buy, asOf, false);
        }
    }

    /**
     * What a facility did to a manufacturing job when the quote was costed, so that a new version can say it has changed. The
     * last five came with facilities by activity (2026-12-03); a quote stored before has none of them, and each is read as what
     * was true then: no rigs, a facility that manufactures, and no Capitals or Super Capitals tax.
     *
     * @param rigTypeIds the rigs it listed, whose bonus for each item depends on the item
     * @param securityBand the band its rigs were scaled for, or null when it had none
     * @param manufactures whether one of its services ran manufacturing
     * @param capitalsTaxPercent its Manufacturing – Capitals tax
     * @param superCapitalsTaxPercent its Manufacturing – Super Capitals tax
     * @param manufacturingIndexMissing it had no manufacturing cost index (came 2026-12-03, step 3f-1; a quote stored before
     *        had one)
     * @param research what it did to copying and invention, for the project's research facility only (came 2026-12-05); null for
     *        any other facility, and in every quote stored before, which then cannot say these changed
     */
    public record FacilityValues(
            String id, BigDecimal structureMaterialPercent, BigDecimal rigMaterialPercent, BigDecimal structureTimePercent,
            BigDecimal rigTimePercent, BigDecimal structureCostPercent, BigDecimal systemCostIndexPercent, BigDecimal taxPercent,
            BigDecimal sccSurchargePercent, List<Integer> rigTypeIds, String securityBand, Boolean manufactures,
            BigDecimal capitalsTaxPercent, BigDecimal superCapitalsTaxPercent, Boolean manufacturingIndexMissing, Research research) {

        /** A facility the project only manufactures in. */
        public FacilityValues(
                String id, BigDecimal structureMaterialPercent, BigDecimal rigMaterialPercent, BigDecimal structureTimePercent,
                BigDecimal rigTimePercent, BigDecimal structureCostPercent, BigDecimal systemCostIndexPercent, BigDecimal taxPercent,
                BigDecimal sccSurchargePercent, List<Integer> rigTypeIds, String securityBand, Boolean manufactures,
                BigDecimal capitalsTaxPercent, BigDecimal superCapitalsTaxPercent, Boolean manufacturingIndexMissing) {
            this(id, structureMaterialPercent, rigMaterialPercent, structureTimePercent, rigTimePercent, structureCostPercent,
                    systemCostIndexPercent, taxPercent, sccSurchargePercent, rigTypeIds, securityBand, manufactures, capitalsTaxPercent,
                    superCapitalsTaxPercent, manufacturingIndexMissing, null);
        }

        public FacilityValues {
            manufacturingIndexMissing = manufacturingIndexMissing != null && manufacturingIndexMissing;
            rigTypeIds = rigTypeIds == null ? List.of() : List.copyOf(rigTypeIds);
            manufactures = manufactures == null || manufactures;
            capitalsTaxPercent = capitalsTaxPercent == null ? BigDecimal.ZERO : capitalsTaxPercent;
            superCapitalsTaxPercent = superCapitalsTaxPercent == null ? BigDecimal.ZERO : superCapitalsTaxPercent;
        }
    }

    /** What the research facility did to copying and to invention. */
    public record Research(Activity copying, Activity invention) {
    }

    /**
     * What a facility did to one activity's job whatever the item, as for manufacturing above, with the rigs' cost bonus, which only
     * research jobs have. The index is 0 where there was none, which {@code indexMissing} says.
     */
    public record Activity(
            boolean offered, boolean indexMissing, BigDecimal structureTimePercent, BigDecimal rigTimePercent,
            BigDecimal structureCostPercent, BigDecimal rigCostPercent, BigDecimal systemCostIndexPercent, BigDecimal taxPercent,
            BigDecimal sccSurchargePercent) {
    }
}
