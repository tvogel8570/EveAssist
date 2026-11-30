-- Which of an analysis's result is listed, and what the filters go by for each item.
ALTER TABLE analysis
    ADD COLUMN min_days_traded   smallint       NOT NULL DEFAULT 10 CHECK (min_days_traded BETWEEN 0 AND 15),
    ADD COLUMN min_isk_per_day   numeric(20, 2) NOT NULL DEFAULT 10000000 CHECK (min_isk_per_day >= 0),
    ADD COLUMN show_unobtainable boolean        NOT NULL DEFAULT false,
    ADD COLUMN include_no_margin boolean        NOT NULL DEFAULT true;

-- The traded figures are all there or all missing, which says that the item's history had not been collected.
ALTER TABLE analysis_result
    ADD COLUMN days_traded   smallint,
    ADD COLUMN units_per_day numeric,
    ADD COLUMN isk_per_day   numeric,
    ADD COLUMN unobtainable  boolean NOT NULL DEFAULT false,
    ADD CHECK (num_nulls(days_traded, units_per_day, isk_per_day) IN (0, 3));

-- A result stored before this has none of these, and its figures leave blueprints out, so it counts as out of date.
UPDATE analysis SET version = version + 1 WHERE ran_at IS NOT NULL;
