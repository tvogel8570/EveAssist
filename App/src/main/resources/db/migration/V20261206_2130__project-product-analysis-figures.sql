-- What the market analysis worked out for a product when a project was started from its marked items: the cost of a unit and
-- the margin, to show beside the project's own figures. They are figures only, with no reference to the analysis, so a new run
-- or the deletion of the analysis changes nothing here. A product that did not come from an analysis has neither.
ALTER TABLE project_product
    ADD COLUMN analysis_unit_cost      numeric,
    ADD COLUMN analysis_margin_percent numeric;
