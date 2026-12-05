package com.eveassist.industry.internal.facility.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.ActivityTermsRules;
import java.util.List;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.ProductClass;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.StructureRig;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The terms of one job at one of the viewer's facilities, for any activity and product ({@link ActivityTermsRules}), when
 * one of its services runs it: the
 * structure's and the rigs' bonuses from the SDE, the activity's cost index (the system's when the facility has one, its
 * own otherwise), and the tax of the job's category.
 */
@Service
@PrimaryPort
@Transactional(readOnly = true)
public class FacilityJobTerms {

    /** Titan and Supercarrier: the super capitals, for the tax. */
    private static final Set<Integer> SUPER_CAPITAL_GROUPS = Set.of(30, 659);
    /** The SDE's reaction target filters: Hybrid, Biochemical and Composite Reactions. */
    private static final int HYBRID_REACTIONS = 16;
    private static final int BIOCHEMICAL_REACTIONS = 17;
    private static final int COMPOSITE_REACTIONS = 18;

    private final FacilityRepository facilities;
    private final SdeService sde;

    FacilityJobTerms(FacilityRepository facilities, SdeService sde) {
        this.facilities = facilities;
        this.sde = sde;
    }

    /**
     * @param product what the job makes: for research, copying and invention the blueprint's product, whose filters the
     *        bonuses of those activities do not have
     * @return empty when the viewer has no such facility
     */
    public Optional<ActivityTerms> termsOf(Viewer viewer, FacilityId id, IndustryActivity activity, TypeId product) {
        return forActivity(viewer, id, activity).map(terms -> terms.apply(product));
    }

    /**
     * The terms of every job of the activity at the facility, the facility read once: for costing many products, as an
     * analysis does. Empty when the viewer has no such facility.
     */
    public Optional<java.util.function.Function<TypeId, ActivityTerms>> forActivity(Viewer viewer, FacilityId id,
            IndustryActivity activity) {
        return facilities.find(viewer, id).map(facility -> product -> {
            // a facility that runs no job of the activity does not, whatever the product
            if (facility.services().stream().noneMatch(service -> service.runs(activity))) {
                return new ActivityTerms.NotOffered(activity);
            }
            var reaction = reactionKind(activity, product);
            if (facility.services().stream().noneMatch(service -> service.enables(activity, reaction))) {
                return new ActivityTerms.NotOffered(activity);
            }
            var index = facility.indices().get(activity);
            if (index == null) {
                return new ActivityTerms.MissingIndex(activity);
            }
            var category = TaxCategory.of(activity, manufacturingClass(product), reaction);
            var tax = facility.taxes().getOrDefault(category, BigDecimal.ZERO);
            var structure = structureOf(facility);
            var rigs = facility.rigs().stream().flatMap(rig -> sde.rig(rig).stream()).toList();
            var band = facility.solarSystemId() == null ? facility.securityBand()
                    : sde.solarSystem(facility.solarSystemId()).map(system -> system.band()).orElse(null);
            return new ActivityTerms.Ready(ActivityTermsRules.terms(activity, facility.typed(), structureTyped(facility, structure),
                    structure, rigs, band, filter -> sde.covers(filter, product), index, tax));
        });
    }

    private com.eveassist.sde.UpwellStructure structureOf(FacilityOverview facility) {
        return facility.structure() instanceof FacilityStructure.Upwell upwell ? sde.industryStructure(upwell.type()).orElse(null)
                : null;
    }

    /** Typed where the SDE does not know the structure, or the migration kept the facility typed. */
    private static boolean structureTyped(FacilityOverview facility, com.eveassist.sde.UpwellStructure structure) {
        return structure == null || facility.structureBonusesTyped();
    }

    /**
     * What a manufacturing job at the facility gets whatever the product, for telling a quote that the facility has changed:
     * the structure's bonuses as the costing takes them, the typed rig values, the manufacturing index (0 where there is
     * none, which {@code indexMissing} says), the Manufacturing tax and the SCC surcharge. A rig's bonus depends on the
     * product, so the rigs are compared apart. Empty when the viewer has no such facility.
     */
    public Optional<FacilityTerms> manufacturingBasis(Viewer viewer, FacilityId id) {
        return basis(viewer, id, IndustryActivity.MANUFACTURING);
    }

    /**
     * The same for another activity that is no reaction, such as copying and invention for a research facility: its index, its tax
     * (Research for copying, Invention for invention) and, for research jobs, the rigs' cost bonus as typed.
     */
    public Optional<FacilityTerms> basis(Viewer viewer, FacilityId id, IndustryActivity activity) {
        if (activity == IndustryActivity.REACTION) {
            throw new IllegalArgumentException("A reaction's basis depends on its kind");
        }
        return facilities.find(viewer, id).map(facility -> basis(facility, activity));
    }

    private FacilityTerms basis(FacilityOverview facility, IndustryActivity activity) {
        var structure = structureOf(facility);
        return ActivityTermsRules.terms(activity, facility.typed(), structureTyped(facility, structure),
                structure, List.of(), null, filter -> filter == null,
                facility.indices().getOrDefault(activity, BigDecimal.ZERO),
                facility.taxes().getOrDefault(TaxCategory.of(activity, TaxCategory.ManufacturingClass.ORDINARY, null), BigDecimal.ZERO));
    }

    private TaxCategory.ManufacturingClass manufacturingClass(TypeId product) {
        if (sde.groupOf(product).filter(SUPER_CAPITAL_GROUPS::contains).isPresent()) {
            return TaxCategory.ManufacturingClass.SUPER_CAPITAL;
        }
        return sde.productKind(product).filter(kind -> kind.productClass() == ProductClass.CAPITAL_SHIP).isPresent()
                ? TaxCategory.ManufacturingClass.CAPITAL : TaxCategory.ManufacturingClass.ORDINARY;
    }

    /** Null for a job that is no reaction. Every reaction product's group is in one of the three filters (2026-12-02). */
    private TaxCategory.ReactionKind reactionKind(IndustryActivity activity, TypeId product) {
        if (activity != IndustryActivity.REACTION) {
            return null;
        }
        if (sde.covers(BIOCHEMICAL_REACTIONS, product)) {
            return TaxCategory.ReactionKind.BIOCHEMICAL;
        }
        if (sde.covers(HYBRID_REACTIONS, product)) {
            return TaxCategory.ReactionKind.HYBRID;
        }
        if (sde.covers(COMPOSITE_REACTIONS, product)) {
            return TaxCategory.ReactionKind.COMPOSITE;
        }
        throw new IllegalArgumentException("No reaction filter covers " + product.value());
    }
}
