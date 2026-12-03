package com.eveassist.industry.internal.facility.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.facility.domain.ActivityTermsRules;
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
            var index = activity == IndustryActivity.MANUFACTURING
                    ? facility.terms().systemCostIndexPercent() : facility.indices().get(activity);
            if (index == null) {
                return new ActivityTerms.MissingIndex(activity);
            }
            var category = TaxCategory.of(activity, manufacturingClass(product), reaction);
            var tax = category == TaxCategory.MANUFACTURING
                    ? facility.terms().taxPercent() : facility.taxes().getOrDefault(category, BigDecimal.ZERO);
            var structure = facility.structure() instanceof FacilityStructure.Upwell upwell
                    ? sde.industryStructure(upwell.type()).orElse(null) : null;
            var rigs = facility.rigs().stream().flatMap(rig -> sde.rig(rig).stream()).toList();
            var band = facility.solarSystemId() == null ? facility.securityBand()
                    : sde.solarSystem(facility.solarSystemId()).map(system -> system.band()).orElse(null);
            return new ActivityTerms.Ready(ActivityTermsRules.terms(activity, facility.terms(), structure, rigs, band,
                    filter -> sde.covers(filter, product), index, tax));
        });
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
