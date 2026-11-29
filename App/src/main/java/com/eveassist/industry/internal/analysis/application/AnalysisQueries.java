package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import java.util.List;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PrimaryPort
@Transactional(readOnly = true)
public class AnalysisQueries {

    private final AnalysisRepository analyses;

    AnalysisQueries(AnalysisRepository analyses) {
        this.analyses = analyses;
    }

    public List<AnalysisOverview> list(Viewer viewer) {
        return analyses.list(viewer);
    }

    public AnalysisOverview get(Viewer viewer, AnalysisId id) {
        return analyses.find(viewer, id).orElseThrow(AnalysisNotFoundException::new);
    }

    /** The stored result of an analysis, highest margin first. Empty when it has never been run. */
    public List<AnalysisRow> rows(Viewer viewer, AnalysisId id) {
        get(viewer, id);
        return analyses.rows(viewer, id);
    }

    public AnalysisBreakdownV1 breakdown(Viewer viewer, AnalysisId id, int typeId) {
        return analyses.breakdown(viewer, id, typeId).orElseThrow(AnalysisNotFoundException::new);
    }
}
