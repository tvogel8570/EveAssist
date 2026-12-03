package com.eveassist.industry.internal.facility.domain;

import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.TypeId;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A service a facility offers, which decides the activities it runs: an Upwell structure's service modules, by SDE type,
 * or an NPC station's Factory and Laboratory. Which activities a module enables is not in the SDE, and is taken from the
 * game's names until read (the developer, 2026-12-03): copying under a Research Lab, and capitals needing a shipyard, are
 * to be read. The shipyards are recorded but enable nothing more yet, so that no capital stops being costed on a guess.
 */
public enum FacilityService {
    MANUFACTURING_PLANT(35878, Set.of(IndustryActivity.MANUFACTURING), null),
    RESEARCH_LAB(35891, Set.of(IndustryActivity.RESEARCH_MATERIAL, IndustryActivity.RESEARCH_TIME, IndustryActivity.COPYING), null),
    HYASYODA_RESEARCH_LAB(45550, Set.of(IndustryActivity.RESEARCH_MATERIAL, IndustryActivity.RESEARCH_TIME, IndustryActivity.COPYING), null),
    INVENTION_LAB(35886, Set.of(IndustryActivity.INVENTION), null),
    CAPITAL_SHIPYARD(35881, Set.of(), null),
    SUPERCAPITAL_SHIPYARD(35877, Set.of(), null),
    BIOCHEMICAL_REACTOR(45539, Set.of(IndustryActivity.REACTION), TaxCategory.ReactionKind.BIOCHEMICAL),
    COMPOSITE_REACTOR(45537, Set.of(IndustryActivity.REACTION), TaxCategory.ReactionKind.COMPOSITE),
    HYBRID_REACTOR(45538, Set.of(IndustryActivity.REACTION), TaxCategory.ReactionKind.HYBRID),
    /** An NPC station's Factory: manufacturing (N1). */
    NPC_FACTORY(null, Set.of(IndustryActivity.MANUFACTURING), null),
    /** An NPC station's Laboratory: research, copying and invention (N2 and N3). */
    NPC_LABORATORY(null, Set.of(IndustryActivity.RESEARCH_MATERIAL, IndustryActivity.RESEARCH_TIME, IndustryActivity.COPYING,
            IndustryActivity.INVENTION), null);

    private final Integer module;
    private final Set<IndustryActivity> activities;
    private final TaxCategory.ReactionKind reaction;

    FacilityService(Integer module, Set<IndustryActivity> activities, TaxCategory.ReactionKind reaction) {
        this.module = module;
        this.activities = activities;
        this.reaction = reaction;
    }

    /** The SDE type of an Upwell service module, empty for an NPC station's service. */
    public Optional<TypeId> module() {
        return Optional.ofNullable(module).map(TypeId::new);
    }

    public boolean npcStation() {
        return module == null;
    }

    /** Whether it runs jobs of the activity at all; a reactor only of its kind of reaction. */
    public boolean runs(IndustryActivity activity) {
        return activities.contains(activity);
    }

    /** Whether it runs a job of the activity; for a reaction, only of the reactor's kind. */
    public boolean enables(IndustryActivity activity, TaxCategory.ReactionKind reactionKind) {
        return activities.contains(activity) && (reaction == null || reaction == reactionKind);
    }

    /** The service a facility kept from before services: what lets it manufacture, as it always could. */
    public static FacilityService manufacturingFor(FacilityStructure structure) {
        return structure instanceof FacilityStructure.NpcStation ? NPC_FACTORY : MANUFACTURING_PLANT;
    }

    /** The name the database uses: lower case, such as {@code invention_lab}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<FacilityService> ofKey(String key) {
        for (var service : values()) {
            if (service.key().equals(key)) {
                return Optional.of(service);
            }
        }
        return Optional.empty();
    }
}
