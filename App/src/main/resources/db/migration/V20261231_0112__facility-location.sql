-- The station or structure a facility is, as ESI numbers it, so that a job run there is worked out with the facility's
-- bonuses. Asked when a project's container is linked. Null until then. It changes no costing.
ALTER TABLE facility ADD COLUMN location_id bigint;
