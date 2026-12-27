package com.eveassist.planetary.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.market.MarketHistoryService;
import com.eveassist.planetary.internal.application.ProductRanking;
import com.eveassist.planetary.internal.application.RankedProduct;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The planetary industry page: the product ranking. The fees and filters are in the page's address, so it can be kept or
 * shared, and nothing is saved.
 */
@Controller
@RequestMapping("/planetary")
@PreAuthorize("hasRole('USER')")
class PlanetaryController {

    private static final String FACTORY = "factory";

    private final ProductRanking ranking;

    PlanetaryController(ProductRanking ranking) {
        this.ranking = ranking;
    }

    /**
     * @param tier 1 to 4, or anything else for all tiers
     * @param made a planet type's id, "factory", or anything else for any way of making it
     */
    @GetMapping
    String ranking(Viewer viewer, @RequestParam(defaultValue = "") String tier,
            @RequestParam(defaultValue = "") String made, @RequestParam(required = false) String sales,
            @RequestParam(required = false) String broker, @RequestParam(required = false) String customs, Model model) {
        PlanetaryFees fees;
        try {
            fees = new PlanetaryFees(percent(sales, PlanetaryFees.DEFAULT.salesTaxPercent()),
                    percent(broker, PlanetaryFees.DEFAULT.brokerFeePercent()),
                    percent(customs, PlanetaryFees.DEFAULT.customsTaxPercent()));
        } catch (IllegalArgumentException notFees) {
            fees = PlanetaryFees.DEFAULT;
            model.addAttribute("badFees", true);
        }
        var all = ranking.rank(viewer, fees);
        model.addAttribute("fees", fees);
        model.addAttribute("tier", tier);
        model.addAttribute("made", made);
        model.addAttribute("planetKinds", all.stream().flatMap(product -> product.planetKinds().stream()).distinct()
                .sorted(Comparator.comparing(RankedProduct.PlanetKind::name)).toList());
        model.addAttribute("nothingRead", !all.isEmpty() && all.stream().noneMatch(RankedProduct::read));
        model.addAttribute("products", filtered(all, tier, made));
        model.addAttribute("months", ProductRanking.MONTHS);
        model.addAttribute("unitDays", MarketHistoryService.WINDOW_DAYS);
        return "planetary/ranking";
    }

    private static BigDecimal percent(String typed, BigDecimal otherwise) {
        // a BigDecimal that is not a number throws NumberFormatException, which is an IllegalArgumentException
        return typed == null || typed.isBlank() ? otherwise : new BigDecimal(typed.strip());
    }

    private static List<RankedProduct> filtered(List<RankedProduct> all, String tier, String made) {
        return all.stream()
                .filter(product -> !tier.matches("[1-4]") || product.tier() == Integer.parseInt(tier))
                .filter(product -> {
                    if (made.equals(FACTORY)) {
                        return product.needsFactory();
                    }
                    return !made.matches("\\d{1,9}") || product.planetKinds().stream()
                            .anyMatch(kind -> kind.type().value() == Integer.parseInt(made));
                })
                .toList();
    }
}
