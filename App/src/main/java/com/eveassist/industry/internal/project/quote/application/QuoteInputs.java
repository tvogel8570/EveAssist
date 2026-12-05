package com.eveassist.industry.internal.project.quote.application;

import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.costing.domain.PlanPrice;
import com.eveassist.industry.internal.costing.domain.PlanProduct;
import com.eveassist.industry.internal.costing.domain.SplitPolicy;
import com.eveassist.industry.internal.costing.domain.SplitStrategy;
import com.eveassist.industry.internal.project.application.UnreadableDocumentException;
import com.eveassist.industry.internal.project.domain.BlueprintSource;
import com.eveassist.industry.internal.project.domain.DecryptorChoice;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectConfig;
import com.eveassist.industry.internal.project.domain.ProjectInvention;
import com.eveassist.industry.internal.project.domain.ProjectItem;
import com.eveassist.industry.internal.project.domain.ProjectSettings;
import com.eveassist.industry.internal.project.domain.ProjectSettings.QuoteMode;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The inputs snapshot of a quote, in both directions: a Draft into {@link QuoteInputsV1} when a quote is issued, and a stored one back into
 * what a Draft is made of when a new version is made from it. Reading goes through the domain's own constructors, so the values are
 * checked on the way in, and a document that no longer satisfies them is reported as unreadable and not half-applied.
 */
public final class QuoteInputs {

    private QuoteInputs() {
    }

    /** What a Draft's inputs become when restored from a snapshot, and which facilities could not be restored as they were. */
    record Restored(
            List<PlanProduct> products, Set<TypeId> boughtParts, Map<TypeId, ProjectItem> items, Map<TypeId, PlanPrice> prices,
            Set<TypeId> typedPrices, ProjectConfig config, ProjectInvention invention, List<FacilityId> changedFacilities,
            List<FacilityId> goneFacilities) {
    }

    /**
     * What a facility does to a manufacturing job, as far as a quote can tell it has changed: its manufacturing terms, its
     * rigs and the band they are scaled for, whether it manufactures, and its Capitals and Super Capitals taxes.
     */
    public record FacilityState(
            FacilityTerms terms, List<Integer> rigs, String securityBand, boolean manufactures, BigDecimal capitalsTax,
            BigDecimal superCapitalsTax, boolean indexMissing, ResearchState research) {

        public FacilityState {
            rigs = List.copyOf(rigs);
        }

        /** A facility as far as manufacturing goes, with nothing said of research. */
        public FacilityState(
                FacilityTerms terms, List<Integer> rigs, String securityBand, boolean manufactures, BigDecimal capitalsTax,
                BigDecimal superCapitalsTax, boolean indexMissing) {
            this(terms, rigs, securityBand, manufactures, capitalsTax, superCapitalsTax, indexMissing, null);
        }

        /** The same facility with what it does to copying and invention. */
        public FacilityState withResearch(ResearchState value) {
            return new FacilityState(terms, rigs, securityBand, manufactures, capitalsTax, superCapitalsTax, indexMissing, value);
        }

        /** A facility as one was before facilities by activity: no rigs, it manufactures, and no category taxes. */
        public static FacilityState of(FacilityTerms terms) {
            return new FacilityState(terms, List.of(), null, true, BigDecimal.ZERO, BigDecimal.ZERO, false);
        }

        boolean same(FacilityState other) {
            return sameValues(terms, other.terms) && rigs.equals(other.rigs)
                    && (rigs.isEmpty() || java.util.Objects.equals(securityBand, other.securityBand))
                    && manufactures == other.manufactures && capitalsTax.compareTo(other.capitalsTax) == 0
                    && superCapitalsTax.compareTo(other.superCapitalsTax) == 0 && indexMissing == other.indexMissing
                    // what the quote said of research, when it said anything
                    && (research == null || research.same(other.research));
        }
    }

    /** What the research facility does to copying and to invention, whatever the item. */
    public record ResearchState(ActivityState copying, ActivityState invention) {

        boolean same(ResearchState other) {
            return other != null && copying.same(other.copying) && invention.same(other.invention);
        }
    }

