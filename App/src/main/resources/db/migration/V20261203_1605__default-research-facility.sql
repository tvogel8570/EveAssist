-- The facility an account copies and invents in by default, beside the one it builds in (documentation/requirements/
-- projects.md, Project defaults; documentation/architecture/invention.md, step 3g). A new analysis copies it. As for the
-- default facility, it must be a facility of the same account, which the application checks, and it is none again when
-- the facility is deleted.
ALTER TABLE project_default ADD COLUMN default_research_facility_id bigint REFERENCES facility (id) ON DELETE SET NULL;
CREATE INDEX account_project_default_research_facility_ix ON project_default (default_research_facility_id)
    WHERE default_research_facility_id IS NOT NULL;
