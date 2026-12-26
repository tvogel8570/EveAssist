package com.eveassist.sde;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Planetary industry's reads from the SDE, against the invented chain in sde-fixture.sql. */
class SdePlanetaryDataIT extends IntegrationTest {

    private static final TypeId ORE = new TypeId(980001);
    private static final TypeId WATER = new TypeId(980002);
    private static final TypeId SPORE = new TypeId(980003);
    private static final TypeId METAL = new TypeId(980011);
    private static final TypeId LIQUID = new TypeId(980012);
    private static final TypeId ALLOY = new TypeId(980021);

    @Autowired
    SdeService sde;

    @Test
    void aSchematicHasItsOutputItsInputsAndItsCycleTime() {
        var alloy = sde.planetarySchematics().get(ALLOY);

        assertThat(alloy.quantity()).isEqualTo(5);
        assertThat(alloy.cycleSeconds()).isEqualTo(3600);
        assertThat(alloy.inputs()).containsExactly(new RecipeMaterial(METAL, 40), new RecipeMaterial(LIQUID, 40));
    }

    @Test
    void aCommodityHasTheTierOfItsGroupAndItsCustomsValue() {
        assertThat(sde.planetaryCommodities().get(ORE).tier()).isZero();
        assertThat(sde.planetaryCommodities().get(ALLOY).tier()).isEqualTo(2);
        assertThat(sde.planetaryCommodities().get(ALLOY).customsValue()).isEqualByComparingTo("7200");
    }

    @Test
    void theProductsAreWhatIsMadeAndNotTheRawResources() {
        assertThat(sde.planetaryProducts()).contains(METAL, ALLOY, new TypeId(980031)).doesNotContain(ORE, WATER, SPORE);
    }

    @Test
    void aSystemsPlanetsComeFromTheSunOutwardsWithoutItsMoons() {
        assertThat(sde.planetsOf(30000142)).containsExactly(new Planet("Fixture I", new TypeId(980101)),
                new Planet("Fixture II", new TypeId(980102)), new Planet("Fixture III", new TypeId(980103)));
        assertThat(sde.planetsOf(30002187)).isEmpty();
    }

    @Test
    void aPlanetTypeHasWhatItsExtractorsTake() {
        assertThat(sde.planetTypes()).extracting(PlanetType::name, PlanetType::resources).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Planet (Test Rock)", Set.of(ORE, WATER)),
                org.assertj.core.groups.Tuple.tuple("Planet (Test Wet)", Set.of(WATER, SPORE)));
    }
}
