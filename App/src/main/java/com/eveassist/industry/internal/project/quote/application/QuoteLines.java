package com.eveassist.industry.internal.project.quote.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.Project;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.ArrayList;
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

    /** The lines, whether they had to be priced alike because a product had no market price, and the quote's total. */
    public record Priced(List<QuoteFacts.Line> lines, boolean evenly, BigDecimal total) {
    }

    private final ProjectRecipes recipes;

    QuoteLines(ProjectRecipes recipes) {
        this.recipes = recipes;
    }

    /**
     * What a quote of this Draft would come to for its buyer, from the total its costing calculated: the same sharing as
     * {@link #share}, so that the project's page shows what issuing would give.
     */
    public BigDecimal buyerTotal(BigDecimal calculated, Project project) {
        var products = project.products().stream().map(product -> {
            var frozen = project.prices().get(product.type());
            var price = frozen == null ? null : project.config().priceSide().unitPrice(frozen.sell(), frozen.buy()).orElse(null);
            return new LinePrices.Product(recipes.name(product.type()), product.quantity(), price);
        }).toList();
        return LinePrices.of(calculated, products).total();
    }

    /** The prices of a quote that is being issued, from the total the costing arrived at. */
    Priced share(BigDecimal total, QuoteInputsV1 inputs) {
        var shared = LinePrices.of(total, products(inputs));
        return new Priced(shared.lines(), shared.evenly(), shared.total());
    }

    /** The lines of an issued quote, as its buyer got them. */
    public Priced of(BigDecimal total, QuoteInputsV1 inputs) {
        var products = products(inputs);
        var lines = new ArrayList<QuoteFacts.Line>();
        for (int i = 0; i < products.size(); i++) {
            lines.add(LinePrices.line(products.get(i).name(), products.get(i).quantity(), inputs.products().get(i).unitPrice().setScale(2)));
        }
        return new Priced(lines, LinePrices.of(total, products).evenly(), total.setScale(2));
    }

    private List<LinePrices.Product> products(QuoteInputsV1 inputs) {
        var side = PriceSide.valueOf(inputs.config().priceSide().toUpperCase(Locale.ROOT));
        return inputs.products().stream().map(product -> {
            var price = inputs.prices().stream().filter(frozen -> frozen.type() == product.type()).findFirst()
                    .flatMap(frozen -> side.unitPrice(frozen.sell(), frozen.buy())).orElse(null);
            return new LinePrices.Product(recipes.name(new TypeId(product.type())), product.quantity(), price);
        }).toList();
    }
}
