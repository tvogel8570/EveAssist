-- The admin audit log (documentation/requirements/users.md). No foreign keys: an entry stays when its account is deleted.
CREATE TABLE admin_audit (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_account_id uuid        NOT NULL,
    admin_name       text        NOT NULL,
    action           text        NOT NULL,
    account_id       uuid        NOT NULL,
    account_name     text        NOT NULL,
    at               timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX admin_audit_at_ix ON admin_audit (at);

-- An alert rule an admin made for a watched character. It goes with the consent.
CREATE TABLE watch_rule (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id     uuid        NOT NULL UNIQUE,
    character_id  uuid        NOT NULL REFERENCES watch_consent (character_id) ON DELETE CASCADE,
    types         text[]      NOT NULL CHECK (cardinality(types) > 0),
    ping          text        NOT NULL CHECK (ping IN ('EVERYONE', 'ACTIVE', 'NONE')),
    channel       text        NOT NULL,
    state         text        NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'STOPPED')),
    created_at    timestamptz NOT NULL DEFAULT now(),
    queued_up_to  bigint,
    failing_since timestamptz,
    last_error    text
);
CREATE INDEX watch_rule_character_ix ON watch_rule (character_id);

CREATE TABLE watch_rule_link (
    rule_id  bigint NOT NULL REFERENCES watch_rule (id) ON DELETE CASCADE,
    position int    NOT NULL,
    label    text   NOT NULL,
    url      text   NOT NULL,
    PRIMARY KEY (rule_id, position)
);
