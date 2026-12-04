-- What the panel beside an analysis's result lists, kept with the analysis as its other filters are (documentation/
-- requirements/market-analysis.md, Filtering a result; option C of documentation/mockups/analysis-filtering.html, the
-- developer, 2026-12-03): a part of the item's name, market groups (an item under any of them), tech levels (one, two,
-- three), only items built from invented copies, and hiding items with a warning of no figure. Empty means any.
ALTER TABLE analysis
    ADD COLUMN filter_name           text      NOT NULL DEFAULT '' CHECK (length(filter_name) <= 100),
    ADD COLUMN filter_groups         integer[] NOT NULL DEFAULT '{}',
    ADD COLUMN filter_tech_levels    text[]    NOT NULL DEFAULT '{}' CHECK (filter_tech_levels <@ ARRAY['one', 'two', 'three']),
    ADD COLUMN filter_only_invented  boolean   NOT NULL DEFAULT false,
    ADD COLUMN filter_hide_no_figure boolean   NOT NULL DEFAULT false;
