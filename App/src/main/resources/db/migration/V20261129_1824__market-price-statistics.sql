-- EveAssist's own price history: statistics of the prices in market_price, which are offered and bid and not traded. Public data
-- shared by all users, so there is no owner, and deleting an account or a character never removes it. It cannot be rebuilt: ESI
-- gives no past order books.

-- The price each load of the order book gave a tracked item. Kept only until its day (in UTC) is over and has been summed up.
CREATE TABLE market_price_sample (
    region_id integer        NOT NULL,
    taken_at  timestamptz    NOT NULL,
    type_id   integer        NOT NULL,
    sell      numeric(20, 2),
    buy       numeric(20, 2),
    PRIMARY KEY (region_id, taken_at, type_id)
);

-- One finished day of one side of an item's prices, kept for a rolling 60 days. "samples" counts the loads that gave this side a price
-- and "loads" those that gave the region's tracked items any price, so that a day with few loads can be told. The standard deviation
-- is that of the day's prices as a whole population, so that days combine into months.
CREATE TABLE market_price_day (
    region_id integer NOT NULL,
    type_id   integer NOT NULL,
    day       date    NOT NULL,
    is_buy    boolean NOT NULL,
    loads     integer NOT NULL,
    samples   integer NOT NULL,
    mean      numeric NOT NULL,
    std_dev   numeric NOT NULL,
    median    numeric NOT NULL,
    highest   numeric NOT NULL,
    lowest    numeric NOT NULL,
    PRIMARY KEY (region_id, type_id, day, is_buy)
);

-- A finished month, from its days, kept for 5 years. The mean and standard deviation are those of all the month's samples. The median
-- is the median of the days' medians, which is not the median of the samples.
CREATE TABLE market_price_month (
    region_id        integer NOT NULL,
    type_id          integer NOT NULL,
    month            date    NOT NULL CHECK (EXTRACT(DAY FROM month) = 1),
    is_buy           boolean NOT NULL,
    days             integer NOT NULL,
    loads            integer NOT NULL,
    samples          integer NOT NULL,
    mean             numeric NOT NULL,
    std_dev          numeric NOT NULL,
    median_of_days   numeric NOT NULL,
    highest          numeric NOT NULL,
    lowest           numeric NOT NULL,
    PRIMARY KEY (region_id, type_id, month, is_buy)
);
