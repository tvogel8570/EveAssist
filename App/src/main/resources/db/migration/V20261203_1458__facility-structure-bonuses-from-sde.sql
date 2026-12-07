-- A structure the SDE knows gives its own bonuses for every activity, manufacturing included, and the facility page shows
-- them instead of asking for them (documentation/requirements/projects.md, "Activities, systems, rigs and taxes", and
-- documentation/architecture/invention.md, step 3f-1). A facility whose typed bonuses differ from its structure's keeps
-- them, so that no cost changes: it is marked here.
--
-- The facilities so far could only be one of five structures, and the old form proposed each one's bonuses: Raitaru 1, 15
-- and 3, Azbel 1, 20 and 4, Sotiyo 1, 30 and 5 (material, time and job fee), and the Athanor and Tatara none for
-- manufacturing. These are the SDE's values (checked 2026-12-02), so a facility that still has them needs nothing kept.
ALTER TABLE facility ADD COLUMN structure_bonuses_typed boolean NOT NULL DEFAULT false;

UPDATE facility SET structure_bonuses_typed = true
FROM (VALUES (35825, 1, 15, 3), (35826, 1, 20, 4), (35827, 1, 30, 5), (35835, 0, 0, 0), (35836, 0, 0, 0))
     AS known (type_id, material, time, cost)
WHERE facility.structure_type_id = known.type_id
  AND (facility.structure_material_percent, facility.structure_time_percent, facility.structure_cost_percent)
      IS DISTINCT FROM (known.material, known.time, known.cost);
