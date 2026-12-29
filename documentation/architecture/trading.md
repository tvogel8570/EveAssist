# Trading

Status: **proposed**. Added 2026-12-18 for [Market orders](../requirements/market-orders.md), issue #138.

The `trading` module holds what is about a user's own trading. It depends on `identity`, `characters`, `esi`, `sde` and
`logging`. `market` stays as public prices that take no viewer.

## Collection

- `OrderFetch` reads one character's four routes and stores them. It takes no viewer, and serves the signed-in refresh
  (`MarketOrdersService`) and the poller (`OrderPoller`) alike. One in-memory set stops two reads of a character
  overlapping.
- The ESI client does not ask again before a route's cache time, so the poller keeps one `next_poll_at` per character, in
  `trading_poll_state`:
  the earliest expiry of the four.
- Wallet transactions have no pages. The client walks back with `from_id` until it reaches the newest stored id, and
  forgets its cached first page when a later one fails, or the rows would never be asked for again.

## Storage

Rows accumulate and are removed only with the character (`ON DELETE CASCADE`).

- `character_order` has one row per order. An order that leaves the open list is `gone` until the history says
  `cancelled` or `expired`.
- `character_order_price` gets a row when a fetch sees a new price.
- `character_market_gap` records a period ESI no longer has: the last successful fetch was longer ago than ESI keeps the
  data (90 days for order history, 30 for the journal).
- The fetch state is in `character_fetch`, under the module's own kinds.
- These rows are **in the account export**, unlike other ESI data, because ESI cannot give them again. To be confirmed
  by the developer.

## Background

`OrderPollSchedule` looks every minute (`eveassist.trading.background=false` turns it off, as tests do). A character is
read when its account has the feature on, it has the scopes, its `trading_poll_state` time has passed, and either its
account has a live session, or its switch is on and the account was signed in to within 30 days.
`TradingBackgroundRepository` and `CharactersInBackground` are the only ways in with no viewer, checked by ArchUnit.
`identity` provides the live sessions and the last sign-in (`SignIns`).
