package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.ProjectItemOffer;
import com.eveassist.industry.internal.analysis.domain.ItemRules;
import com.eveassist.sde.MarketGroup;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PrimaryPort
@Transactional(readOnly = true)
public class AnalysisQueries {

    private final AnalysisRepository analyses;
    private final SdeService sde;
    private final ResultFiltering filtering;

    AnalysisQueries(AnalysisRepository analyses, SdeService sde, ResultFiltering filtering) {
        this.analyses = analyses;
        this.sde = sde;
        this.filtering = filtering;
    }

    /** The branches to choose from, by name: those holding at least one product that an analysis ranks. */
    public List<BranchNode> marketTree(Viewer viewer) {
        var groups = sde.marketGroups();
        var parents = new HashMap<Integer, Integer>();
        groups.stream().filter(group -> group.parent() != null).forEach(group -> parents.put(group.id(), group.parent()));
        var roots = groups.stream().filter(group -> group.parent() == null).map(MarketGroup::id).toList();
        var counts = new HashMap<Integer, Integer>();
        for (var product : sde.marketProductsUnder(roots)) {
            if (sde.productKind(product.type()).filter(ItemRules::ranked).isPresent()) {
                for (Integer group = product.marketGroup(); group != null; group = parents.get(group)) {
                    counts.merge(group, 1, Integer::sum);
                }
            }
        }
        var children = groups.stream().filter(group -> counts.containsKey(group.id()))
                .collect(Collectors.groupingBy(group -> Optional.ofNullable(group.parent())));
        return nodes(null, children, counts);
    }

    private static List<BranchNode> nodes(
            Integer parent, Map<Optional<Integer>, List<MarketGroup>> children, Map<Integer, Integer> counts) {
        return children.getOrDefault(Optional.ofNullable(parent), List.of()).stream()
                .map(group -> new BranchNode(group.id(), group.name(), counts.get(group.id()),
                        nodes(group.id(), children, counts)))
                .toList();
    }

    public List<AnalysisOverview> list(Viewer viewer) {
        return analyses.list(viewer);
    }

    public AnalysisOverview get(Viewer viewer, AnalysisId id) {
        return analyses.find(viewer, id).orElseThrow(AnalysisNotFoundException::new);
    }

    /** The whole stored result of an analysis, highest margin first. Empty when it has never been run. */
    public List<AnalysisRow> rows(Viewer viewer, AnalysisId id) {
        get(viewer, id);
        return analyses.rows(viewer, id);
    }

    /** The stored result as the analysis's filters list it. */
    public ResultList result(Viewer viewer, AnalysisId id) {
        var filters = get(viewer, id).analysis().filters();
        var facts = facts();
        return filtering.apply(analyses.rows(viewer, id), filters, type -> facts.getOrDefault(type, ItemFacts.UNKNOWN),
                analyses.marks(viewer, id).keySet());
    }

    /**
     * What the panel beside a result offers: the market groups its items are in, as a tree with how many items each holds,
     * and how many items each other choice would keep. Counted over the whole result, whatever is filtered.
     */
    public ResultPanel panel(Viewer viewer, AnalysisId id) {
        get(viewer, id);
        var rows = analyses.rows(viewer, id);
        var facts = facts();
        var counts = new HashMap<Integer, Integer>();
        var levels = new java.util.EnumMap<com.eveassist.sde.TechLevel, Integer>(com.eveassist.sde.TechLevel.class);
        var marks = analyses.marks(viewer, id);
        int invented = 0;
        int noFigure = 0;
        int marked = 0;
        for (var row : rows) {
            marked += marks.containsKey(row.typeId()) ? 1 : 0;
            var item = facts.getOrDefault(row.typeId(), ItemFacts.UNKNOWN);
            item.groups().forEach(group -> counts.merge(group, 1, Integer::sum));
            if (item.techLevel() != null) {
                levels.merge(item.techLevel(), 1, Integer::sum);
            }
            invented += item.invented() ? 1 : 0;
            noFigure += row.warnings().stream().anyMatch(warning -> warning.kind().category()
                    == com.eveassist.industry.internal.analysis.domain.ItemWarning.Category.NO_FIGURE) ? 1 : 0;
        }
        var children = sde.marketGroups().stream().filter(group -> counts.containsKey(group.id()))
                .collect(Collectors.groupingBy(group -> Optional.ofNullable(group.parent())));
        return new ResultPanel(nodes(null, children, counts), levels, invented, noFigure, marked);
    }

