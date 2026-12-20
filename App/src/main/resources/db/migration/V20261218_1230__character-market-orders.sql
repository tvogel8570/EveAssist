-- The market orders and wallet of a character (documentation/architecture/trading.md). Unlike other data from ESI these rows
-- accumulate: ESI drops finished orders after 90 days and journal entries after 30.

ALTER TABLE account ADD COLUMN last_signed_in_at timestamptz NOT NULL DEFAULT now();

CREATE TABLE character_order (
    character_id  uuid          NOT NULL REFERENCES character (public_id) ON DELETE CASCADE,
    order_id      bigint        NOT NULL,
    type_id       integer       NOT NULL,
    location_id   bigint        NOT NULL,
    region_id     integer       NOT NULL,
    is_buy        boolean       NOT NULL,
    order_range   text          NOT NULL,
    price         numeric(20,2) NOT NULL,
    volume_remain bigint        NOT NULL,
    volume_total  bigint        NOT NULL,
    min_volume    bigint,
    escrow        numeric(20,2),
    duration_days integer       NOT NULL,
    issued        timestamptz   NOT NULL,
    -- gone: no longer among the open orders, and not yet in the history
    state         text          NOT NULL CHECK (state IN ('open', 'cancelled', 'expired', 'gone')),
    first_seen    timestamptz   NOT NULL,
    last_seen     timestamptz   NOT NULL,
    PRIMARY KEY (character_id, order_id)
);

-- A row for each price an order was seen with. A change between two fetches is not seen.
CREATE TABLE character_order_price (
    character_id uuid          NOT NULL,
    order_id     bigint        NOT NULL,
    seen_at      timestamptz   NOT NULL,
    issued       timestamptz   NOT NULL,
    price        numeric(20,2) NOT NULL,
    PRIMARY KEY (character_id, order_id, seen_at),
    FOREIGN KEY (character_id, order_id) REFERENCES character_order (character_id, order_id) ON DELETE CASCADE
);

CREATE TABLE character_wallet_transaction (
    character_id   uuid          NOT NULL REFERENCES character (public_id) ON DELETE CASCADE,
    transaction_id bigint        NOT NULL,
    occurred_at    timestamptz   NOT NULL,
    type_id        integer       NOT NULL,
    location_id    bigint        NOT NULL,
    quantity       bigint        NOT NULL,
    unit_price     numeric(20,2) NOT NULL,
    is_buy         boolean       NOT NULL,
    journal_ref_id bigint        NOT NULL,
    PRIMARY KEY (character_id, transaction_id)
);

CREATE TABLE character_wallet_journal (
    character_id    uuid        NOT NULL REFERENCES character (public_id) ON DELETE CASCADE,
    entry_id        bigint      NOT NULL,
    occurred_at     timestamptz NOT NULL,
    ref_type        text        NOT NULL,
    amount          numeric(20,2),
    tax             numeric(20,2),
    context_id      bigint,
    context_id_type text,
    PRIMARY KEY (character_id, entry_id)
);

-- A period nobody can fill any more, because ESI no longer has it
CREATE TABLE character_market_gap (
    character_id uuid        NOT NULL REFERENCES character (public_id) ON DELETE CASCADE,
    kind         text        NOT NULL,
    from_at      timestamptz NOT NULL,
    to_at        timestamptz NOT NULL,
    PRIMARY KEY (character_id, kind, from_at)
);

-- The character's switch for collecting while nobody is signed in
CREATE TABLE trading_consent (
    character_id uuid        PRIMARY KEY REFERENCES character (public_id) ON DELETE CASCADE,
    turned_on_at timestamptz NOT NULL DEFAULT now(),
    next_poll_at timestamptz
);
