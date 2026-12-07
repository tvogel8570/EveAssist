package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.project.defaults.application.ProjectDefaults;
import java.util.Set;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PrimaryPort
@Transactional
public class AnalysisEditing {

    private static final int LONGEST_NAME = 100;

    private final AnalysisRepository analyses;
    private final ProjectDefaults defaults;
    private final FacilityQueries facilities;
    private final java.time.Clock clock;

    AnalysisEditing(AnalysisRepository analyses, ProjectDefaults defaults, FacilityQueries facilities, java.time.Clock clock) {
        this.analyses = analyses;
        this.defaults = defaults;
        this.facilities = facilities;
        this.clock = clock;
    }

    /**
     * A new analysis starts with a copy of the project defaults, the default research facility among them, which later
     * changes of the defaults do not reach.
     */
    public AnalysisId create(Viewer viewer, String name, Set<Integer> branches) {
        return analyses.insert(viewer, named(name),
                AnalysisSettings.from(defaults.of(viewer), defaults.researchFacility(viewer).orElse(null)), branches);
    }

    public void rename(Viewer viewer, AnalysisId id, String name) {
        if (!analyses.rename(viewer, id, named(name))) {
            throw new AnalysisNotFoundException();
        }
    }

    public void configure(Viewer viewer, AnalysisId id, long expectedVersion, AnalysisSettings settings, Set<Integer> branches) {
        for (var facility : new com.eveassist.industry.FacilityId[] {settings.facility(), settings.researchFacility()}) {
            if (facility != null && facilities.overviews(viewer, java.util.Set.of(facility)).isEmpty()) {
                throw new FacilityNotFoundException();
            }
        }
        if (!analyses.configure(viewer, id, expectedVersion, settings, branches)) {
            throw analyses.find(viewer, id).isPresent() ? new AnalysisChangedException() : new AnalysisNotFoundException();
        }
    }

    /** Changes which of the stored result is listed. It is not an edit of what is run. */
    public void filter(Viewer viewer, AnalysisId id, ResultFilters filters) {
        if (!analyses.filter(viewer, id, filters)) {
            throw new AnalysisNotFoundException();
        }
    }

    /**
     * Marks an item of the stored result, or takes its mark off. A mark is the user's own note on the result: it is not an edit
     * of what is run, so the analysis's version and its result stay.
     */
    public void mark(Viewer viewer, AnalysisId id, int typeId, boolean marked) {
        var done = marked ? analyses.mark(viewer, id, typeId, clock.instant()) : analyses.unmark(viewer, id, typeId);
        if (!done) {
            throw new AnalysisNotFoundException();
        }
    }

    public void delete(Viewer viewer, AnalysisId id) {
        if (!analyses.delete(viewer, id)) {
            throw new AnalysisNotFoundException();
        }
    }

    private static String named(String name) {
        var trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > LONGEST_NAME) {
            throw new InvalidAnalysisNameException();
        }
        return trimmed;
    }
}
