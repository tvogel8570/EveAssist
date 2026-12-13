-- Attack alerts for a character's POCOs, structures and starbases (see documentation/architecture/attack-watch.md).
-- Everything hangs off the consent row: turning the switch off deletes it, and the rest goes with it.
CREATE TABLE watch_consent (
    character_id uuid        PRIMARY KEY REFERENCES character (public_id) ON DELETE CASCADE,
    turned_on_at timestamptz NOT NULL DEFAULT now()
);

-- Where a character's alerts go. The settings are named, so that another service needs no new columns.
CREATE TABLE watch_destination (
    character_id uuid        PRIMARY KEY REFERENCES watch_consent (character_id) ON DELETE CASCADE,
    service      text        NOT NULL CHECK (service IN ('SLACK')),
    updated_at   timestamptz NOT NULL DEFAULT now()
);

-- A secret setting is stored encrypted and has no plain value.
CREATE TABLE watch_destination_setting (
    character_id uuid  NOT NULL REFERENCES watch_destination (character_id) ON DELETE CASCADE,
    name         text  NOT NULL,
    value        text,
    ciphertext   bytea,
    nonce        bytea CHECK (length(nonce) = 12),
    key_id       text,
    PRIMARY KEY (character_id, name),
    CHECK ((value IS NOT NULL AND ciphertext IS NULL AND nonce IS NULL AND key_id IS NULL)
        OR (value IS NULL AND ciphertext IS NOT NULL AND nonce IS NOT NULL AND key_id IS NOT NULL))
);
