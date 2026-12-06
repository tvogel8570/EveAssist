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

    private static ProjectItemOffer withTerms(TypeId type, Set<TypeId> built, java.util.Map<TypeId, ProjectItemOffer.BuildTerms> terms) {
        return new ProjectItemOffer(type, 1, Set.of(), built, BigDecimal.TEN, null, terms);
    }

    @Test
    void anItemTakesItsOwnTermsAndASharedPartTakesTheDearerOfTheTwo() {
        var contractCopy = new ProjectItemOffer.BuildTerms(0, 0, new BigDecimal("200"));
        var original = new ProjectItemOffer.BuildTerms(10, 20, BigDecimal.ZERO);
        var offers = List.of(
                withTerms(SHIP, Set.of(HULL), java.util.Map.of(SHIP, original, HULL, original)),
                withTerms(OTHER_SHIP, Set.of(HULL), java.util.Map.of(OTHER_SHIP, contractCopy, HULL, contractCopy)));

        var terms = ProjectEditing.termsForAll(offers, Set.of());

        assertThat(terms).containsEntry(SHIP, original).containsEntry(OTHER_SHIP, contractCopy);
        assertThat(terms).as("the part is built for both, at the dearer terms").containsEntry(HULL, contractCopy);
    }

    @Test
    void aBoughtPartAndAnItemThatIsAlsoAPartOfAnotherHaveNoTermsOfTheOthers() {
        var cheap = new ProjectItemOffer.BuildTerms(10, 20, BigDecimal.ZERO);
        var dear = new ProjectItemOffer.BuildTerms(2, 4, new BigDecimal("5"));
        var offers = List.of(
                withTerms(SHIP, Set.of(SENSORS, HULL), java.util.Map.of(SHIP, cheap, SENSORS, dear, OTHER_SHIP, dear)),
                withTerms(OTHER_SHIP, Set.of(), java.util.Map.of(OTHER_SHIP, cheap)));

        var terms = ProjectEditing.termsForAll(offers, Set.of(SENSORS));

        assertThat(terms).doesNotContainKey(SENSORS).containsEntry(OTHER_SHIP, cheap);
    }
}
