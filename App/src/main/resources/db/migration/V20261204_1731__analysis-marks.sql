-- The items a user marks in an analysis's result, to come back to or to build (the developer, 2026-12-04: option C of the ways
-- to choose items to build, documentation/requirements/market-analysis.md). Kept by item, so a mark outlasts the runs that replace
-- the result, with the margin the item had when it was marked, so that a later run shows whether it moved. A mark goes with its
-- analysis. What the user chose, so it is in the account export; support may not read it, as the other analysis tables.
CREATE TABLE analysis_mark (
    analysis_id        bigint      NOT NULL REFERENCES analysis (id) ON DELETE CASCADE,
    type_id            integer     NOT NULL,
    marked_at          timestamptz NOT NULL,
    margin_when_marked numeric,
    PRIMARY KEY (analysis_id, type_id)
);

-- Whether the result lists only the marked items, kept with the analysis as its other filters are.
ALTER TABLE analysis ADD COLUMN filter_only_marked boolean NOT NULL DEFAULT false;
