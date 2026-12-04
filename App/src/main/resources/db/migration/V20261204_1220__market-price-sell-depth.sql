-- What each load of the order book says about an item's sell side besides its price at the hub, so that a hub price only a few
-- asks hold up can be told from one the whole region charges (documentation/jita-scammer.md). Figures only: no rule reads them yet.
-- Rows stored before this migration, and rows from a load that did not work them out, have them null; the next load fills them.
ALTER TABLE market_price
    -- the sell orders at the hub
    ADD COLUMN hub_sell_orders          integer,
    -- the newest ESI "issued" among the hub's sell orders that its sell price is worked out from. ESI sets "issued" when an order
    -- is placed and again when its price is changed. Null when the hub has no sell order.
    ADD COLUMN sell_price_set_at        timestamptz,
    -- the cheapest sell order in the region away from the hub station. Null when there is none.
    ADD COLUMN outside_lowest_sell      numeric(20, 2),
    -- the units for sale in the region away from the hub station priced below the hub's sell price. Null when the hub has no
    -- sell price.
    ADD COLUMN outside_units_below_sell bigint;
