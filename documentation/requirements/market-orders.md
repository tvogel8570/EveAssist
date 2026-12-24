# Market orders

Status: draft, interview in progress (first two rounds done 2026-12-18).

EveAssist tracks the market orders of a user's characters, so that the user can see whether open orders are still
competitive, what they actually earned, and how to price the next order. It builds on **My orders** and **Sales history**
in [Market and logistics](market-logistics.md#market-features), and replaces them where the two differ.

## Scope

Decided by the developer on 2026-12-18.

- **Four views**: open order health, realized profit, pricing history and project profit.
- **Personal orders only**, for every character of the account that turns the feature on. Corporation orders come with
  the group phase. Orders and transactions that ESI marks as the corporation's are left out.
- **Orders at NPC stations only.** Player structure markets, which need a further scope, are not covered.
- **Background collection is opt-in per character** (decided 2026-12-18, replacing "signed-in only"). See
  [When it is fetched](#when-it-is-fetched).

## What is collected

A new feature that the account turns on. Linking then asks for the read-only scopes
`esi-markets.read_character_orders.v1` and `esi-wallet.read_character_wallet.v1`.

| Data | How far back ESI goes | ESI cache time |
|---|---|---|
| Open orders | current state only | 20 minutes |
| Cancelled and expired orders | 90 days | 1 hour |
| Wallet transactions | not stated in the OpenAPI spec | 1 hour |
| Wallet journal (broker fee, sales tax) | 30 days | 1 hour |

- **What is fetched is kept.** Unlike assets, a fetch adds to what is stored and never drops an older row. It is deleted
  when the character is removed or the account is deleted.
- **Gaps are shown.** A user who stays away more than 30 days loses the journal entries in between, and more than 90 days
  loses finished orders. The page says which period is incomplete, and profit for it is marked as estimated or missing,
  never shown as complete.
- **Price changes** of an order are recorded only as far as fetches happen to see them. ESI gives only the current price.

## When it is fetched

Decided by the developer on 2026-12-18.

- **While the user is signed in**, for every character of the account that has the permissions: each kind of data as
  soon as ESI's cache time has passed, and at once when the Market page is opened or refreshed. No switch is needed.
  Signed in means that the app's session has not ended: the user has not signed out, and has used the app within the
  session's 30 days.
- Each character has a switch, **collect while signed out**. While it is on, all four kinds of data are also fetched in
  the background with nobody signed in, at the same times.
- Turning the switch off stops that and **keeps** what was collected.
- Background collection **pauses** for an account nobody has signed in to for 30 days, and starts again at the next
  sign-in.
- Of the wallet journal, only the entries about trading are kept: broker fee, sales tax, market escrow, market
  transaction and market provider tax.

## Open order health (first slice)

The first slice is the collection above and this view.

- Every open order of all characters: item, character, station, buy or sell, price, quantity left of total, time left and
  the age of the data.
- **Outbid and undercut** orders are marked, with the best competing price and the difference. The user's own other
  orders, on any character, do not count as competition.
- **Only orders that apply at the station of the user's order count** (the developer decided on 2026-12-18):
  - A **sell order** is compared with sell orders at the same station. Cheaper orders elsewhere in the region are not shown.
  - A **buy order** is compared with every buy order whose range reaches that station: one at the station, one ranged to
    its solar system, one ranged a number of jumps that reaches the system, and region-wide ones. Orders of other
    regions never count. The jumps come from the SDE's solar system jumps.
- An order at the same price as the best competing one is marked **tied**.
- Orders are checked when the page is opened or refreshed, not in the background.

## Realized profit

- **Oldest stock first, all characters pooled**: purchases and builds of an item form one queue by date, and each sale
  takes from the front of it. This covers stock hauled from a buying or building character to a selling one.
- **Cost sources**: the delivered cost of a project for items built, and the price of the user's own buy transactions for
  items traded. A sale with neither is shown with its revenue and "cost unknown", and is not counted in profit.
- **Fees** are the actual broker fee and sales tax from the wallet journal. Where the journal entry is missing, they are
  estimated from skills and standings and marked as estimated.

## Pricing history

For the user's own orders: how long each took to sell, at what price compared with the market at the time, and which
expired or were cancelled. It becomes useful only as data builds up.

## Project profit

Matched sales count toward the project whose units they took, giving actual profit and units sold beside the expected
ones. This changes [Market and logistics](market-logistics.md#market-features), where a sale goes to the oldest open
project first: with one queue, older bought stock is used up before a project's units.

## Page

One **Market** link in the menu, with tabs for orders, sales and profit, and history. The developer chose the orders
layout on 2026-12-18 from `documentation/mockups/market-orders.html` (layout A): **one table**, beaten orders first, with
the columns State, Item, Your price, Best competing, Difference, Left, Expires, Station and Side, in that order. The other
two tabs are not designed yet.

## Open questions

- **A transaction does not name its order.** Pricing history has to match them by item, station, price and time. How
  reliable that is has to be measured on real data.
- **Fees in the journal**: whether a broker fee or sales tax entry can be tied to its order or transaction has to be
  measured on real data.
- **Filled orders** are thought to appear in the order history as `expired` with no quantity left, since the states are
  only `cancelled` and `expired`. To be confirmed on real data.
- Stock that was owned before tracking started: may the user enter its cost by hand (see issue #8)?
- Contract sales and purchases also move stock. Do they join the same queue now, or with contract tracking?
- Is data kept for as long as the character is linked, or is there a limit?