    /** What a facility does to one research activity: whether it runs it, whether it has its index, and its terms. */
    public record ActivityState(boolean offered, boolean indexMissing, FacilityTerms terms) {

        boolean same(ActivityState other) {
            return offered == other.offered && indexMissing == other.indexMissing
                    && terms.structureTimePercent().compareTo(other.terms.structureTimePercent()) == 0
                    && terms.rigTimePercent().compareTo(other.terms.rigTimePercent()) == 0
                    && terms.structureCostPercent().compareTo(other.terms.structureCostPercent()) == 0
                    && terms.rigCostPercent().compareTo(other.terms.rigCostPercent()) == 0
                    && terms.systemCostIndexPercent().compareTo(other.terms.systemCostIndexPercent()) == 0
                    && terms.taxPercent().compareTo(other.terms.taxPercent()) == 0
                    && terms.sccSurchargePercent().compareTo(other.terms.sccSurchargePercent()) == 0;
        }
    }

    /** Every facility the project refers to, by its default and by its items. */
    public static Set<FacilityId> facilitiesOf(Project project) {
        Set<FacilityId> ids = new HashSet<>();
        if (project.config().defaultFacility() != null) {
            ids.add(project.config().defaultFacility());
        }
        if (project.invention().researchFacility() != null) {
            ids.add(project.invention().researchFacility());
        }
        project.items().values().stream().filter(item -> item.facility() != null).forEach(item -> ids.add(item.facility()));
        return ids;
    }

