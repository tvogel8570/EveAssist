-- Attack alerts for a character's POCOs, structures and starbases (see documentation/architecture/attack-watch.md).

-- The "notification alert" switch. The character's rules and alerts hang off it, so turning it off deletes them.
CREATE TABLE watch_consent (
    character_id uuid        PRIMARY KEY REFERENCES character (public_id) ON DELETE CASCADE,
    turned_on_at timestamptz NOT NULL DEFAULT now()
);

-- Where alerts can go. It belongs to the account, and any of its characters' rules may use it.
CREATE TABLE watch_destination (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id  uuid        NOT NULL UNIQUE,
    account_id uuid        NOT NULL REFERENCES account (public_id) ON DELETE CASCADE,
    service    text        NOT NULL CHECK (service IN ('SLACK')),
    name       text        NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (account_id, name)
);

-- The named settings of a destination, so that another service needs no new columns. A secret one is stored encrypted
-- and has no plain value.
CREATE TABLE watch_destination_setting (
    destination_id bigint NOT NULL REFERENCES watch_destination (id) ON DELETE CASCADE,
    name           text   NOT NULL,
    value          text,
    ciphertext     bytea,
    nonce          bytea CHECK (length(nonce) = 12),
    key_id         text,
    PRIMARY KEY (destination_id, name),
    CHECK ((value IS NOT NULL AND ciphertext IS NULL AND nonce IS NULL AND key_id IS NULL)
        OR (value IS NULL AND ciphertext IS NOT NULL AND nonce IS NOT NULL AND key_id IS NOT NULL))
);

CREATE TABLE watch_rule (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id      uuid        NOT NULL UNIQUE,
    character_id   uuid        NOT NULL REFERENCES watch_consent (character_id) ON DELETE CASCADE,
    -- no ON DELETE: a destination in use cannot be deleted. The check waits for the end of the transaction, because
    -- deleting an account reaches its destinations before it reaches its rules
    destination_id bigint      NOT NULL REFERENCES watch_destination (id) DEFERRABLE INITIALLY DEFERRED,
    types          text[]      NOT NULL CHECK (cardinality(types) > 0),
    ping           text        NOT NULL CHECK (ping IN ('EVERYONE', 'ACTIVE', 'NONE')),
    channel        text        NOT NULL,
    intro          text,
    layout         text        NOT NULL CHECK (layout IN ('FULL', 'SHORT')),
    state          text        NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'STOPPED')),
    created_at     timestamptz NOT NULL DEFAULT now(),
    queued_up_to   bigint,
    failing_since  timestamptz,
    last_error     text,
    -- true when notifications were missed, until a message has said so
    missed_note    boolean     NOT NULL DEFAULT false
);
CREATE INDEX watch_rule_character_ix ON watch_rule (character_id);
CREATE INDEX watch_rule_destination_ix ON watch_rule (destination_id);

-- Where polling stands for a watched character.
CREATE TABLE watch_character_state (
    character_id uuid        PRIMARY KEY REFERENCES watch_consent (character_id) ON DELETE CASCADE,
    next_poll_at timestamptz NOT NULL,
    -- true while a read is under way. Still true at the next poll means what was read may not have been kept
    read_pending boolean     NOT NULL DEFAULT false,
    -- the last read of the notifications that worked, which the character's page shows
    last_read_at timestamptz
);

-- The alerts waiting to be sent, and which were sent.
CREATE TABLE watch_delivery (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rule_id         bigint      NOT NULL REFERENCES watch_rule (id) ON DELETE CASCADE,
    notification_id bigint      NOT NULL,
    type            text        NOT NULL,
    notified_at     timestamptz NOT NULL,
    -- the notification's text, kept only while the alert waits
    body            text,
    state           text        NOT NULL DEFAULT 'WAITING' CHECK (state IN ('WAITING', 'SENT')),
    attempts        int         NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    sent_at         timestamptz,
    UNIQUE (rule_id, notification_id)
);
CREATE INDEX watch_delivery_waiting_ix ON watch_delivery (rule_id, notification_id) WHERE state = 'WAITING';
