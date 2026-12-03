package com.eveassist.industry.internal.facility.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.facility.domain.ActivityTermsRules;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.IndustryBonus;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.SolarSystem;
import com.eveassist.sde.StructureRig;
import com.eveassist.sde.TypeId;
import com.eveassist.sde.UpwellStructure;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the facility page shows besides the facility's own values: the structures and solar systems to choose from, what a
 * structure can be fitted with, the indices a system already has, and what a job of each activity gets there, worked out
 * from values that are not saved yet with the costing's own rules ({@link ActivityTermsRules}).
 */
@Service
@PrimaryPort
@Transactional(readOnly = true)
public class FacilityPage {

    /** How many solar systems a search lists. */
    public static final int SYSTEM_MATCHES = 10;

    private final FacilityRepository facilities;
    private final SdeService sde;

    FacilityPage(FacilityRepository facilities, SdeService sde) {
        this.facilities = facilities;
        this.sde = sde;
    }

    /** A service the structure can have, with the SDE's name of its module (none for an NPC station's), and whether its band allows it. */
    public record ServiceChoice(FacilityService service, String name, boolean allowed) {
    }

    /** A rig the structure can fit, whether its band allows it, and its bonus for each activity there. */
    public record RigChoice(TypeId type, String name, boolean allowed, List<ActivityEffect> effects) {
    }

    /** A rig's bonus for one activity. */
    public record ActivityEffect(IndustryActivity activity, RigEffect effect) {
    }

    /**
     * What a structure can have.
     *
     * @param known whether the SDE knows the structure, so that its bonuses are its own and not typed
     * @param services the services it can have; for a structure the SDE does not know, every Upwell service module
     * @param rigs the rigs it can fit, empty for a structure the SDE does not know and for an NPC station
     */
    public record Fitting(UpwellStructure known, List<ServiceChoice> services, List<RigChoice> rigs) {

        /** The choice of the rig with this type id as the form sends it, or null for none or one it cannot fit. */
        public RigChoice rig(String type) {
            return rigs.stream().filter(rig -> String.valueOf(rig.type().value()).equals(type)).findFirst().orElse(null);
        }
    }

    /**
     * A rig's bonus for an activity, for one target or for all of it.
     *
     * @param rig the rig's name, or null for the typed rig values of a facility that lists no rig
     * @param target the target filter's name, or null for every job of the activity
     * @param factor the rig's factor for the security band, or null where it cannot be fitted (it then gives nothing)
     */
    public record RigEffect(String rig, String target, BigDecimal factor, BigDecimal material, BigDecimal time, BigDecimal cost) {
    }

    /**
     * What a job of an activity gets at a facility.
     *
     * @param offered whether a service of the facility runs it
     * @param index its cost index, or null where none is typed (a gap)
     * @param typed whether the structure's bonuses are the typed ones
     * @param taxes the tax of each category the activity's jobs fall under
     */
    public record ActivitySummary(IndustryActivity activity, boolean offered, BigDecimal index, boolean typed,
                                  BigDecimal structureMaterial, BigDecimal structureTime, BigDecimal structureCost,
                                  List<RigEffect> rigs, Map<TaxCategory, BigDecimal> taxes) {
    }

    /** The indices the viewer has typed for a system, and how many of their other facilities are in it. */
    public record SystemPlace(SolarSystem system, Map<IndustryActivity, BigDecimal> indices, int otherFacilities) {
    }

    /** The Upwell structures that run industry jobs, by name. */
    public List<UpwellStructure> structures(Viewer viewer) {
        return sde.industryStructures();
    }

    /** The SDE's structure of a facility's, or empty for one that is not an Upwell structure it knows. */
    public Optional<UpwellStructure> structure(Viewer viewer, FacilityStructure structure) {
        return structure instanceof FacilityStructure.Upwell upwell ? sde.industryStructure(upwell.type()) : Optional.empty();
    }

    /**
     * @param band the security band the facility is in, or null when it is not said; it marks what cannot be fitted there
     */
    public Fitting fitting(Viewer viewer, FacilityStructure structure, SecurityBand band) {
        if (structure instanceof FacilityStructure.NpcStation) {
            return new Fitting(null, List.of(new ServiceChoice(FacilityService.NPC_FACTORY, null, true),
                    new ServiceChoice(FacilityService.NPC_LABORATORY, null, true)), List.of());
        }
        var known = structure(viewer, structure).orElse(null);
        var services = new ArrayList<ServiceChoice>();
        for (var service : FacilityService.values()) {
            var module = service.module().flatMap(sde::serviceModule);
            if (module.isEmpty() || known != null && !module.get().fits(known.type(), known.group())) {
                continue;
            }
            services.add(new ServiceChoice(service, module.get().name(), band == null || module.get().allowedIn(band)));
        }
        var rigs = known == null ? List.<RigChoice>of() : sde.rigsFor(known).stream()
                .map(rig -> new RigChoice(rig.type(), rig.name(), band == null || rig.security().in(band) != null,
                        Arrays.stream(IndustryActivity.values()).flatMap(activity -> effects(rig, band, activity).stream()
                                .map(effect -> new ActivityEffect(activity, effect))).toList()))
                .toList();
        return new Fitting(known, services, rigs);
    }

