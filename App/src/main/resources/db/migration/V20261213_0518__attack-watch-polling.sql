-- Where polling stands for a watched character, and the alerts waiting to be sent.
CREATE TABLE watch_character_state (
    character_id uuid        PRIMARY KEY REFERENCES watch_consent (character_id) ON DELETE CASCADE,
    next_poll_at timestamptz NOT NULL,
    -- true while a read is under way. Still true at the next poll means what was read may not have been kept
    read_pending boolean     NOT NULL DEFAULT false
);

-- True when notifications were missed, until a message has said so.
ALTER TABLE watch_rule ADD COLUMN missed_note boolean NOT NULL DEFAULT false;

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
