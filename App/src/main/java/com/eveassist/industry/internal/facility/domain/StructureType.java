package com.eveassist.industry.internal.facility.domain;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

/**
 * A structure the current facility form lists (until step 3f chooses it from the SDE), and what it gives a manufacturing
 * job, as whole percents: the material bonus, the time
 * bonus and the job fee bonus. The facility form proposes these when a type is chosen, and the user can type over them.
 *
 * <p>The values are the structures' own bonuses and not the rigs': SDE attributes 2600 (materials), 2602 (time) and 2601 (job fee) of
 * Raitaru, Azbel and Sotiyo, which the game's Industry window confirmed for the Azbel ({@code costing-detail.md}, 4.1 and readings G1 to
 * G16). They change with game patches, so this is the one place to change them. An NPC station has no structure bonus.
 *
 * <p>The game's manufacturing plant also fits citadels and refineries (SDE, {@code canFitShipGroup} of the Standup Manufacturing Plant),
 * which are {@code UPWELL_NO_BONUS}. Three faction Fortizars do give a job fee and a time bonus (costing-detail.md, 4.1) and have no type
 * here: their bonuses are typed.
 */
public enum StructureType {
    RAITARU("1", "15", "3", 35825),
    AZBEL("1", "20", "4", 35826),
    SOTIYO("1", "30", "5", 35827),
    /** Refineries: no bonus to manufacturing. The Tatara shortens reactions, which the SDE gives (2026-12-02). */
    ATHANOR("0", "0", "0", 35835),
    TATARA("0", "0", "0", 35836),
    UPWELL_NO_BONUS("0", "0", "0", null),
    NPC_STATION("0", "0", "0", null);

    private final BigDecimal materialPercent;
    private final BigDecimal timePercent;
    private final BigDecimal costPercent;
    private final Integer sdeType;

    StructureType(String materialPercent, String timePercent, String costPercent, Integer sdeType) {
        this.sdeType = sdeType;
        this.materialPercent = new BigDecimal(materialPercent);
        this.timePercent = new BigDecimal(timePercent);
        this.costPercent = new BigDecimal(costPercent);
    }

    public BigDecimal materialPercent() {
        return materialPercent;
    }

    public BigDecimal timePercent() {
        return timePercent;
    }

    /**
     * The SDE type, whose bonuses for the activities besides manufacturing come from the SDE's industry modifier sources;
     * null for a structure the SDE gives none for here (an Upwell structure with no bonus, an NPC station).
     */
    public Integer sdeType() {
        return sdeType;
    }

    public BigDecimal costPercent() {
        return costPercent;
    }

    /** The structure this choice of the current form is. */
    public FacilityStructure structure() {
        return switch (this) {
            case NPC_STATION -> FacilityStructure.NPC_STATION;
            case UPWELL_NO_BONUS -> FacilityStructure.OTHER_UPWELL;
            default -> new FacilityStructure.Upwell(new com.eveassist.sde.TypeId(sdeType));
        };
    }

    /** The choice of the current form for a structure, empty for one it does not list (a citadel). */
    public static Optional<StructureType> of(FacilityStructure structure) {
        if (structure == null) {
            return Optional.empty();
        }
        return switch (structure) {
            case FacilityStructure.NpcStation ignored -> Optional.of(NPC_STATION);
            case FacilityStructure.OtherUpwell ignored -> Optional.of(UPWELL_NO_BONUS);
            case FacilityStructure.Upwell upwell -> java.util.Arrays.stream(values())
                    .filter(type -> type.sdeType != null && type.sdeType == upwell.type().value()).findFirst();
        };
    }

    /** The name the database and the form use: lower case, such as {@code azbel} and {@code npc_station}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The type for a stored or submitted name, or none for nothing or for a name that is not one. */
    public static Optional<StructureType> ofKey(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        for (var type : values()) {
            if (type.key().equals(key.strip())) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
