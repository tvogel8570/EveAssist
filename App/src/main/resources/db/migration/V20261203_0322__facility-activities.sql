-- Facilities by activity (documentation/requirements/projects.md, "Activities, systems, rigs and taxes", and
-- documentation/architecture/invention.md, step 3b): a cost index for each activity, kept for the solar system when the
-- facility has one and for the facility when it has none; rigs recorded as rigs; and taxes in the categories of the
-- game's structure profiles. The values a facility had are moved, so no cost changes.

-- The system is optional: a user need not say where they do industry. A facility without one has a security band instead,
-- for its rigs' scaling. Refineries are now told apart: the Tatara shortens reactions, the Athanor does not.
ALTER TABLE facility
    ADD COLUMN solar_system_id integer,
    ADD COLUMN security_band   text CHECK (security_band IN ('high', 'low', 'null_or_wormhole')),
    DROP CONSTRAINT facility_structure_type_check,
    ADD CONSTRAINT facility_structure_type_check
        CHECK (structure_type IN ('raitaru', 'azbel', 'sotiyo', 'athanor', 'tatara', 'npc_station', 'upwell_no_bonus'));
CREATE INDEX facility_system_ix ON facility (owner_account_id, solar_system_id) WHERE solar_system_id IS NOT NULL;

-- The cost indices of a solar system, typed once and shared by every facility of the account in it. Typed for now for
-- every system, until #103 reads known space from ESI. activity is ESI's name for it.
CREATE TABLE system_index (
    owner_account_id uuid           NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    solar_system_id  integer        NOT NULL,
    activity         text           NOT NULL CHECK (activity IN ('manufacturing', 'researching_material_efficiency',
                                        'researching_time_efficiency', 'copying', 'invention', 'reaction')),
    index_percent    numeric(10, 6) NOT NULL CHECK (index_percent BETWEEN 0 AND 100),
    -- when it was last typed: the index is typed, so its age is shown. It moves only when the value does.
    entered_at       timestamptz    NOT NULL DEFAULT now(),
    PRIMARY KEY (owner_account_id, solar_system_id, activity)
);

-- The cost indices of a facility with no system, shared with no other. A missing activity is a gap: a job of it there
-- cannot be costed.
CREATE TABLE facility_index (
    facility_id   bigint         NOT NULL REFERENCES facility (id) ON DELETE CASCADE,
    activity      text           NOT NULL CHECK (activity IN ('manufacturing', 'researching_material_efficiency',
                                     'researching_time_efficiency', 'copying', 'invention', 'reaction')),
    index_percent numeric(10, 6) NOT NULL CHECK (index_percent BETWEEN 0 AND 100),
    entered_at    timestamptz    NOT NULL DEFAULT now(),
    PRIMARY KEY (facility_id, activity)
);

-- The rigs fitted, as SDE types. Their bonuses and security scaling are worked out from the SDE.
CREATE TABLE facility_rig (
    facility_id bigint   NOT NULL REFERENCES facility (id) ON DELETE CASCADE,
    slot        smallint NOT NULL CHECK (slot BETWEEN 1 AND 3),
    rig_type_id integer  NOT NULL,
    PRIMARY KEY (facility_id, slot)
);

-- The tax the user pays, in the categories of a structure profile. A category with no row has no tax.
CREATE TABLE facility_tax (
    facility_id bigint        NOT NULL REFERENCES facility (id) ON DELETE CASCADE,
    category    text          NOT NULL CHECK (category IN ('biochemical_reactions', 'hybrid_reactions',
                                  'composite_reactions', 'manufacturing', 'manufacturing_capitals',
                                  'manufacturing_super_capitals', 'research', 'invention')),
    tax_percent numeric(7, 4) NOT NULL CHECK (tax_percent BETWEEN 0 AND 100),
    PRIMARY KEY (facility_id, category)
);

-- Every facility so far has no system: its index becomes its own manufacturing index, with the time it was typed, and its
-- tax the Manufacturing tax.
INSERT INTO facility_index (facility_id, activity, index_percent, entered_at)
SELECT id, 'manufacturing', system_cost_index_percent, index_entered_at FROM facility;
INSERT INTO facility_tax (facility_id, category, tax_percent)
SELECT id, 'manufacturing', tax_percent FROM facility WHERE tax_percent <> 0;

ALTER TABLE facility
    DROP COLUMN system_cost_index_percent,
    DROP COLUMN index_entered_at,
    DROP COLUMN tax_percent;
