-- The last price per run found for each blueprint copy in a region's public contracts, kept after the contracts have
-- gone. Public data shared by all users, so there is no owner, and deleting an account or a character never removes it.
-- After each load of the contracts, a blueprint they price has its row replaced, and one they no longer offer keeps the
-- row it had. One row per blueprint, ME and TE, so the table does not grow with time.
--
-- An analysis falls back on it for a Polarized weapon that no contract offers when it is run (the developer, 2026-12-02).
CREATE TABLE bpc_price_last (
    region_id    integer     NOT NULL,
    type_id      integer     NOT NULL,
    me           smallint    NOT NULL,
    te           smallint    NOT NULL,
    per_run      numeric     NOT NULL,
    -- EXACT, or AT_LEAST when only better copies were offered
    match        text        NOT NULL,
    offers       integer     NOT NULL,
    runs_offered bigint      NOT NULL,
    -- when the contracts the price comes from were last confirmed current
    as_of        timestamptz NOT NULL,
    PRIMARY KEY (region_id, type_id, me, te),
    CHECK (match IN ('EXACT', 'AT_LEAST'))
);