    public Optional<SolarSystem> solarSystem(Viewer viewer, int id) {
        return sde.solarSystem(id);
    }

    /** Systems whose name has the text, those that start with it first. */
    public List<SolarSystem> systems(Viewer viewer, String text) {
        return text == null || text.isBlank() ? List.of() : sde.searchSolarSystems(text.strip(), SYSTEM_MATCHES);
    }

    /** @param except the facility being edited, which is not counted among the others, or null for a new one */
    public Optional<SystemPlace> place(Viewer viewer, int solarSystem, FacilityId except) {
        return sde.solarSystem(solarSystem).map(system -> new SystemPlace(system, facilities.systemIndices(viewer, solarSystem),
                (int) facilities.list(viewer).stream()
                        .filter(facility -> Objects.equals(facility.solarSystemId(), solarSystem) && !facility.id().equals(except))
                        .count()));
    }

    /** What a job of each activity gets at a facility with these values, worked out as the costing does. */
    public List<ActivitySummary> summary(Viewer viewer, FacilityValues values) {
        var structure = structure(viewer, values.structure()).orElse(null);
        boolean typed = structure == null || values.structureBonusesTyped();
        var band = values.solarSystemId() == null ? values.securityBand()
                : sde.solarSystem(values.solarSystemId()).map(SolarSystem::band).orElse(null);
        var rigs = values.rigs().stream().flatMap(rig -> sde.rig(rig).stream()).toList();
        var summary = new ArrayList<ActivitySummary>();
        for (var activity : IndustryActivity.values()) {
            // the structure's own, for every job: a bonus only some products get is a rig's
            var terms = ActivityTermsRules.terms(activity, values.typed(), typed, structure, List.of(), band,
                    Objects::isNull, BigDecimal.ZERO, BigDecimal.ZERO);
            boolean manufacturingTyped = activity == IndustryActivity.MANUFACTURING && typed;
            summary.add(new ActivitySummary(activity, values.services().stream().anyMatch(service -> service.runs(activity)),
                    values.indices().get(activity), manufacturingTyped, terms.structureMaterialPercent(),
                    terms.structureTimePercent(), terms.structureCostPercent(), rigEffects(activity, values, rigs, band),
                    taxes(activity, values)));
        }
        return summary;
    }

    private List<RigEffect> rigEffects(IndustryActivity activity, FacilityValues values, List<StructureRig> rigs, SecurityBand band) {
        var effects = new ArrayList<RigEffect>();
        if (rigs.isEmpty() && activity == IndustryActivity.MANUFACTURING) {
            var typed = values.typed();
            if (typed.rigMaterialPercent().signum() != 0 || typed.rigTimePercent().signum() != 0) {
                effects.add(new RigEffect(null, null, BigDecimal.ONE, typed.rigMaterialPercent(), typed.rigTimePercent(), BigDecimal.ZERO));
            }
            return effects;
        }
        for (var rig : rigs) {
            effects.addAll(effects(rig, band, activity));
        }
        return effects;
    }

    /**
     * A rig's bonus for the activity, one for each target it names, scaled by its factor for the band. With no band, or
     * a band it cannot be fitted in, the factor is null and the percents 0.
     */
    private List<RigEffect> effects(StructureRig rig, SecurityBand band, IndustryActivity activity) {
        var factor = band == null ? null : rig.security().in(band);
        var byTarget = new LinkedHashMap<Integer, BigDecimal[]>();
        for (var bonus : rig.bonuses()) {
            if (bonus.activity() != activity) {
                continue;
            }
            var percents = byTarget.computeIfAbsent(bonus.targetFilter(),
                    target -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            var scaled = factor == null ? BigDecimal.ZERO : bonus.percent().multiply(factor).stripTrailingZeros();
            percents[bonus.kind().ordinal()] = scaled.scale() < 0 ? scaled.setScale(0) : scaled;
        }
        var effects = new ArrayList<RigEffect>();
        byTarget.forEach((target, percents) -> effects.add(new RigEffect(rig.name(),
                target == null ? null : sde.targetFilter(target).map(filter -> filter.name()).orElse(null), factor,
                percents[IndustryBonus.Kind.MATERIAL.ordinal()], percents[IndustryBonus.Kind.TIME.ordinal()],
                percents[IndustryBonus.Kind.COST.ordinal()])));
        return effects;
    }

    private static Map<TaxCategory, BigDecimal> taxes(IndustryActivity activity, FacilityValues values) {
        var categories = switch (activity) {
            case MANUFACTURING -> List.of(TaxCategory.MANUFACTURING, TaxCategory.MANUFACTURING_CAPITALS,
                    TaxCategory.MANUFACTURING_SUPER_CAPITALS);
            case RESEARCH_MATERIAL, RESEARCH_TIME, COPYING -> List.of(TaxCategory.RESEARCH);
            case INVENTION -> List.of(TaxCategory.INVENTION);
            case REACTION -> Arrays.stream(TaxCategory.ReactionKind.values())
                    .map(kind -> TaxCategory.of(activity, null, kind)).toList();
        };
        var taxes = new LinkedHashMap<TaxCategory, BigDecimal>();
        categories.forEach(category -> taxes.put(category, values.taxes().getOrDefault(category, BigDecimal.ZERO)));
        return taxes;
    }
}
