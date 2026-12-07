package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** The analyses of an account. Every call is for the viewer's own: another account's analysis is as if it did not exist. */
@SecondaryPort
public interface AnalysisRepository {

    /** The viewer's analyses, by name. */
    List<AnalysisOverview> list(Viewer viewer);

    Optional<AnalysisOverview> find(Viewer viewer, AnalysisId id);

    AnalysisId insert(Viewer viewer, String name, AnalysisSettings settings, Set<Integer> branches);

    /** False when the viewer has no such analysis. The version and the stored result stay. */
    boolean rename(Viewer viewer, AnalysisId id, String name);

    /** Replaces the settings and branches and raises the version, if the analysis still has the expected version. */
    boolean configure(Viewer viewer, AnalysisId id, long expectedVersion, AnalysisSettings settings, Set<Integer> branches);

    /** False when the viewer has no such analysis. */
    boolean delete(Viewer viewer, AnalysisId id);

    /** Replaces the stored result, if the analysis still has the version that was run. */
    boolean saveResult(Viewer viewer, AnalysisId id, RunInfo run, List<AnalysisResultItem> items);

    /** Stores how the result is listed. The version and the stored result stay. False when the viewer has no such analysis. */
    boolean filter(Viewer viewer, AnalysisId id, ResultFilters filters);

    /**
     * Marks an item of the stored result, with the margin it has there. Marking it again changes nothing. False when the item is
     * not in the result of the viewer's analysis.
     */
    boolean mark(Viewer viewer, AnalysisId id, int typeId, java.time.Instant at);

    /** Takes the mark off an item, if it has one. False when the viewer has no such analysis. */
    boolean unmark(Viewer viewer, AnalysisId id, int typeId);

    /** The marked items of the viewer's analysis, by type id; none when it has no such analysis. */
    java.util.Map<Integer, ItemMark> marks(Viewer viewer, AnalysisId id);

    /** The whole stored result, highest margin first, and the items without a margin last, each by name. */
    List<AnalysisRow> rows(Viewer viewer, AnalysisId id);

    Optional<AnalysisBreakdownV1> breakdown(Viewer viewer, AnalysisId id, int typeId);
}
