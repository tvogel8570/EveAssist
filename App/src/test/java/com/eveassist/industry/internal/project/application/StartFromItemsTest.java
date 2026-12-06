package com.eveassist.industry.internal.project.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.ProjectItemOffer;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which parts a project started from several analysed items buys: the ones every item that uses them bought. */
class StartFromItemsTest {

    private static final TypeId SHIP = new TypeId(1);
    private static final TypeId OTHER_SHIP = new TypeId(2);
    private static final TypeId HULL = new TypeId(10);
    private static final TypeId SENSORS = new TypeId(11);

    private static ProjectItemOffer offer(TypeId type, Set<TypeId> bought, Set<TypeId> built) {
        return new ProjectItemOffer(type, 1, bought, built, BigDecimal.TEN, null);
    }

    @Test
    void aPartBoughtForOneItemAndBuiltForAnotherStaysBuilt() {
        var bought = ProjectEditing.boughtForAll(List.of(
                offer(SHIP, Set.of(HULL, SENSORS), Set.of()),
                offer(OTHER_SHIP, Set.of(SENSORS), Set.of(HULL))));

        assertThat(bought).containsExactly(SENSORS);
    }

    @Test
    void aPartBoughtForEveryItemThatUsesItIsBought() {
        var bought = ProjectEditing.boughtForAll(List.of(
                offer(SHIP, Set.of(HULL), Set.of()),
                offer(OTHER_SHIP, Set.of(HULL), Set.of())));

        assertThat(bought).containsExactly(HULL);
    }

    @Test
    void anItemOfTheProjectIsNeverBoughtEvenWhenAnotherItemBoughtIt() {
        var bought = ProjectEditing.boughtForAll(List.of(
                offer(SHIP, Set.of(OTHER_SHIP), Set.of()),
                offer(OTHER_SHIP, Set.of(), Set.of())));

        assertThat(bought).isEmpty();
    }

    @Test
    void aQuantityOutsideWhatAProjectHoldsIsRefusedBeforeAnythingIsPriced() {
        for (long quantity : new long[] {0, -1, ProjectItemOffer.MAX_QUANTITY + 1}) {
            var offers = List.of(new ProjectItemOffer(SHIP, quantity, Set.of(), Set.of(), null, null));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> new StartProjectFromItemsCommand("Name", offers))
                    .isInstanceOf(com.eveassist.industry.internal.shared.domain.InvalidQuantityException.class);
        }
        new StartProjectFromItemsCommand("Name", List.of(new ProjectItemOffer(SHIP, ProjectItemOffer.MAX_QUANTITY, Set.of(), Set.of(), null, null)));
    }
}
