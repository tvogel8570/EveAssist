package com.eveassist.industry.internal.project.quote.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * The lines of a quote as its buyer gets them: each product's share of the total, at the price basis and prices frozen in the
 * quote (see {@link LinePrices}). The shareable text and the account's export both show these.
 */
@Component
@ReadsNoAccountData
public class QuoteLines {

    /** The lines, and whether they had to be priced alike because a product had no market price. */
    public record Priced(List<QuoteFacts.Line> lines, boolean evenly) {
    }

    private final ProjectRecipes recipes;

    QuoteLines(ProjectRecipes recipes) {
        this.recipes = recipes;
    }

    public Priced of(BigDecimal total, QuoteInputsV1 inputs) {
        var side = PriceSide.valueOf(inputs.config().priceSide().toUpperCase(Locale.ROOT));
        var products = inputs.products().stream().map(product -> {
            var price = inputs.prices().stream().filter(frozen -> frozen.type() == product.type()).findFirst()
                    .flatMap(frozen -> side.unitPrice(frozen.sell(), frozen.buy())).orElse(null);
            return new LinePrices.Product(recipes.name(new TypeId(product.type())), product.quantity(), price);
        }).toList();
        var priced = LinePrices.of(total, products);
        return new Priced(priced.lines(), priced.evenly());
    }
}
