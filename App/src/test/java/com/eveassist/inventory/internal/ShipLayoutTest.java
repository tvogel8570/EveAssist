package com.eveassist.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.eveassist.inventory.internal.ShipLayout.Fit;
import com.eveassist.inventory.internal.ShipLayout.Hull;
import com.eveassist.inventory.internal.ShipLayout.Part;
import com.eveassist.inventory.internal.ShipLayout.RackKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShipLayoutTest {

    private static final long SHIP = 1;
    private static final int MODULE = 7;
    private static final int CHARGE = 8;
    private static final int DRONE = 18;
    private static final int SUBSYSTEM = 32;

    private static Part part(long id, String flag, String type, int category, long quantity) {
        return new Part(id, SHIP, flag, type.hashCode(), type, null, category, "Category " + category, quantity,
                category == MODULE, 5, 0, 0, 0);
    }

    private static Part module(long id, String flag, String type) {
        return part(id, flag, type, MODULE, 1);
    }

    private static Fit fit(Hull hull, Part... parts) {
        return ShipLayout.of(SHIP, hull, List.of(parts));
    }

    private static ShipLayout.Rack rack(Fit fit, RackKind kind) {
        return fit.racks().stream().filter(r -> r.kind() == kind).findFirst().orElseThrow();
    }

    @Test
    void aChargeSharesItsModulesSlotFlagAndIsShownWithTheModule() {
        var fit = fit(new Hull(3, 0, 0, 0),
                module(10, "HiSlot0", "Blaster"), part(11, "HiSlot0", "Antimatter", CHARGE, 40),
                part(12, "HiSlot1", "Antimatter", CHARGE, 40), module(13, "HiSlot1", "Blaster"),
                module(14, "HiSlot2", "Blaster"));

        var high = rack(fit, RackKind.HIGH);

        // loaded and unloaded blasters are not the same thing to the player, so they are two lines
        assertThat(high.modules()).extracting(ShipLayout.Module::name, ShipLayout.Module::count,
                        ShipLayout.Module::charge, ShipLayout.Module::rounds)
                .containsExactly(tuple("Blaster", 2L, "Antimatter", 80L), tuple("Blaster", 1L, null, 0L));
        assertThat(high.fitted()).isEqualTo(3);
        assertThat(high.empty()).isZero();
    }

    @Test
    void emptySlotsAreCountedAndAnEmptyRackOfTheHullIsStillShown() {
        var fit = fit(new Hull(4, 2, 0, 3), module(10, "HiSlot0", "Blaster"));

        assertThat(fit.slotsUnknown()).isFalse();
        assertThat(fit.racks()).extracting(ShipLayout.Rack::kind, ShipLayout.Rack::max, ShipLayout.Rack::empty)
                .containsExactly(tuple(RackKind.HIGH, 4, 3L), tuple(RackKind.MED, 2, 2L), tuple(RackKind.RIG, 3, 3L));
    }

    @Test
    void aStrategicCruisersSlotsComeFromItsSubsystemsAndSubsystemsHaveNoCount() {
        var offensive = new Part(10, SHIP, "SubSystemSlot0", 1, "Offensive", null, SUBSYSTEM, "Subsystem", 1, true,
                40, 7, 1, 0);
        var core = new Part(11, SHIP, "SubSystemSlot1", 2, "Core", null, SUBSYSTEM, "Subsystem", 1, true, 40, 0, 1, 3);

        var fit = fit(new Hull(0, 0, 0, 3), offensive, core, module(12, "HiSlot0", "Beam"));

        assertThat(rack(fit, RackKind.HIGH).max()).isEqualTo(7);
        assertThat(rack(fit, RackKind.MED).max()).isEqualTo(2);
        assertThat(rack(fit, RackKind.LOW).max()).isEqualTo(3);
        assertThat(rack(fit, RackKind.SUBSYSTEM).max()).isNull();
        assertThat(rack(fit, RackKind.SUBSYSTEM).fitted()).isEqualTo(2);
    }

    @Test
    void aShipWithMoreInARackThanTheHullHasSlotsShowsNoCountsAtAll() {
        // as the real data has it: a Rifter with four high and three low modules, where the SDE says three and four
        var fit = fit(new Hull(3, 3, 4, 3),
                module(10, "HiSlot0", "Gun"), module(11, "HiSlot1", "Gun"), module(12, "HiSlot2", "Gun"),
                module(13, "HiSlot3", "Neutralizer"), module(14, "LoSlot0", "Damage Control"));

        assertThat(fit.slotsUnknown()).isTrue();
        assertThat(fit.racks()).extracting(ShipLayout.Rack::kind, ShipLayout.Rack::max, ShipLayout.Rack::empty)
                .containsExactly(tuple(RackKind.HIGH, null, 0L), tuple(RackKind.LOW, null, 0L));
    }

    @Test
    void theModeOfATacticalDestroyerIsLeftOut() {
        var fit = fit(new Hull(0, 0, 0, 0), part(10, "HiddenModifiers", "Defense Mode", MODULE, 1));

        assertThat(fit.racks()).isEmpty();
        assertThat(fit.holds()).isEmpty();
    }

    @Test
    void holdsComeInOrderWithTheVolumeOfWhatIsDirectlyInThem() {
        var fit = fit(new Hull(0, 0, 0, 0),
                part(10, "Cargo", "Antimatter", CHARGE, 100), part(11, "Cargo", "Antimatter", CHARGE, 50),
                part(12, "SpecializedOreHold", "Veldspar", 25, 10), part(13, "DroneBay", "Hammerhead", DRONE, 5),
                part(14, "SubSystemBay", "Spare", SUBSYSTEM, 1), part(15, "FighterTube0", "Fighter", 87, 6),
                part(16, "FighterTube1", "Fighter", 87, 6));

        assertThat(fit.holds()).extracting(ShipLayout.Hold::flag, ShipLayout.Hold::volume).containsExactly(
                tuple("DroneBay", 25.0), tuple("FighterTube", 60.0), tuple("SpecializedOreHold", 50.0),
                tuple("SubSystemBay", 5.0), tuple("Cargo", 750.0));
        assertThat(fit.holds().getLast().groups().getFirst().lines())
                .extracting(ShipLayout.Line::name, ShipLayout.Line::quantity)
                .containsExactly(tuple("Antimatter", 150L));
        assertThat(fit.racks()).isEmpty();
    }

    @Test
    void aContainerKeepsItsOwnLineWithItsContentsAndAShipInAHoldLeadsToItsPage() {
        var loot = new Part(10, SHIP, "Cargo", 5, "Small Container", "  Loot", 2, "Celestial", 1, true, 1000, 0, 0, 0);
        var other = new Part(11, SHIP, "Cargo", 5, "Small Container", null, 2, "Celestial", 1, true, 1000, 0, 0, 0);
        var scraps = new Part(12, 10, "Unlocked", 6, "Metal Scraps", null, 17, "Commodity", 12, false, 1, 0, 0, 0);
        var frigate = new Part(13, SHIP, "ShipHangar", 7, "Frigate", "Tackle", ShipLayout.SHIP_CATEGORY, "Ship", 1,
                true, 2500, 0, 0, 0);

        var fit = fit(new Hull(0, 0, 0, 0), loot, other, scraps, frigate);

        var cargo = fit.holds().getLast();
        assertThat(cargo.volume()).as("what is in a container takes no room in the hold").isEqualTo(2000);
        var lines = cargo.groups().getFirst().lines();
        assertThat(lines).extracting(ShipLayout.Line::ownName).containsExactly(null, "  Loot");
        assertThat(lines.getLast().contents()).extracting(ShipLayout.Line::name, ShipLayout.Line::quantity)
                .containsExactly(tuple("Metal Scraps", 12L));
        assertThat(fit.holds().getFirst().groups().getFirst().lines()).extracting(ShipLayout.Line::shipId)
                .containsExactly(13L);
    }
}