    /** For every product on the market, by type id: its group and those above it, its tech level, and whether it is invented. */
    private Map<Integer, ItemFacts> facts() {
        var groups = sde.marketGroups();
        var parents = new HashMap<Integer, Integer>();
        groups.stream().filter(group -> group.parent() != null).forEach(group -> parents.put(group.id(), group.parent()));
        var roots = groups.stream().filter(group -> group.parent() == null).map(MarketGroup::id).toList();
        var facts = new HashMap<Integer, ItemFacts>();
        for (var product : sde.marketProductsUnder(roots)) {
            var above = new java.util.HashSet<Integer>();
            for (Integer group = product.marketGroup(); group != null; group = parents.get(group)) {
                above.add(group);
            }
            facts.put(product.type().value(), new ItemFacts(above, product.techLevel(),
                    sde.productKind(product.type()).map(kind -> kind.invented()).orElse(false)));
        }
        return facts;
    }

    /** The items the viewer marked in the analysis, by type id, whether or not they are in its result now. */
    public Map<Integer, ItemMark> marks(Viewer viewer, AnalysisId id) {
        get(viewer, id);
        return analyses.marks(viewer, id);
    }

    /**
     * The marked items that are in the result now, as a project would start from them: each at the units the analysis made, with the
     * parts it bought and built and the cost and margin it worked out (documentation/requirements/market-analysis.md, Marking
     * items). A part is one with a recipe; the raw materials the analysis bought are not parts. A marked item the latest run left
     * out is not offered, since it has no result to start from.
     */
    public List<ProjectItemOffer> offersFromMarked(Viewer viewer, AnalysisId id) {
        var marks = marks(viewer, id);
        var offers = new java.util.ArrayList<ProjectItemOffer>();
        for (var row : analyses.rows(viewer, id)) {
            if (!marks.containsKey(row.typeId())) {
                continue;
            }
            var breakdown = analyses.breakdown(viewer, id, row.typeId()).orElseThrow(AnalysisNotFoundException::new);
            var bought = breakdown.bought().stream().map(item -> new TypeId(item.typeId()))
                    .filter(type -> sde.recipeFor(type).isPresent()).collect(Collectors.toSet());
            var built = breakdown.built().stream().map(item -> new TypeId(item.typeId())).collect(Collectors.toSet());
            // what an item built from invented copies is costed with is the project's invention settings; a result stored before the
            // blueprint cost was kept has nothing to take it from
            var invented = breakdown.invented().stream().map(copy -> copy.typeId()).collect(Collectors.toSet());
            var terms = new HashMap<TypeId, ProjectItemOffer.BuildTerms>();
            breakdown.built().stream().filter(item -> item.blueprintCostPerRun() != null && !invented.contains(item.typeId()))
                    .forEach(item -> terms.put(new TypeId(item.typeId()),
                            new ProjectItemOffer.BuildTerms(item.me(), item.te(), item.blueprintCostPerRun())));
            offers.add(new ProjectItemOffer(new TypeId(row.typeId()), Math.min(row.units(), ProjectItemOffer.MAX_QUANTITY), bought, built,
                    row.costPerUnit(), row.marginPercent(), terms));
        }
        return offers;
    }

    public AnalysisBreakdownV1 breakdown(Viewer viewer, AnalysisId id, int typeId) {
        return analyses.breakdown(viewer, id, typeId).orElseThrow(AnalysisNotFoundException::new);
    }
}