    static QuoteInputsV1 snapshot(Project project, Map<FacilityId, FacilityState> facilityValues) {
        var config = project.config();
        var settings = config.settings();
        var items = new ArrayList<QuoteInputsV1.Item>();
        new TreeSet<>(project.items().keySet().stream().map(TypeId::value).toList()).forEach(type -> {
            var item = project.items().get(new TypeId(type));
            items.add(new QuoteInputsV1.Item(type, name(item.source()), item.me(), item.te(), item.blueprintCostPerRun(),
                    item.facility() == null ? null : item.facility().value().toString(), policy(item.policy()), List.of(),
                    decryptor(item.decryptor())));
        });
        var prices = new ArrayList<QuoteInputsV1.Price>();
        new TreeSet<>(project.prices().keySet().stream().map(TypeId::value).toList()).forEach(type -> {
            var price = project.prices().get(new TypeId(type));
            prices.add(new QuoteInputsV1.Price(type, price.sell(), price.buy(), price.asOf(), project.typedPrices().contains(new TypeId(type))));
        });
        var facilities = new ArrayList<QuoteInputsV1.FacilityValues>();
        facilityValues.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey(
                java.util.Comparator.comparing(id -> id.value().toString()))).forEach(entry -> {
            var state = entry.getValue();
            var terms = state.terms();
            facilities.add(new QuoteInputsV1.FacilityValues(entry.getKey().value().toString(), terms.structureMaterialPercent(),
                    terms.rigMaterialPercent(), terms.structureTimePercent(), terms.rigTimePercent(), terms.structureCostPercent(),
                    terms.systemCostIndexPercent(), terms.taxPercent(), terms.sccSurchargePercent(), state.rigs(),
                    state.securityBand(), state.manufactures(), state.capitalsTax(), state.superCapitalsTax(), state.indexMissing(),
                    research(state.research())));
        });
        var invention = project.invention();
        return new QuoteInputsV1(
                project.products().stream().map(product -> new QuoteInputsV1.Product(product.type().value(), product.quantity())).toList(),
                new TreeSet<>(project.boughtParts().stream().map(TypeId::value).toList()).stream().toList(), items,
                new QuoteInputsV1.Config(name(config.priceSide()), settings.iskPerHour(), settings.iskPerCubicMeter(),
                        settings.contractFee(), name(settings.mode()), settings.marginPercent(), settings.premiumPercent(),
                        settings.quoteStep(), policy(config.defaultPolicy()),
                        config.defaultFacility() == null ? null : config.defaultFacility().value().toString(),
                        new QuoteInputsV1.Builder(config.builder().industry(), config.builder().advancedIndustry(),
                                config.builder().implantTimePercent(), skills(config.builder())),
                        config.buyerName(), config.note(),
                        invention.researchFacility() == null ? null : invention.researchFacility().value().toString(),
                        invention.byDefault()),
                prices, facilities);
    }

    /**
     * Turns a snapshot back into inputs. A facility that still exists is referred to by its id, as before; one that no longer exists is
     * left out (the item falls back to the project's default, which may be none), and both it and a facility whose values are not what
     * the quote was costed with are reported, so the developer is told before costing again.
     */
    static Restored restore(QuoteInputsV1 inputs, Map<FacilityId, FacilityState> live) {
        try {
            var snapshotValues = new HashMap<FacilityId, FacilityState>();
            inputs.facilities().forEach(values -> snapshotValues.put(new FacilityId(UUID.fromString(values.id())), state(values)));
            var changed = new ArrayList<FacilityId>();
            var gone = new ArrayList<FacilityId>();
            snapshotValues.forEach((id, quoted) -> {
                var now = live.get(id);
                if (now == null) {
                    gone.add(id);
                } else if (!quoted.same(now)) {
                    changed.add(id);
                }
            });
            var config = inputs.config();
            var items = new HashMap<TypeId, ProjectItem>();
            for (var item : inputs.items()) {
                items.put(new TypeId(item.type()), new ProjectItem(new TypeId(item.type()),
                        enumOf(BlueprintSource.class, item.blueprintSource()), item.me(), item.te(), item.blueprintCostPerRun(),
                        existing(item.facility(), gone), policy(item.policy()), decryptor(item.decryptor())));
            }
            var prices = new HashMap<TypeId, PlanPrice>();
            var typed = new HashSet<TypeId>();
            inputs.prices().forEach(price -> {
                prices.put(new TypeId(price.type()), new PlanPrice(price.sell(), price.buy(), price.asOf()));
                if (price.typed()) {
                    typed.add(new TypeId(price.type()));
                }
            });
            var restoredConfig = new ProjectConfig(
                    new ProjectSettings(config.iskPerHour(), config.iskPerCubicMeter(), config.contractFee(),
                            enumOf(QuoteMode.class, config.quoteMode()), config.marginPercent(), config.premiumPercent(),
                            config.quoteStep()),
                    enumOf(PriceSide.class, config.priceSide()), policy(config.defaultPolicy()),
                    existing(config.defaultFacility(), gone),
                    new ProjectBuilder(config.builder().industry(), config.builder().advancedIndustry(),
                            config.builder().implantTimePercent(), skillLevels(inputs)),
                    config.buyerName(), config.note());
            var invention = new ProjectInvention(existing(config.researchFacility(), gone), config.inventsByDefault());
            return new Restored(
                    inputs.products().stream().map(product -> new PlanProduct(new TypeId(product.type()), product.quantity())).toList(),
                    new HashSet<>(inputs.boughtParts().stream().map(TypeId::new).toList()), items, prices, typed, restoredConfig, invention,
                    changed, gone);
        } catch (RuntimeException e) {
            throw new UnreadableDocumentException("A stored quote's inputs cannot be restored", e);
        }
    }

    private static List<QuoteInputsV1.Skill> skills(ProjectBuilder builder) {
        return new TreeSet<>(builder.skillLevels().keySet().stream().map(TypeId::value).toList()).stream()
                .map(skill -> new QuoteInputsV1.Skill(skill, builder.level(new TypeId(skill)))).toList();
    }

    /**
     * The builder's skills as the quote has them. An older quote kept them on its items, where two items could hold different levels of one skill: the
     * higher one is taken, as the migration of the projects' own rows does.
     */
    private static Map<TypeId, Integer> skillLevels(QuoteInputsV1 inputs) {
        var levels = new HashMap<TypeId, Integer>();
        Stream.concat(inputs.config().builder().skills().stream(), inputs.items().stream().flatMap(item -> item.skills().stream()))
                .forEach(skill -> levels.merge(new TypeId(skill.skill()), skill.level(), Math::max));
        return levels;
    }

    /** The facility as an id, or null if it is gone. */
    private static FacilityId existing(String id, List<FacilityId> gone) {
        if (id == null) {
            return null;
        }
        var facility = new FacilityId(UUID.fromString(id));
        return gone.contains(facility) ? null : facility;
    }

    private static boolean sameValues(FacilityTerms one, FacilityTerms other) {
        return one.structureMaterialPercent().compareTo(other.structureMaterialPercent()) == 0
                && one.rigMaterialPercent().compareTo(other.rigMaterialPercent()) == 0
                && one.structureTimePercent().compareTo(other.structureTimePercent()) == 0
                && one.rigTimePercent().compareTo(other.rigTimePercent()) == 0
                && one.structureCostPercent().compareTo(other.structureCostPercent()) == 0
                && one.systemCostIndexPercent().compareTo(other.systemCostIndexPercent()) == 0
                && one.taxPercent().compareTo(other.taxPercent()) == 0
                && one.sccSurchargePercent().compareTo(other.sccSurchargePercent()) == 0;
    }

    private static FacilityState state(QuoteInputsV1.FacilityValues values) {
        return new FacilityState(new FacilityTerms(values.structureMaterialPercent(), values.rigMaterialPercent(),
                values.structureTimePercent(), values.rigTimePercent(), values.structureCostPercent(), values.systemCostIndexPercent(),
                values.taxPercent(), values.sccSurchargePercent()), values.rigTypeIds(), values.securityBand(), values.manufactures(),
                values.capitalsTaxPercent(), values.superCapitalsTaxPercent(), values.manufacturingIndexMissing(),
                values.research() == null ? null
                        : new ResearchState(activity(values.research().copying()), activity(values.research().invention())));
    }

    private static ActivityState activity(QuoteInputsV1.Activity values) {
        return new ActivityState(values.offered(), values.indexMissing(), new FacilityTerms(BigDecimal.ZERO, BigDecimal.ZERO,
                values.structureTimePercent(), values.rigTimePercent(), values.structureCostPercent(), values.systemCostIndexPercent(),
                values.taxPercent(), values.sccSurchargePercent(), values.rigCostPercent()));
    }

    private static QuoteInputsV1.Research research(ResearchState state) {
        return state == null ? null : new QuoteInputsV1.Research(activity(state.copying()), activity(state.invention()));
    }

    private static QuoteInputsV1.Activity activity(ActivityState state) {
        var terms = state.terms();
        return new QuoteInputsV1.Activity(state.offered(), state.indexMissing(), terms.structureTimePercent(), terms.rigTimePercent(),
                terms.structureCostPercent(), terms.rigCostPercent(), terms.systemCostIndexPercent(), terms.taxPercent(),
                terms.sccSurchargePercent());
    }

    /** A decryptor choice as the snapshot writes it: {@code cheapest}, {@code none}, or the chosen decryptor's type id. */
    private static String decryptor(DecryptorChoice choice) {
        if (choice == null) {
            return null;
        }
        return choice.kind() == DecryptorChoice.Kind.CHOSEN ? String.valueOf(choice.decryptor().value()) : name(choice.kind());
    }

    private static DecryptorChoice decryptor(String stored) {
        if (stored == null) {
            return null;
        }
        return switch (stored) {
            case "cheapest" -> DecryptorChoice.CHEAPEST;
            case "none" -> DecryptorChoice.NONE;
            default -> DecryptorChoice.chosen(new TypeId(Integer.parseInt(stored)));
        };
    }

    private static QuoteInputsV1.Policy policy(SplitPolicy policy) {
        return policy == null ? null : new QuoteInputsV1.Policy(name(policy.strategy()), policy.maxJobSeconds());
    }

    private static SplitPolicy policy(QuoteInputsV1.Policy policy) {
        return policy == null ? null : new SplitPolicy(enumOf(SplitStrategy.class, policy.strategy()), policy.maxJobSeconds());
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String stored) {
        return Enum.valueOf(type, stored.toUpperCase(Locale.ROOT));
    }
}
