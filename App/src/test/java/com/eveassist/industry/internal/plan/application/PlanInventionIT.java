package com.eveassist.industry.internal.plan.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.market.JitaQuote;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * How a plan costs an invented item (decision P1 of documentation/architecture/invention-in-plans-and-projects.md), worked by
 * hand on the test SDE's Zeta Freighter: 5 Tritanium a run, 1 a run, its blueprint invented from the Zeta Drone's (no NPC sells
 * it, so its copy is bought from contracts; chance 30%, 1 run, 2 of each datacore) or the Test Hauler's (NPCs sell the original,
 * so its copy costs a plan nothing; chance 25%, 3 runs, 8 of the first datacore). Skills at V make the chance x 1.458333: 0.4375
 * and 0.364583. The Accelerant: chance x 1.2, +1 run, ME +2, TE +10. The copy is ME 2 / TE 4 plus the decryptor's, and each
 * copy's runs are one job: at ME 2 one run takes ceil(4.9) = 5 Tritanium, and at ME 4, two runs ceil(9.6) = 10 and one ceil(4.8) = 5.
 * The plan buys whole attempts, and its total leaves out the attempts past the expected ones, at what an attempt's inputs cost (the
 * invention credit, the developer, 2026-12-06).
 */
class PlanInventionIT extends IntegrationTest {

    private static final TypeId FREIGHTER = new TypeId(1020);
    private static final TypeId INTERCEPTOR = new TypeId(1023);
    private static final TypeId TRITANIUM = new TypeId(34);
    private static final TypeId DATACORE = new TypeId(4001);
    private static final TypeId OTHER_DATACORE = new TypeId(4002);
    private static final TypeId ACCELERANT = new TypeId(4101);
    private static final TypeId DRONE_BLUEPRINT = new TypeId(2022);
    private static final TypeId HAULER_BLUEPRINT = new TypeId(2001);

    @Autowired
    PlanEditing editing;

    @Autowired
    PlanEntry entry;

    private static JitaQuote quote(TypeId type, String price) {
        return new JitaQuote(type, new BigDecimal(price), new BigDecimal(price), Instant.now());
    }

    /** Tritanium at 5, the datacores at 100,000 and 50,000, the Accelerant at that price, and the drone's copy at 10 a run if any. */
    private static Map<TypeId, JitaQuote> prices(String accelerant, boolean droneCopy) {
        var prices = new HashMap<TypeId, JitaQuote>(Map.of(TRITANIUM, quote(TRITANIUM, "5"), DATACORE, quote(DATACORE, "100000"),
                OTHER_DATACORE, quote(OTHER_DATACORE, "50000"), ACCELERANT, quote(ACCELERANT, accelerant)));
        if (droneCopy) {
            prices.put(DRONE_BLUEPRINT, quote(DRONE_BLUEPRINT, "10"));
        }
        return prices;
    }

    private PlanDetails plan(TypeId product, long quantity, Map<TypeId, JitaQuote> prices) {
        var viewer = viewerFor(newSub());
        var id = editing.create(viewer, new CreatePlanCommand("Invented"));
        editing.addProduct(viewer, new AddProductCommand(id, product, quantity), prices);
        return entry.open(viewer, id);
    }

    private static PlanRunLine run(PlanDetails plan, TypeId type) {
        return plan.runs().stream().filter(line -> line.typeId() == type.value()).findFirst().orElseThrow();
    }

    private static Map<Integer, Long> bought(PlanDetails plan) {
        var quantities = new HashMap<Integer, Long>();
        plan.bought().forEach(line -> quantities.put(line.typeId(), line.quantity()));
        return quantities;
    }

