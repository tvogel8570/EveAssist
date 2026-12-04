-- How long an invented item's copies take to invent, expected: the attempts its runs need times the time of one, copying
-- and invention (documentation/architecture/invention.md, step 4c). A column of its own beside the build time (the
-- developer, 2026-12-02). Null for an item whose blueprint is not invented, and for results stored before.
ALTER TABLE analysis_result ADD COLUMN invention_seconds bigint CHECK (invention_seconds >= 0);
