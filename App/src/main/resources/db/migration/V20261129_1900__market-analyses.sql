-- Market analyses (documentation/architecture/market-analysis.md): which branches of the market tree an account ranks and how,
-- and the result of the last run. Everything goes with the account.
CREATE TABLE analysis (
    id                      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               uuid           NOT NULL UNIQUE,
    owner_account_id        uuid           NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    name                    text           NOT NULL CHECK (length(name) BETWEEN 1 AND 100),
    -- rises with every change of the settings or branches, so that a stored result can be told to be older
    version                 bigint         NOT NULL DEFAULT 0,
    -- Must be a facility of the same account. The application sees to that, because a foreign key cannot.
    facility_id             bigint         REFERENCES facility (id) ON DELETE SET NULL,
    industry_level          smallint       NOT NULL CHECK (industry_level BETWEEN 0 AND 5),
    advanced_industry_level smallint       NOT NULL CHECK (advanced_industry_level BETWEEN 0 AND 5),
    implant_time_percent    numeric(7, 4)  NOT NULL CHECK (implant_time_percent BETWEEN 0 AND 100),
    isk_per_cubic_meter     numeric(20, 2) NOT NULL CHECK (isk_per_cubic_meter >= 0),
    material_price_side     text           NOT NULL CHECK (material_price_side IN ('sell', 'buy', 'split')),
    parts_mode              text           NOT NULL CHECK (parts_mode IN ('buy', 'build', 'cheapest')),
    selling_basis           text           NOT NULL CHECK (selling_basis IN ('sell_order', 'buy_order', 'contract', 'none')),
    broker_fee_percent      numeric(7, 4)  NOT NULL CHECK (broker_fee_percent >= 0),
    sales_tax_percent       numeric(7, 4)  NOT NULL CHECK (sales_tax_percent >= 0),
    flat_fee                numeric(20, 2) NOT NULL CHECK (flat_fee >= 0),
    -- the last run, all of it or none
    ran_at                  timestamptz,
    ran_version             bigint,
    ran_sde_version         text,
    ran_with_facility       boolean,
    prices_as_of            timestamptz,
    CHECK (broker_fee_percent + sales_tax_percent <= 100),
    CHECK (num_nulls(ran_at, ran_version, ran_sde_version, ran_with_facility, prices_as_of) IN (0, 5))
);
CREATE INDEX account_analysis_ix ON analysis (owner_account_id);
CREATE INDEX account_analysis_facility_ix ON analysis (facility_id) WHERE facility_id IS NOT NULL;

CREATE TABLE analysis_branch (
    analysis_id     bigint  NOT NULL REFERENCES analysis (id) ON DELETE CASCADE,
    market_group_id integer NOT NULL,
    PRIMARY KEY (analysis_id, market_group_id)
);

-- The builder's level in the time-saving skills, copied from the project defaults when the analysis was made.
CREATE TABLE analysis_skill (
    analysis_id   bigint   NOT NULL REFERENCES analysis (id) ON DELETE CASCADE,
    skill_type_id integer  NOT NULL,
    level         smallint NOT NULL CHECK (level BETWEEN 0 AND 5),
    PRIMARY KEY (analysis_id, skill_type_id)
);

-- One row for each item of the last run. The columns a list sorts by are columns; why they are what they are is in the breakdown,
-- a document that is only ever shown. The name is the item's when the run was made.
CREATE TABLE analysis_result (
    analysis_id             bigint   NOT NULL REFERENCES analysis (id) ON DELETE CASCADE,
    type_id                 integer  NOT NULL,
    name                    text     NOT NULL,
    runs                    integer  NOT NULL,
    units                   bigint   NOT NULL,
    sale_price              numeric,
    cost_per_unit           numeric,
    profit_per_unit         numeric,
    margin_percent          numeric,
    build_seconds           bigint   NOT NULL,
    warnings                jsonb    NOT NULL,
    document_format_version smallint NOT NULL,
    breakdown               jsonb    NOT NULL,
    PRIMARY KEY (analysis_id, type_id)
);