    /**
     * Three Freighters with the Accelerant at 10: copies of 2 runs at chance 0.525, so 3 / 1.05 = 2.86, 3 whole attempts, and 2
     * jobs (2 runs and 1): 10 + 5 = 15 Tritanium. The attempts buy 6 and 6 datacores, 3 Accelerants and 3 runs of the drone's
     * copy: 75 + 600,000 + 300,000 + 30 + 30 = 900,135 bought. An attempt's inputs cost 300,020, and 3 - 2.857 = 0.143 attempts of
     * them are credited: 42,860, so the total is 857,275. Without a decryptor it would be 7 attempts (3 / 0.4375 = 6.86) and 3 jobs:
     * 75 + 1,400,000 + 700,000 + 70 = 2,100,145 bought, less 0.143 x 300,010 = 42,858.57: 2,057,286.43, so the plan takes the
     * Accelerant.
     */
    @Test
    void anInventedItemIsBuiltFromWholeAttemptsWithTheDecryptorThatMakesThePlanCheapest() {
        var plan = plan(FREIGHTER, 3, prices("10", true));

        var freighter = run(plan, FREIGHTER);
        assertThat(freighter.invented()).isTrue();
        assertThat(freighter.decryptor()).isEqualTo("Accelerant Decryptor");
        assertThat(freighter.attempts()).isEqualTo(3);
        assertThat(freighter.copies()).isEqualTo(2);
        assertThat(freighter.runs()).isEqualTo(3);
        assertThat(bought(plan)).containsEntry(TRITANIUM.value(), 15L).containsEntry(DATACORE.value(), 6L)
                .containsEntry(OTHER_DATACORE.value(), 6L).containsEntry(ACCELERANT.value(), 3L)
                .containsEntry(DRONE_BLUEPRINT.value(), 3L);
        assertThat(plan.inventionCredit()).isEqualByComparingTo("42860");
        assertThat(plan.totalCost()).isEqualByComparingTo("857275");
        assertThat(plan.unpricedLines()).isZero();
    }

    /**
     * With the Accelerant at 2,000,000 it would be 6,900,105 less 0.143 x 2,300,010 = 328,572.86: 6,571,532.14, so the plan takes
     * none: 7 attempts, 3 jobs, 2,057,286.43.
     */
    @Test
    void aDecryptorThatDoesNotPayIsLeftOut() {
        var plan = plan(FREIGHTER, 3, prices("2000000", true));

        var freighter = run(plan, FREIGHTER);
        assertThat(freighter.decryptor()).isNull();
        assertThat(freighter.attempts()).isEqualTo(7);
        assertThat(freighter.copies()).isEqualTo(3);
        assertThat(bought(plan)).containsEntry(TRITANIUM.value(), 15L).containsEntry(DATACORE.value(), 14L)
                .containsEntry(DRONE_BLUEPRINT.value(), 7L).doesNotContainKey(ACCELERANT.value());
        assertThat(plan.totalCost()).isEqualByComparingTo("2057286.43");
    }

    /** 30 Freighters without a decryptor: 30 jobs of one run at 5 Tritanium is 150, where one job of 30 runs would be ceil(147) = 147. */
    @Test
    void eachCopyIsOneJobAndItsMaterialsAreRoundedUpOnTheirOwn() {
        var plan = plan(FREIGHTER, 30, prices("2000000", true));

        var freighter = run(plan, FREIGHTER);
        assertThat(freighter.copies()).isEqualTo(30);
        // 30 / 0.4375 = 68.57
        assertThat(freighter.attempts()).isEqualTo(69);
        assertThat(bought(plan)).containsEntry(TRITANIUM.value(), 150L);
    }

    /** 7 Freighters without a decryptor are exactly 7 / 0.4375 = 16 attempts, not 17, and none of them is credited. */
    @Test
    void anExpectationThatIsAWholeNumberIsNotRoundedUpPastIt() {
        var plan = plan(FREIGHTER, 7, prices("2000000", true));

        assertThat(run(plan, FREIGHTER).attempts()).isEqualTo(16);
        assertThat(plan.inventionCredit()).isZero();
        assertThat(plan.totalCost()).isEqualByComparingTo("4800335");
    }

