-- The buy and sell price of every item at a trade hub, worked out from the region's whole order book each time it is loaded. Public
-- data shared by all users, so there is no owner, and deleting an account or a character never removes it. The whole of a region
-- is replaced by each load. The orders themselves are not kept, and the per-item prices of plans and projects (jita_order) are separate.
--
-- A side with no orders at the hub has no price, and an item with neither has no row.
CREATE TABLE market_price (
    region_id integer        NOT NULL,
    type_id   integer        NOT NULL,
    sell      numeric(20, 2),
    buy       numeric(20, 2),
    -- when ESI last confirmed that the book these prices come from was its current copy
    as_of     timestamptz    NOT NULL,
    PRIMARY KEY (region_id, type_id),
    CHECK (sell IS NOT NULL OR buy IS NOT NULL)
);
