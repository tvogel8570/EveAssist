-- When each character is next due. It is apart from the switch, because a signed-in account's characters are read without it.
CREATE TABLE trading_poll_state (
    character_id uuid        PRIMARY KEY REFERENCES character (public_id) ON DELETE CASCADE,
    next_poll_at timestamptz NOT NULL
);
ALTER TABLE trading_consent DROP COLUMN next_poll_at;
