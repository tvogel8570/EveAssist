-- The warning that an invented item's cost is an estimate is gone: the game readings of documentation/requirements/
-- costing-detail.md section 8 confirmed the formulas, and the developer chose on 2026-12-06 to remove the warning and the
-- block it put on a project's quote (decision P3 of documentation/architecture/invention-in-plans-and-projects.md).
-- Results and costings stored before still name it, which the code no longer reads, so it is taken out of them.

-- An analysis's results, which name the kind as the enumeration does.
UPDATE analysis_result
SET warnings = (SELECT coalesce(jsonb_agg(warning ORDER BY position), '[]'::jsonb)
                FROM jsonb_array_elements(warnings) WITH ORDINALITY AS listed(warning, position)
                WHERE warning ->> 'kind' <> 'INVENTION_ESTIMATED')
WHERE warnings @> '[{"kind": "INVENTION_ESTIMATED"}]';

-- A project's costings, which name it in lower case. One that the warning alone kept from being quoted can now be: a quote
-- can be issued when no warning left blocks it and there is a quote price, as ProjectCost.quotable says. The kinds that do
-- not block are ProjectWarning.Kind.blocksQuote's four.
UPDATE project_costing AS costing
SET document = jsonb_set(jsonb_set(costing.document, '{warnings}', kept.warnings), '{quotable}', to_jsonb(kept.quotable)),
    quotable = kept.quotable
FROM (SELECT stripped.id,
             stripped.warnings,
             stripped.quotable
                 OR (jsonb_typeof(stripped.quote) = 'object'
                     AND NOT EXISTS (SELECT 1
                                     FROM jsonb_array_elements(stripped.warnings) AS listed(warning)
                                     WHERE warning ->> 'kind' NOT IN ('uses_original', 'time_bound_not_met',
                                                                      'missing_adjusted_price', 'contract_blueprint'))) AS quotable
      FROM (SELECT id,
                   quotable,
                   document -> 'quote' AS quote,
                   (SELECT coalesce(jsonb_agg(warning ORDER BY position), '[]'::jsonb)
                    FROM jsonb_array_elements(document -> 'warnings') WITH ORDINALITY AS listed(warning, position)
                    WHERE warning ->> 'kind' <> 'invention_estimated') AS warnings
            FROM project_costing
            WHERE document -> 'warnings' @> '[{"kind": "invention_estimated"}]') AS stripped) AS kept
WHERE costing.id = kept.id;
