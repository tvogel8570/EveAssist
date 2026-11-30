package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.domain.ItemRules;
import com.eveassist.sde.MarketGroup;
import com.eveassist.sde.SdeService;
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
        return filtering.apply(analyses.rows(viewer, id), filters);
    }

    public AnalysisBreakdownV1 breakdown(Viewer viewer, AnalysisId id, int typeId) {
        return analyses.breakdown(viewer, id, typeId).orElseThrow(AnalysisNotFoundException::new);
    }
}
