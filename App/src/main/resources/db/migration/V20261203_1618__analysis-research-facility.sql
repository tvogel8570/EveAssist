-- An analysis's research facility, where its invented items' copying and invention are done (documentation/requirements/
-- market-analysis.md, Invention; documentation/architecture/invention.md, step 4a). A new analysis copies it from the
-- default research facility. It must be a facility of the same account, which the application checks, and it is none
-- again when the facility is deleted. ran_with_research_facility says whether the last run had one, since deleting the
-- facility clears it without changing the analysis's version; an analysis run before had none.
ALTER TABLE analysis
    ADD COLUMN research_facility_id bigint REFERENCES facility (id) ON DELETE SET NULL,
    ADD COLUMN ran_with_research_facility boolean NOT NULL DEFAULT false;
CREATE INDEX analysis_research_facility_ix ON analysis (research_facility_id) WHERE research_facility_id IS NOT NULL;
