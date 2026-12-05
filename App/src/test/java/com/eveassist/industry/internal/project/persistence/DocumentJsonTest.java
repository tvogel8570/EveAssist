package com.eveassist.industry.internal.project.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.project.costing.application.CostingDocumentV1;
import com.eveassist.industry.internal.project.costing.application.TraceDocumentV1;
import com.eveassist.industry.internal.project.quote.application.QuoteInputsV1;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Documents stored before invention (2026-12-05) lack the fields it added, and still read at format 1. The old JSON is made by writing a
 * document and removing those fields, which is what the records wrote before they had them.
 */
class DocumentJsonTest {

    private static final JsonMapper TREE = JsonMapper.builder().build();

    private static String without(Object document, String... paths) {
        var tree = (ObjectNode) TREE.readTree(DocumentJson.write(document));
        for (var path : paths) {
            var parts = path.split("\\.");
            var nodes = List.of(tree.path(parts[0]));
            if (parts.length == 1) {
                tree.remove(parts[0]);
                continue;
            }
            // an array's every element, or an object
            for (var node : nodes) {
                if (node.isArray()) {
                    node.forEach(element -> ((ObjectNode) element).remove(parts[1]));
                } else {
                    ((ObjectNode) node).remove(parts[1]);
                }
            }
        }
        return tree.toString();
    }

    @Test
    void aQuotesInputsWithoutTheInventionFieldsReadAsBefore() {
        var inputs = new QuoteInputsV1(List.of(new QuoteInputsV1.Product(1001, 2)), List.of(),
                List.of(new QuoteInputsV1.Item(1001, "typed", 10, 20, BigDecimal.ZERO, null, null, List.of(), null)),
                new QuoteInputsV1.Config("sell", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "margin", BigDecimal.TEN, BigDecimal.ZERO,
                        BigDecimal.ONE, null, null, new QuoteInputsV1.Builder(5, 5, BigDecimal.ZERO, List.of()), null, null, null, true),
                List.of(), List.of(new QuoteInputsV1.FacilityValues("f", BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), null, true, BigDecimal.ZERO,
                        BigDecimal.ZERO, false, new QuoteInputsV1.Research(null, null))));
        var json = without(inputs, "items.decryptor", "config.researchFacility", "config.inventsByDefault", "facilities.research");
        assertThat(json).doesNotContain("decryptor", "researchFacility", "inventsByDefault", "research");

        var read = DocumentJson.readInputs(QuoteInputsV1.FORMAT, json);

        assertThat(read.items().getFirst().decryptor()).isNull();
        assertThat(read.config().researchFacility()).isNull();
        assertThat(read.config().inventsByDefault()).isFalse();
        assertThat(read.facilities().getFirst().research()).isNull();
    }

    @Test
    void aCostingAndATraceWithoutTheInventedListsReadAsBefore() {
        var costing = new CostingDocumentV1(new CostingDocumentV1.Provenance(1, "sde", Instant.EPOCH, null, null, null), List.of(),
                BigDecimal.ONE, BigDecimal.ONE, 0, 0, false, null, null, List.of(), List.of(), List.of(), null,
                List.of(new CostingDocumentV1.Invented(1020, 2022, null, BigDecimal.ONE, 1, 2, 4, 1, BigDecimal.ONE, BigDecimal.ONE,
                        BigDecimal.ZERO, BigDecimal.ONE, true, null, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 0, 1)));
        var trace = new TraceDocumentV1(new TraceDocumentV1.Data("dev", "sde", Instant.EPOCH, 1), null, List.of(), List.of(), List.of(),
                List.of(new TraceDocumentV1.Attempt(1020, null, null, 0, 1)));

        var oldCosting = without(costing, "invented");
        var oldTrace = without(trace, "attempts");

        assertThat(oldCosting).doesNotContain("invented");
        assertThat(DocumentJson.readCosting(CostingDocumentV1.FORMAT, oldCosting).invented()).isEmpty();
        assertThat(oldTrace).doesNotContain("attempts");
        assertThat(DocumentJson.readTrace(TraceDocumentV1.FORMAT, oldTrace).attempts()).isEmpty();
        // and what is written now reads back with them
        assertThat(DocumentJson.readCosting(CostingDocumentV1.FORMAT, DocumentJson.write(costing)).invented()).hasSize(1);
        assertThat(DocumentJson.readTrace(TraceDocumentV1.FORMAT, DocumentJson.write(trace)).attempts()).hasSize(1);
    }
}
