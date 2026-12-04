package com.eveassist.industry.internal.facility.web;

import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityValues;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.industry.internal.facility.domain.TypedValues;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.util.MultiValueMap;

/**
 * The facility form as it was sent, kept as typed so that a refused form, or a part of it drawn again, shows what the user
 * typed. {@link #values()} reads it, and refuses a value that is not one with an {@link IllegalArgumentException}.
 *
 * <p>The fields: {@code structure} is an SDE type id, {@code npc_station}, {@code upwell_no_bonus}, or empty for not said;
 * {@code index-<activity>} is an activity's cost index by its ESI name, empty for none (a gap); {@code tax-<category>} a
 * tax, empty for none; {@code service} and {@code rig} repeat. A typed percent left empty is 0, and the SCC surcharge 4
 * (CCP's rate).
 */
record FacilityForm(
        String name, String structure, boolean structureBonusesTyped, String structureMaterialPercent, String structureTimePercent,
        String structureCostPercent, String rigMaterialPercent, String rigTimePercent, String sccSurchargePercent,
        String solarSystemId, String securityBand, Map<IndustryActivity, String> indices, Map<TaxCategory, String> taxes,
        Set<FacilityService> services, List<String> rigs) {

    static final String NPC_STATION = "npc_station";
    static final String OTHER_UPWELL = "upwell_no_bonus";
    static final String SCC_SURCHARGE = "4";

    FacilityForm {
        indices = Collections.unmodifiableMap(new EnumMap<>(indices.isEmpty() ? new EnumMap<>(IndustryActivity.class) : indices));
        taxes = Collections.unmodifiableMap(new EnumMap<>(taxes.isEmpty() ? new EnumMap<>(TaxCategory.class) : taxes));
        services = services.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(services));
        rigs = List.copyOf(rigs);
    }

    /** A new facility: nothing typed but the SCC surcharge. */
    static FacilityForm empty() {
        return new FacilityForm("", "", false, "0", "0", "0", "0", "0", SCC_SURCHARGE, "", "", Map.of(), Map.of(), Set.of(), List.of());
    }

    static FacilityForm of(FacilityOverview facility) {
        var indices = new EnumMap<IndustryActivity, String>(IndustryActivity.class);
        facility.indices().forEach((activity, percent) -> indices.put(activity, plain(percent)));
        var taxes = new EnumMap<TaxCategory, String>(TaxCategory.class);
        facility.taxes().forEach((category, percent) -> taxes.put(category, plain(percent)));
        var typed = facility.typed();
        return new FacilityForm(facility.name(), key(facility.structure()), facility.structureBonusesTyped(),
                plain(typed.structureMaterialPercent()), plain(typed.structureTimePercent()), plain(typed.structureCostPercent()),
                plain(typed.rigMaterialPercent()), plain(typed.rigTimePercent()), plain(typed.sccSurchargePercent()),
                facility.solarSystemId() == null ? "" : facility.solarSystemId().toString(), bandKey(facility.securityBand()),
                indices, taxes, facility.services(), facility.rigs().stream().map(rig -> String.valueOf(rig.value())).toList());
    }

    static FacilityForm of(MultiValueMap<String, String> sent) {
        var indices = new EnumMap<IndustryActivity, String>(IndustryActivity.class);
        for (var activity : IndustryActivity.values()) {
            indices.put(activity, text(sent, "index-" + activity.esiName()));
        }
        var taxes = new EnumMap<TaxCategory, String>(TaxCategory.class);
        for (var category : TaxCategory.values()) {
            taxes.put(category, text(sent, "tax-" + category.key()));
        }
        var services = EnumSet.noneOf(FacilityService.class);
        for (var key : sent.getOrDefault("service", List.of())) {
            services.add(FacilityService.ofKey(key).orElseThrow(() -> new IllegalArgumentException("No service is called " + key)));
        }
        var rigs = new ArrayList<String>();
        for (var rig : sent.getOrDefault("rig", List.of())) {
            if (rig != null && !rig.isBlank()) {
                rigs.add(rig.strip());
            }
        }
        return new FacilityForm(text(sent, "name"), text(sent, "structure"), "true".equals(sent.getFirst("structureBonusesTyped")),
                text(sent, "structureMaterialPercent"), text(sent, "structureTimePercent"), text(sent, "structureCostPercent"),
                text(sent, "rigMaterialPercent"), text(sent, "rigTimePercent"), text(sent, "sccSurchargePercent"),
                text(sent, "solarSystemId"), text(sent, "securityBand"), indices, taxes, services, rigs);
    }

    /** The same form in another solar system, or in none; the band is then the system's, so the typed one is dropped. */
    FacilityForm inSystem(Integer system, Map<IndustryActivity, BigDecimal> systemIndices) {
        var moved = new EnumMap<IndustryActivity, String>(IndustryActivity.class);
        moved.putAll(indices);
        systemIndices.forEach((activity, percent) -> moved.put(activity, plain(percent)));
        return new FacilityForm(name, structure, structureBonusesTyped, structureMaterialPercent, structureTimePercent,
                structureCostPercent, rigMaterialPercent, rigTimePercent, sccSurchargePercent,
                system == null ? "" : system.toString(), system == null ? securityBand : "", moved, taxes, services, rigs);
    }

    /** The form for working out the summary, which does not need the name: one not typed yet stands in as a dash. */
    FacilityForm forSummary() {
        var stripped = name.strip();
        return stripped.isEmpty() || stripped.length() > FacilityValues.MAX_NAME_LENGTH
                ? new FacilityForm("-", structure, structureBonusesTyped, structureMaterialPercent, structureTimePercent,
                        structureCostPercent, rigMaterialPercent, rigTimePercent, sccSurchargePercent, solarSystemId, securityBand,
                        indices, taxes, services, rigs)
                : this;
    }

    FacilityValues values() {
        var system = system();
        var indexValues = new EnumMap<IndustryActivity, BigDecimal>(IndustryActivity.class);
        indices.forEach((activity, text) -> {
            if (!text.isBlank()) {
                indexValues.put(activity, new BigDecimal(text.strip()));
            }
        });
        var taxValues = new EnumMap<TaxCategory, BigDecimal>(TaxCategory.class);
        taxes.forEach((category, text) -> {
            if (!text.isBlank()) {
                taxValues.put(category, new BigDecimal(text.strip()));
            }
        });
        var typed = new TypedValues(percent(structureMaterialPercent, "0"), percent(rigMaterialPercent, "0"),
                percent(structureTimePercent, "0"), percent(rigTimePercent, "0"), percent(structureCostPercent, "0"),
                percent(sccSurchargePercent, SCC_SURCHARGE));
        return new FacilityValues(name, structureValue(), typed, structureBonusesTyped, system,
                system == null ? band() : null, indexValues, rigs.stream().map(rig -> new TypeId(Integer.parseInt(rig))).toList(),
                taxValues, services);
    }

    FacilityStructure structureValue() {
        if (structure.isBlank()) {
            return null;
        }
        return switch (structure) {
            case NPC_STATION -> FacilityStructure.NPC_STATION;
            case OTHER_UPWELL -> FacilityStructure.OTHER_UPWELL;
            default -> new FacilityStructure.Upwell(new TypeId(Integer.parseInt(structure)));
        };
    }

    Integer system() {
        return solarSystemId.isBlank() ? null : Integer.valueOf(solarSystemId);
    }

    /** The band typed for a facility in no system, or null. */
    SecurityBand band() {
        return securityBand.isBlank() ? null : SecurityBand.valueOf(securityBand.toUpperCase(Locale.ROOT));
    }

    /** Whether typed rig values are kept from before rigs were listed: they count for manufacturing while no rig is. */
    public boolean typedRigs() {
        return !isZero(rigMaterialPercent) || !isZero(rigTimePercent);
    }

    private static boolean isZero(String text) {
        try {
            return text.isBlank() || new BigDecimal(text.strip()).signum() == 0;
        } catch (NumberFormatException notANumber) {
            return false;
        }
    }

    /** The rig in a slot (from 0), or empty. */
    public String rig(int slot) {
        return slot < rigs.size() ? rigs.get(slot) : "";
    }

    static String key(FacilityStructure structure) {
        return switch (structure) {
            case null -> "";
            case FacilityStructure.NpcStation ignored -> NPC_STATION;
            case FacilityStructure.OtherUpwell ignored -> OTHER_UPWELL;
            case FacilityStructure.Upwell upwell -> String.valueOf(upwell.type().value());
        };
    }

    static String bandKey(SecurityBand band) {
        return band == null ? "" : band.name().toLowerCase(Locale.ROOT);
    }

    static String plain(BigDecimal percent) {
        return percent.stripTrailingZeros().toPlainString();
    }

    private static BigDecimal percent(String text, String empty) {
        return new BigDecimal(text.isBlank() ? empty : text.strip());
    }

    private static String text(MultiValueMap<String, String> sent, String field) {
        var value = sent.getFirst(field);
        return value == null ? "" : value;
    }
}
