-- Invention in projects, storage only (step 2 of documentation/architecture/invention-in-plans-and-projects.md). Nothing is
-- costed from it yet, so no cost changes.

-- The facility a project copies and invents in, copied from the account's default research facility when a project
-- starts, as an analysis copies it.
ALTER TABLE project ADD COLUMN research_facility_id bigint REFERENCES facility (id) ON DELETE SET NULL;
CREATE INDEX project_research_facility_ix ON project (research_facility_id) WHERE research_facility_id IS NOT NULL;

-- Whether an item with no row of its own is built from invented copies when its blueprint is invented, or typed at ME 10 /
-- TE 20 as before. False for every project that exists, so that none changes cost on its own (the developer, P4,
-- 2026-12-05); new projects take true once projects can cost invention.
ALTER TABLE project ADD COLUMN invents_by_default boolean NOT NULL DEFAULT false;

-- An item can be built from invented copies. Its typed ME, TE and cost are then kept but not used, so switching back to
-- typed finds them as they were. The decryptor: the cheapest at each costing, none, or the one chosen.
ALTER TABLE project_item DROP CONSTRAINT project_item_blueprint_kind_check;
ALTER TABLE project_item ADD CONSTRAINT project_item_blueprint_kind_check
    CHECK (blueprint_kind IN ('typed', 'owned', 'invented'));
ALTER TABLE project_item
    ADD COLUMN decryptor_choice text CHECK (decryptor_choice IN ('cheapest', 'none', 'chosen')),
    ADD COLUMN decryptor_type_id integer,
    ADD CONSTRAINT project_item_decryptor_only_when_invented
        CHECK ((blueprint_kind = 'invented') = (decryptor_choice IS NOT NULL)),
    ADD CONSTRAINT project_item_decryptor_type_only_when_chosen
        CHECK ((decryptor_choice IS NOT DISTINCT FROM 'chosen') = (decryptor_type_id IS NOT NULL));
