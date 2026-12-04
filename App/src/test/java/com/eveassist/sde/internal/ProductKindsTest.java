package com.eveassist.sde.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.ProductClass;
import com.eveassist.sde.TechLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** With the real SDE's ids. */
class ProductKindsTest {

    /** A type that is not a Polarized weapon. */
    private static final int OTHER_TYPE = 1;

    @ParameterizedTest(name = "meta group {0} is level {1}")
    @CsvSource({
            "1, ONE", "3, ONE", "4, ONE", "15, ONE", "19, ONE", "52, ONE", "54, ONE",
            "2, TWO", "53, TWO",
            "14, THREE"})
    void onlyInventedAndTierThreeItemsDifferFromLevelOne(int metaGroup, TechLevel level) {
        assertThat(ProductKinds.techLevel(metaGroup)).isEqualTo(level);
    }

    @Test
    void anItemWithNoMetaGroupIsLevelOne() {
        assertThat(ProductKinds.techLevel(null)).isEqualTo(TechLevel.ONE);
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource({
            "30, 6, Titan", "485, 6, Dreadnought", "513, 6, Freighter", "547, 6, Carrier", "659, 6, Supercarrier",
            "883, 6, Capital Industrial Ship", "902, 6, Jump Freighter", "1538, 6, Force Auxiliary",
            "4594, 6, Lancer Dreadnought", "5120, 6, Command Carrier"})
    void capitalShips(int group, int category, String name) {
        assertThat(ProductKinds.productClass(OTHER_TYPE, group, category)).isEqualTo(ProductClass.CAPITAL_SHIP);
    }

    /** Known by id: the SDE puts them in the ordinary weapon groups. */
    @ParameterizedTest(name = "{0} is a Polarized weapon")
    @CsvSource({
            "34272, 53", "34274, 53", "34276, 53", "34278, 74", "34280, 74", "34282, 74",
            "34284, 55", "34286, 55", "34288, 55", "34290, 507", "34292, 771", "34294, 508"})
    void polarizedWeapons(int type, int group) {
        assertThat(ProductKinds.productClass(type, group, 7)).isEqualTo(ProductClass.POLARIZED_WEAPON);
    }

    @Test
    void anotherWeaponOfTheSameGroupIsNot() {
        // Small Focused Pulse Laser II
        assertThat(ProductKinds.productClass(3041, 53, 7)).isEqualTo(ProductClass.OTHER);
    }

    /** Being built from capital parts does not make a ship a capital: some Tech II ships are. */
    @ParameterizedTest(name = "{2} is {3}")
    @CsvSource({
            "873, 17, Capital Construction Components, CAPITAL_PART",
            "913, 17, Advanced Capital Construction Components, CAPITAL_PART",
            "1657, 65, Citadel, STRUCTURE",
            "1404, 65, Engineering Complex, STRUCTURE",
            "1860, 66, Structure Engineering Rig, OTHER",
            "898, 6, Black Ops, OTHER",
            "900, 6, Marauder, OTHER",
            "941, 6, Industrial Command Ship, OTHER",
            "1706, 7, Capital Sensor Array, OTHER"})
    void theOtherClasses(int group, int category, String name, ProductClass expected) {
        assertThat(ProductKinds.productClass(OTHER_TYPE, group, category)).isEqualTo(expected);
    }
}
