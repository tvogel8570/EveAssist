-- What each item traded in a region, from ESI's market history. Public data shared by all users, so there is no owner and no key to
-- an account or a character: deleting either never removes it. Only the history loader changes these rows.

-- One row per day an item traded, kept for a rolling 60 days. A day with no trade has no row.
CREATE TABLE market_history (
    region_id   integer NOT NULL,
    type_id     integer NOT NULL,
    day         date    NOT NULL,
    volume      bigint  NOT NULL,
    average     numeric NOT NULL,
    highest     numeric NOT NULL,
    lowest      numeric NOT NULL,
    order_count bigint  NOT NULL,
    PRIMARY KEY (region_id, type_id, day)
);

-- A summary of each finished month, kept for 5 years. The average is weighted by volume. A month with no trade has no row.
CREATE TABLE market_history_month (
    region_id   integer NOT NULL,
    type_id     integer NOT NULL,
    month       date    NOT NULL CHECK (EXTRACT(DAY FROM month) = 1),
    volume      bigint  NOT NULL,
    days_traded integer NOT NULL,
    average     numeric NOT NULL,
    highest     numeric NOT NULL,
    lowest      numeric NOT NULL,
    order_count bigint  NOT NULL,
    PRIMARY KEY (region_id, type_id, month)
);

-- When each item's history was last read. It tells an item that has not been read yet from one that has not traded.
CREATE TABLE market_history_fetch (
    region_id  integer     NOT NULL,
    type_id    integer     NOT NULL,
    fetched_at timestamptz NOT NULL,
    PRIMARY KEY (region_id, type_id)
);