    /**
     * Without a contract for the drone's copy, the hauler's is used, copied from the original NPCs sell, which costs a plan
     * nothing and so is not bought. With the Accelerant at 10: chance 0.4375, 4 runs, so 3 / 1.75 = 1.71, 2 attempts and one job
     * of 3 runs at ME 4: ceil(14.4) = 15 Tritanium, 16 datacores and 2 Accelerants: 75 + 1,600,000 + 20 = 1,600,095 bought, less
     * 2 - 1.714 = 0.286 attempts of 800,010: 228,574.29, so 1,371,520.71. Without it: 3 / 1.09375 = 2.74, 3 attempts, 24
     * datacores: 2,400,075 less 0.257 x 800,000 = 205,714.29, 2,194,360.71.
     */
    @Test
    void aTechOneCopyCopiedFromAnOriginalNpcsSellIsNotBought() {
        var plan = plan(FREIGHTER, 3, prices("10", false));

        var freighter = run(plan, FREIGHTER);
        assertThat(freighter.decryptor()).isEqualTo("Accelerant Decryptor");
        assertThat(freighter.attempts()).isEqualTo(2);
        assertThat(freighter.copies()).isEqualTo(1);
        assertThat(bought(plan)).containsEntry(TRITANIUM.value(), 15L).containsEntry(DATACORE.value(), 16L)
                .doesNotContainKey(HAULER_BLUEPRINT.value()).doesNotContainKey(DRONE_BLUEPRINT.value());
        assertThat(plan.totalCost()).isEqualByComparingTo("1371520.71");
    }

    /**
     * A decryptor with no price is not a way to build: it would add nothing to the total, and so look cheapest. Without the
     * Accelerant's price the plan uses no decryptor, and everything it buys is priced.
     */
    @Test
    void aDecryptorWithNoPriceIsNotChosen() {
        var prices = new HashMap<>(prices("10", true));
        prices.remove(ACCELERANT);
        var plan = plan(FREIGHTER, 3, prices);

        assertThat(run(plan, FREIGHTER).decryptor()).isNull();
        assertThat(bought(plan)).doesNotContainKey(ACCELERANT.value());
        assertThat(plan.unpricedLines()).isZero();
        assertThat(plan.totalCost()).isEqualByComparingTo("2057286.43");
    }

    /**
     * With no datacore priced, the item is still invented, without a decryptor, and its datacores are listed with no price. With an
     * attempt's cost unknown, nothing is credited.
     */
    @Test
    void unpricedDatacoresAreListedToBuyWithNoPrice() {
        var plan = plan(FREIGHTER, 3, Map.of(TRITANIUM, quote(TRITANIUM, "5"), DRONE_BLUEPRINT, quote(DRONE_BLUEPRINT, "10")));

        var freighter = run(plan, FREIGHTER);
        assertThat(freighter.invented()).isTrue();
        assertThat(freighter.decryptor()).isNull();
        assertThat(plan.bought()).anySatisfy(line -> {
            assertThat(line.typeId()).isEqualTo(DATACORE.value());
            assertThat(line.unitPrice()).isNull();
        });
        assertThat(plan.unpricedLines()).isPositive();
        assertThat(plan.inventionCredit()).isZero();
    }

    /** The Interceptor is invented only from the drone's blueprint: with no contract for its copy it is built as before, at ME 10. */
    @Test
    void anItemWithNoTechOneCopyToBeHadIsBuiltAsBefore() {
        // 3 runs of 20 Tritanium at ME 10, in one job: ceil(54) = 54
        var plan = plan(INTERCEPTOR, 3, prices("10", false));

        var interceptor = run(plan, INTERCEPTOR);
        assertThat(interceptor.invented()).isFalse();
        assertThat(bought(plan)).containsEntry(TRITANIUM.value(), 54L).doesNotContainKey(DATACORE.value());
        assertThat(plan.totalCost()).isEqualByComparingTo("270");
    }
}
