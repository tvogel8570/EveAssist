# Market analysis: design and build order

Status: drafted 2026-11-27. **The [order book](#order-book) and [history](#history) loaders (build steps 1 and 2) are
built**, step 3: the items, the run, its storage and plain pages, and step 4: the filters. The
[decisions below](#decisions-the-developer-2026-11-27) are **agreed**; the rest is **proposed**. Tech II was worked
out further on 2026-12-02 (blueprints that cannot be invented).
The requirements are in [Market analysis](../requirements/market-analysis.md), and the chosen page is
[mocked up](../mockups/market-analysis-page.html).

## Decisions (the developer, 2026-11-27)

| Question | Decision |
|---|---|
| Loading market data with no signed-in user | Yes, for the order book and the history |
| How often the order book is loaded | Every 30 minutes |
| An item whose history is not collected yet | Shown and marked |
| Analysis prices beside the per-item prices of plans and projects | Two sources are accepted for now |
| Choosing the cheapest parts | An estimate, worked out for a batch of 100 runs |
| A price history of our own (2026-11-29) | Statistics of each day for products and materials, kept like ESI's history. Collected before the ranking is built |
| Prices of a project started from an analysis | Copied from the analysis |
| How long history is kept (2026-11-29) | Daily rows for a rolling 60 days, and a summary of each month for 5 years |
| Items without a margin in the list (2026-11-29) | A checkbox includes or excludes them, instead of only sorting them last. Ticked at first |
| Daily high and low prices (2026-11-29) | Kept too |
| Region in the market tables (2026-11-29) | Included from the first migration. Only The Forge is loaded at first |

## Shape

```mermaid
flowchart LR
    esi[ESI]
    user([User])

    subgraph market[market: background, no signed-in user]
        orders[Order book loader]
        history[History loader]
        contracts[Contract loader<br/>built]
        snapshot[(Price snapshot)]
        daily[(Daily history)]
        offers[(Contracts)]
    end

    sde[sde, in memory<br/>recipes, market tree, kinds]

    subgraph analysis[industry / analysis: a user's request]
        run[Run]
        result[(Stored result)]
        page[Page<br/>sort, filter, breakdown]
    end

    esi --> orders --> snapshot --> run
    esi --> history --> daily --> run
    esi --> contracts --> offers --> run
    sde --> run
    user -- asks for a run --> run
    run --> result --> page
    page --> user
```

A run costs from stored data. The one thing it asks ESI for is the adjusted prices (see [Running an
analysis](#running-an-analysis)).

## Where the code lives

| Module | Adds | Notes |
|---|---|---|
| `esi` | Reading a region's whole order book and an item's market history | Public routes |
| `market` | The two loaders, their tables and a public read service: prices, history figures and blueprint copy prices for many items at once | Public data, so no viewer. |
| `sde` | The market tree, the items under a branch, each item's kind (tech level, capital ship, capital part), and each recipe's blueprint with whether NPCs sell it and, for Tech II, whether it can be invented | In memory, as the other industry data ([agreed](data.md#costing-in-memory)). `Recipe` does not name its blueprint today |
| `industry` | A feature folder `internal.analysis` (`domain`, `application`, `persistence`, `web`) | Uses `costing`, `facility`, `project` (for its defaults and to start a project) and `shared`. One line in the feature table of `ArchitectureRules` |

No new module dependency is needed: `industry` may already use `identity`, `sde` and `market`.

The choice between building and buying a part (**cheapest**) is new domain code. It goes in `costing`, because a project
could use it later.

## Market data

### Order book

**Built** (2026-11-29): `OrderBookLoader` and `OrderBookSchedule` in `market.internal`.

**Agreed:** an exception, like the public contract list, to fetching only for a signed-in user (see
[Background fetches](esi.md#background-fetches)). Plans and projects still fetch their prices only when a user asks.

- A loader reads `GET /markets/10000002/orders?order_type=all`, keeps Jita 4-4 orders, works out each item's buy and sell
  price with the existing `PriceRule`, and **stores only the prices**: one row per item in `market_price`
  (`region_id`, `type_id`, `sell`, `buy`, `as_of`). The region is The Forge, with prices from Jita 4-4. A run replaces the rows in one transaction.
- **Sell depth** (built 2026-12-04, the developer asked for it after [the Jita scammer check](../jita-scammer.md)). The loader
  also keeps the region's sell orders away from Jita 4-4, and stores four figures beside each item's price in `market_price`:
  - `hub_sell_orders`: how many sell orders Jita 4-4 has.
  - `sell_price_set_at`: the newest ESI `issued` among the sell orders `PriceRule` takes for the sell price. ESI sets `issued`
    when an order is placed and again when its price changes.
  - `outside_lowest_sell`: the cheapest sell order in The Forge away from Jita 4-4.
  - `outside_units_below_sell`: the units for sale away from Jita 4-4 priced below Jita's sell price.

  They are figures, not a rule: how a hub price only a few asks hold up is told from a real one is still open.
  `PriceSnapshotService.jita` reads them with the prices, in one query, so both come from the same load.
  - **An analysis run keeps them** (built 2026-12-04, the developer chose layout B of
    `documentation/mockups/analysis-sell-depth.html`). Each item's breakdown document gets a `market` part: the four figures,
    the time the order book was read, the history's traded average and units a day, the cost per unit, and the margin at
    Jita's price, at the cheapest sell order elsewhere and at the traded average. They are of the run, like the sale price:
    to see the market now, run the analysis again. A breakdown stored before has no `market` part, and its row shows none.
  - The row that opens under an item shows the market first, across the row (`MarketCheck`): a ladder of the cost, traded
    average, cheapest elsewhere and Jita price on a log scale, then four groups side by side (Jita sell side, elsewhere in
    The Forge, traded over the history's 15 days with Jita's price over the traded average, and the three margins). Nothing
    is coloured as good or bad, except that a negative margin is red, as elsewhere on the page. The margin formula is
    `Fees.sale`, which the run's own margin uses too.
  - **What an opened item shows** is a switch above the list, "Opening an item shows: Market · Build · Both", which the
    browser keeps (`localStorage`, as the filter layout is kept); **Market** when it keeps nothing. With Market, each item has
    a "Show how it is built" link for its own build (the developer, 2026-12-04: `documentation/mockups/analysis-market-first.html`,
    options A and C, C the default). The switch is a per-browser convenience, so another computer starts on Market. A breakdown
    stored before the market figures shows its build whatever is chosen.

  Orders in
  player structures count as away from the hub when ESI lists them in the region's book, though a structure's access list
  may keep a buyer out. Rows from before the change have the four null until the next load. **Cost:** the sell orders
  elsewhere stay in memory until the load is stored, roughly 30–40 MB for The Forge's sell side (about 280,000 orders on
  2026-12-04); an estimate, not yet measured.
- **`jita_order` and `jita_fetch` are not touched.** Plans and projects keep fetching item by item. Writing the book into
  those tables would mix an older bulk copy with newer per-item answers and their cached `ETag`s.
  - The cost: two sources of Jita prices, which can differ by a few minutes. Moving plans and projects to the snapshot
    would be its own change.
  - When the price share becomes a user setting, the snapshot needs the orders kept, or one price per share. Not built.
- **Pages are read at the same time** (`EsiClient.regionMarketOrders`). The client's other routes read pages one after
  another, which took 15.9 s for 30 pages on 2026-11-27, so about **222 s** for the book, of the **300 s** ESI keeps a
  copy. The concurrent read keeps the same check, that every page has one `Last-Modified`.
- A load that starts late in the 300 s fails the check. It then waits **half of the time the newer copy has left** and
  reads once more (the developer, 2026-11-30), which leaves the other half for the read. Until then it waited for that
  copy to expire and 5 seconds more.
  - ESI's best practices page says not to ask again before a copy expires. This second read asks for some pages of the
    newer copy a second time before then.
  - When this happens the log says which page differed and when, the `Last-Modified` and `Expires` of the first page and
    of that one, the rate limit tokens left, and how long the second read took.
- Only Jita orders are held while reading.
- When ESI says the book is unchanged and nothing is stored, or storing fails, the stored `ETag` of the whole book is
  forgotten, so that older prices are never confirmed as current. What is cached for single items stays.
- **Rate limit:** the loader leaves room for users by using 4 of the 8 simultaneous calls
  (`eveassist.market.orders.parallel`).
- **Every 30 minutes** (agreed), first after 2 minutes. `eveassist.market.orders.background` switches it off, and
  `initial-delay`, `interval`, `parallel` and `shutdown-wait` are properties there too.

**Measured** 2026-11-29 on the development computer, calling the built client and pricing against real ESI, with an
in-memory cache and a 512 MB heap limit. One load each, so a single sample:

| Pages at a time | Read | Heap at its highest | Tokens left of 12,000 afterwards |
|---|---|---|---|
| 4 | 16.7 s | 91 MB | 11,160 (420 calls) |
| 8, straight after | 13.2 s | 76 MB | 10,320 |

344,255 Jita orders were kept (45 MB while held) and gave prices for 19,234 items in under 0.2 s. All calls answered
200. The responses carried no error-limit header. Production gives the app 1,280 MB, three quarters of it for the heap.
**In the application**, run by the developer on 2026-11-29: the first scheduled load took **16.7 s** from its start line to
its stop line, reading and storing included, and stored prices for 19,234 items from 344,235 orders (17,131 with a sell
price, 18,104 with a buy price), 1.6 MB with the index. The next scheduled load, 30 minutes later,
replaced those rows in **16.5 s** (19,234 items from 344,117 orders).

**In production** (v0.4.0), from the logs of 2026-11-30, 03:30 to 17:00 UTC:

- The 15 loads from 03:30 to 10:30 each read in one pass and took **17.8 to 22.3 s**.
- The 11:00 load failed on an ESI 504.
- All **12** loads from 11:30 to 17:00 found that the pages changed while being read, waited for the next copy and took
  **5 m 46 s to 5 m 55 s**. They started at :00:54 and :30:54, and the copy they began on expired about 17 s later (the
  next one was due at :06:11 or :36:11). The likely cause is that ESI's expiry times moved around its 11:00 downtime,
  which has not been confirmed.
- Slow loads come and go. From 2026-11-30 18:00 to 12-01 12:31, **13 of 38** were slow (5 m 45 s to 5 m 54 s) and the
  others took 15 to 20 s. The newer copy's expiry moved from :06:11 to :06:15 over that time. A read seems to cross
  the expiry or not by a few seconds, so the downtime is a doubtful explanation.

### History

**Built** (2026-11-29): `HistoryLoader`, `HistorySchedule`, `HistoryRules` and `MarketHistoryRepository` in
`market.internal`, with `SdeService.marketProducts()` for the items. From 2026-12-25 it also reads
`SdeService.planetaryProducts()`, 68 items (see [Planetary industry](planetary.md)); the figures of the run below are
from before that.

**In the application**, run by the developer on 2026-11-29: the first pass read **4,030 items in 2 m 52 s** (about 23 a
second at 4 at a time), with **none failed**. It stored 162,117 day rows for 3,791 items (2026-09-30 to 11-28; 239 items
had no trade in those 60 days), 44,192 month summaries for 3,919 items (the 12 months 2025-11 to 2026-10), 18 MB and
5.2 MB with their indexes, and an `ETag` for every item. **Not seen:** a later day's pass, and how many items it finds
unchanged. The remaining error limit was not logged.

- For each item an analysis could rank (published manufacturable products with a market group), and each planetary
  product, `GET
  /markets/10000002/history?type_id=`. ESI replaces the answers once a day at about 11:05 UTC (its copies were dated
  11:03 and 11:05:50), so an item is **due** when it was last read before the latest **11:10 UTC**.
- The loader starts after 3 minutes and then every **15 minutes**. A run with nothing due asks ESI nothing, so the new
  day, a restart and failed items are all picked up this way. `eveassist.market.history.background` switches it off, and
  `initial-delay`, `interval`, `parallel` (4) and `shutdown-wait` are properties there too.
- Items are asked for in chunks of 40, and each is stored in its own transaction. A chunk that brings nothing ends the
  run. An item that fails stays due.
- **The ESI client caches each item's `ETag` and expiry**, as for other routes (the developer asked for it on
  2026-11-29), one `esi_cache` row an item. An unchanged answer is not sent again: the item is marked as read and what is
  stored stays.
  - The loader forgets an item's `ETag` before its **first read of a month**, and when it has never read it: a finished
    month is summarised from the days ESI sends.
  - It also forgets it when storing fails.
  - How often ESI answers "unchanged" from one day to the next has **not been seen**. The loader's log line counts it.
- An item that never traded answers with an empty list (seen 2026-11-29).
- ESI's daily `average` is [not defined and is to be treated as an estimate](../requirements/market-analysis.md#the-ranking).
- The route's answers carry the **error limit** headers and no rate-limit headers. At the end of a run the loader logs
  the **lowest error allowance** its answers reported (`EsiResult.errorsLeft`), for the
  [checkpoint](esi.md#background-fetches) before a release. ESI counts errors from all of the app's calls against it.
- Stored as `market_history` (`region_id`, `type_id`, `day`, `volume`, `average`, `highest`, `lowest`, `order_count`).
  `market_history_fetch` (`region_id`, `type_id`) records when each item was read, so **"not collected yet" is different from "not traded"**.
- **Kept** (agreed): every day of the **last 60**, and a **summary of each month for 5 years**. An analysis uses only the
  days. Each pass writes the summaries first, then deletes days older than 60 and summaries older than 5 years.
  The first pass can fill all 60 days.
- `market_history_month` (`region_id`, `type_id`, `month`, `volume`, `days_traded`, `average`, `highest`, `lowest`,
  `order_count`): the totals of the month's days, with `average` **weighted by volume**. One odd trade can set `highest`
  or `lowest`.
  - Only a **finished month** is summarised, from ESI's answer, so a missed pass is made good by a later one.
  - A stored summary is **never replaced by one with fewer days traded**, because the oldest month in ESI's answer can be
    cut short.
  - The **first pass** fills the last **12 finished months**. ESI's answer reached back about 14 months (424 rows from
    2025-10-01, seen 2026-11-29). The rest of the 5 years builds up from there.
  - A month with no trade has no row.
  - At most 60 summaries and 60 days an item, so under 500,000 rows for 4,030 items.
- A day without a row counts as zero, as in the [measurement](../requirements/market-analysis.md#minimum-volume).
- About 4,000 requests: under **3 minutes** in the first pass. No rate limit is documented for the route, so the
  loader watches the error limit and the checkpoint in [Background fetches](esi.md#background-fetches) applies.

**In production** (v0.4.0), from the logs of 2026-11-30 (UTC):

- The first pass, at 03:31, read **4,065 items in 2 m 32 s**, none failed, lowest error allowance seen 100.
- The next day's data, from 11:16: **2,317 read in 1 m 59 s and 43 failed**. The first problem logged was an ESI
  **429** for the history route, which the OpenAPI spec lists no rate limit for. ESI's rate limiting page warns that
  some routes have a hidden limiter that answers 429. What set it off is not known: the first pass asked faster and got
  none. The run at 11:31 read the remaining **1,748 in 1 m 06 s**, none failed.
- **Unchanged from the day before: 0 of 4,065**, over those two runs. This is one day.
- On 2026-12-01 the pass from 11:16 read all **4,065 in 2 m 56 s** with no failure and no 429. So the 429 of the day
  before did not come back at the same time of day, with more items asked and a higher average rate. None unchanged,
  as expected: it was each item's first read of a month.
- A 420 or 429 from any route is logged with its `Retry-After` and limit headers and the group's answers in the last 1, 5 and
  15 minutes, and the log says how many calls were then refused without being sent.

### Own price history

**Built** (2026-11-29): `PriceStatistics` and `PriceStatisticsRepository` in `market.internal`, with
`SdeService.marketProductsAndMaterials()`. **Not yet run in the application.** The requirements are in
[Our own price history](../requirements/market-analysis.md#our-own-price-history). Only collection is built: nothing
reads it yet.

- After a load that brought prices, the order book loader keeps each tracked item's sell and buy price as a **sample**
  (`market_price_sample`). A load ESI answers as unchanged, or that fails, adds none.
- After every load, the days that are **over in UTC** are summed up into `market_price_day`, one row for each item and
  side: loads, samples, mean, standard deviation, median, high and low. Their samples are deleted in the same
  transaction. A day with fewer than half of 48 loads is marked by whatever shows it, from `loads`.
- The standard deviation is of the day's samples as a whole population, so days combine into months. Mean and deviation
  are stored to 6 decimals.
- `market_price_month` sums up each finished month from its days: the mean and deviation of all its samples, and the
  **median of the daily medians**, which is not the median of the samples. A stored month is never replaced by one with
  fewer samples.
- Days are kept 60 days and months 5 years.
- When days were summed up, the log says how many rows were written and how long the summing, the months and the
  removing took. The order book loader's own line includes that time.
- If storing the samples fails, the cached `ETag` of the book is forgotten, as when storing the prices fails.
- **Measured** 2026-11-29 with made-up prices for 4,640 items in an otherwise empty Postgres, using the migration and
  the repository's own statements: a day's 222,720 samples took 23 MB; summing that day up took **0.74 s** and deleting
  its samples 0.06 s; 60 days (556,800 rows) took 77 MB; summarising two months from them took **1.7 s**, which runs once
  a day. Not measured against the real database or the production one.

**In the application**, on 2026-11-30, run by the developer: the first summing of a day wrote **8,920 rows in 0.1 s**,
for a day of only 3 loads. **In production**, at 00:01 UTC on 2026-12-01, the first summing wrote **9,001 rows in 1.2 s**
for a part of a day (loads from 03:30 on). A full day of 48 has not been timed there.

### While data is missing

- With no price snapshot, **Run** is refused and says the market data is still being collected.
- An item with no history yet is **shown and marked "no history"**, and the volume filters do not hide it (agreed).

## Items and their kinds

**Built** (2026-11-29, the first part of build step 3): `SdeService.marketGroups()` and `marketProductsUnder`, with
`MarketProduct` saying each product's `TechLevel` and `ProductClass`.

- Loaded into memory with the other industry data. A branch gives every market product listed in it or below it.
- Left out: recipes that need the product itself, and products with no materials.
- The SDE has no mark for a capital ship, so `ProductKinds` lists the groups by id: Titan, Supercarrier, Carrier,
  Command Carrier, Dreadnought, Lancer Dreadnought, Force Auxiliary, Freighter, Jump Freighter and Capital Industrial
  Ship. **A new capital group has to be added there.**
- **Being built from capital parts does not make a ship a capital** (the developer, 2026-11-29): some Tech II ships use
  them, Black Ops among them.
- Capital parts are the two capital construction component groups. A structure is an item of the structure category, not
  a module or rig for one.
- Tech II is the meta groups Tech II and Structure Tech II, Tech III is Tech III, and everything else, with or without a
  meta group, is level one.
- **Tech II components are level one** by this rule: Advanced Components and Advanced Capital Components have no meta
  group, and are ranked and built as parts already ([checked](../requirements/market-analysis.md#tech-ii-blueprints)).
- **Built** (2026-12-02, the first part of step 6): `ProductKind.invented` says whether a product's blueprint **is
  invented**, that is, whether an invention job (`industryActivityProducts`, activity 8) makes it. Of 1,068 published
  Tech II products, 20 cannot be (the Polarized weapons and 8 ships). `MarketProduct` does not carry it.
- `ProductClass.POLARIZED_WEAPON`: the SDE has no mark for them (they are in the ordinary weapon groups), so
  `ProductKinds` lists the 12 products by id (34272 to 34294, even ids), as it lists the capital groups. **A new
  Polarized weapon has to be added there.**

## Running an analysis

**Built** (2026-11-29, `industry.internal.analysis`): the use cases `AnalysisEditing`, `AnalysisQueries` and
`AnalysisRuns`.

One use case, synchronous:

1. Load the analysis; take the level one items under its branches from `sde`, leaving out
   [recipes that need their own product](https://github.com/tvogel8570/EveAssist/issues/76), and the **Tech II items that
   cannot be invented** (built 2026-12-02, `ItemRules.fromNpcsOrContracts`), which follow the blueprint rule below.
   Invented Tech II is not ranked yet: it waits for [invention](invention.md), which takes the place of the typed cost
   per branch (the developer, 2026-12-02).
2. Read the price snapshot (`PriceSnapshotService`) for the items and everything below them. With no snapshot the run is
   refused. **Refresh the adjusted prices**, as costing a project does, because nothing else keeps them current. ESI
   keeps them for an hour, and a failed refresh uses the stored ones. **This departs from the first proposal that a run
   asks ESI nothing** (changed while building; for the developer's review).
3. For each item (`ItemEvaluation`), choose the parts to buy, cost it with `ProjectCosting` for 10 runs (1 for a capital
   ship or structure), and work out revenue, fees, margin and warnings.
4. Replace the stored result in one transaction, only if the analysis still has the version that was run.

- **`ProjectCosting` is reused unchanged**, with time value and contract fee zero. Selling fees and margin are the
  analysis's own, because a project's quote has no market fees. Margin is the profit after fees on the sale price.
- Its delivered cost **credits surplus parts** at the material price. The breakdown shows that line.
- An item with an unpriced material has **no cost, profit or margin**. One that cannot be sold at the selling basis has a
  cost and no margin.
- Jobs are cut at **least cost**, the built-in split of a project.
- **Blueprints** (`BlueprintOffers`), for level one items and parts, and Tech II ones that cannot be invented (built
  2026-12-02, [the developer's rule](../requirements/market-analysis.md#tech-ii)): one **NPCs sell** has no cost counted. One they
  do not sell is charged at its contract price per run, at ME 0 / TE 0, with a "rough" warning. One that neither
  offers marks its item **unobtainable**, and as a part it is **bought** (the developer, 2026-11-30). "NPCs sell" is
  that the SDE table `crpNPCCorporationTrades` lists the blueprint
  ([checked](../requirements/market-analysis.md#having-a-market-group-was-not-enough)). Contracts are asked for the
  copies at ME 0 / TE 0; where only better ones are offered their price is used and the item still costed at 0 / 0. A
  run asks for all those prices in **one read** before it costs anything (`MarketService.bpcPrices`).
- **Polarized weapons** (built 2026-12-02; the rule is the
  [developer's](../requirements/market-analysis.md#tech-ii)): always the contract source, **never
  unobtainable**. With no contract the offer is `NO_CONTRACT_PRICE`: the item has an `UNPRICED_BLUEPRINT` warning and
  **no cost, profit or margin**, as with an unpriced material, it is costed as a copy at ME 0 / TE 0, and as a part it
  is bought.
  - **The last contract price** is reused when no contract offers one (the developer, 2026-12-02; built the same day).
    Contracts that leave ESI's list are deleted (`ContractRepository`), so the price is kept in its own `market` table,
    `bpc_price_last` (`region_id`, `type_id`, `me`, `te`, `per_run`, `match`, `offers`, `runs_offered`, `as_of`), public
    data with no owner like the other market tables, which support may read.
  - `ContractPrices.recordLastPrices` prices every blueprint the open stored contracts offer copies of, at ME 0 / TE 0,
    and replaces those rows. A blueprint no longer offered keeps its row. It runs at the end of every loader run, even
    one that stopped early (a price is only replaced by a newer one), and after a single refresh
    (`MarketService.refreshContracts`). Its log line says how many were kept and how long it took.
  - `MarketService.lastBpcPrices` reads them. `BlueprintOffers` asks, in one read, only for the Polarized blueprints that
    `bpcPrices` gave nothing for, and makes an `EARLIER_CONTRACT` offer: costed as a contract one at ME 0 / TE 0, with
    the warnings `CONTRACT_BLUEPRINT` (rough) and `EARLIER_CONTRACT_PRICE`. The breakdown's `Built.earlierPriceFrom` is
    the quote's `as_of`, when that price was found. Other blueprints never use a kept price.
  - A Polarized blueprint with no current and no kept price keeps the `NO_CONTRACT_PRICE` offer.
  - Kept for every blueprint, not only the 12, so that the rule can be widened without waiting for prices to build
    up (the developer, 2026-12-02). One row per blueprint, region, ME and TE, updated in place, so it needs no
    retention rule: The Forge's contracts offered copies of **2,920** blueprint types on 2026-12-02, 1,075 of them at
    exactly ME 0 / TE 0.
  - **In the application**, run by the developer on 2026-12-02: the first loader run after the change read 281 new
    contracts and **kept 2,592 prices in 310 ms**, pricing and writing together, of an 11.9 s run. The table then held
    2,592 rows (921 priced from exact ME 0 / TE 0 copies, the rest from better ones), **360 kB** with its index, and a
    price for all 12 Polarized blueprints. One run on the development computer; not yet seen in production.
- **Parts.** Invented Tech II and Tech III parts are **bought**, because their blueprint cost is not worked out, except
  capital parts, which are built at ME 10 / TE 10. A Tech II part that cannot be invented follows the blueprint rule.
- **Cheapest** (`PartChoice` in `costing`, agreed as an estimate): a part's unit cost is its materials, at their
  cheapest, plus its job fee, worked out once per run for a batch of 100 runs, and compared with its price. A part with
  no price is built. A part with a price is bought when its materials cannot be priced. A recipe that leads back to itself
  buys that part.
- **Fees** are three typed figures (sales tax and broker fee in percent, and a flat fee), applied as they stand
  whatever the basis. `SellingBasis.startingFees` gives what choosing a basis fills in, worked out for a
  `TradingProfile` (Accounting, Broker Relations and both standings). Nothing gives it another profile than the assumed
  one (V, V, no standings) yet, and none is stored. A new analysis has the sell order's. The flat fee is paid once a batch, shared by its units, and taken from the profit, not added to the cost.
- **A second run** of an analysis while one is going is refused (in memory, per instance).
- **Measured** 2026-11-29, the built run and pages in a test copy of the application with the development SDE, price
  snapshot and adjusted prices, in a throwaway Postgres **with `fsync` off**, on the development computer, with one
  facility. Ranges are over two or three tries:

| | Ammunition & Charges (281 items) | Every top branch (2,868 items) |
|---|---|---|
| Run, storing included | 0.21 to 0.33 s | 0.56 to 0.87 s |
| Result page in a browser (200 rows) | 0.10 to 0.17 s, 462 KB | 0.09 to 0.12 s, 467 KB |
| Reading all stored rows | 4 ms | 12 ms |

  The page before a run was 352 KB, almost all of it the market tree (0.05 to 0.25 s to load), and building the tree took
  6 to 13 ms. The stored results of both analyses (3,149 rows) took **14 MB**, about 4.5 KB an item. Of the 2,868, 200
  had no margin. **Not measured here:** the production computer and database, or several users at once.
- **In production** (v0.4.0), one run by one user on 2026-11-30: **2,903 items in 2.23 s** by the run's log line, whose
  timer starts after the prices are loaded. The web server timed the whole request at **3.95 s**, and the result page
  loaded after it at **0.34 s**. Page loads before the run took 0.09 to 0.19 s, and saving settings 0.03 to 0.06 s. Where
  the rest of the request's time goes is not known. The development figures above had `fsync` off, so they do not
  compare directly. **Not measured:** several users at once.
- **The ranking is not yet usable for decisions:** 275 of the 2,868 showed a margin over 90%, headed by items such as
  the Praxis and the Gnosis whose blueprints cannot be bought. Step 4's filters are what remove them.

## Tables

**Market data is public and belongs to no account.** `market_price`, `market_history`, `market_history_month`,
`market_history_fetch` and `bpc_price_last` are keyed by region and item (and day or month). They have **no owner column and no foreign key to an account or a character**, so deleting either
**never deletes them**. Only the loaders replace rows, and only the retention rule above removes history. A test deletes
an account and checks that the history is still there.

The analysis tables are account-owned, with `ON DELETE CASCADE` from the account ([Ownership](data.md#ownership)):

| Table | Holds |
|---|---|
| `analysis` | `public_id`, `owner_account_id`, name, `version`, the settings (facility, builder, hauling, material price side, parts, selling basis, sales tax, broker fee and flat fee), the four filters, and the last run: when, which version and SDE, whether with a facility, how old its prices were |
| `analysis_branch` | The chosen market groups. The Tech II cost per run comes with step 6 |
| `analysis_skill` | The builder's skill levels, copied from the project defaults when the analysis is created |
| `analysis_result` | One row per item of the last run: the sortable columns as columns, warnings and flags, and the breakdown as a `jsonb` display document with a format version |

- **The breakdown is stored, not worked out when opened**, so it always agrees with its row. Like a project's costing it
  is a display document, never read back into domain objects. Estimated a few kilobytes an item, so about 10 MB for an
  analysis of everything. To be measured.
- Settings start as a **copy** of the project defaults. Changing the defaults later does not change an analysis.
- A market group that a new SDE no longer has is listed as missing, and the user removes it.

## Page

**Built so far** (2026-11-29, `industry.internal.analysis.web`), the plain version of build step 3, in the chosen layout:

- `/analyses` lists the analyses and makes one. `/analyses/{id}` has a breadcrumb, **Run**, rename and delete, the
  settings in two sections (**Groups**, the market tree with tick boxes; **Costing and selling**) saved by one button,
  and the result.
- The tree offers only branches that hold something an analysis ranks, with how many. A chosen branch it no longer
  offers is listed to be unticked.
- Choosing a selling basis asks for its starting fees (`/analyses/starting-fees`) and swaps the three fee boxes.
- A run with unsaved settings asks first. The result is a plain table, highest margin first, **200 rows at a time**.
  "No facility" is said once above it instead of on every row.
- The builder's skills in single blueprints are copied from the project defaults and **cannot be changed on the page
  yet**.

**Filters** (step 4, 2026-11-30):

- A bar above the result: the fewest days traded of 15, the least ISK a day, **Also unobtainable blueprints** and
  **Items without a margin**. A change is stored with the analysis and **draws the list alone again** (htmx), at once,
  or 2 seconds after typing. It does not change the version.
- The list says how many each filter hides, each item counted under the first that hides it: volume, then
  unobtainable, then no margin. An item with no history yet passes the volume filters.
- `AnalysisQueries.result` reads the whole stored result and filters it in memory (`ResultFiltering`); reading 2,868
  rows took 12 ms. Step 5's sorting may move both into the query.
- A run stores each item's days traded, units and ISK a day (`MarketHistoryService`, over the 15 days that end with the
  latest day stored for any item) and whether it is unobtainable. **The price warning** compares the price the selling
  basis uses with 1.3 times the 15-day average, worked out when the run is made (the developer, 2026-11-30).
- The migration marks every result stored before it as out of date.

Measured 2026-11-30 on a copy of the development data (disk syncing off), with a facility chosen:

| Run | Items | Time |
|---|---|---|
| All groups | 2,868 | 0.5 to 0.9 s |
| Ammunition | 281 | 0.2 s |
| Ships | 255 | 0.2 s |

Reading the contract prices of the 2,418 blueprints no NPC sells took **50 to 60 ms**. Asked one at a time, as the
filters were first built, 1,236 of them took 2.2 to 2.5 s and a run of all groups 2.9 to 4.0 s. The first run right
after loading a database, before its statistics were refreshed, once took 55 s.

The rest of this section is **not built**: sorting, the breakdown panel and its circle, the widening and CSV (step 5).

- Sorting and filtering are **queries on `analysis_result`**: thousands of rows are quick to cost and heavy to send. Long
  lists use "show more", as inventory does. A checkbox, **Items without a margin**, includes or excludes them
  (agreed, ticked at first), and the page says how many there are. When they are included, they, and any item with no value in the sorted
  column, come last in both directions.
- The volume filters, the unobtainable and no-margin checkboxes and the sort change the list at once. Groups and settings mark the result
  as out of date until **Run again**. So does a change of the chosen **facility's values** after the run (2026-11-29).
- The breakdown panel is an htmx fragment. Layout, the circle on a row, the widening from 1440 px and the breadcrumb
  follow the [mockup](../mockups/market-analysis-page.html).
- **Start a project** (changed 2026-12-06, the developer: from all the marked items, no plan, no link back): a new use case in
  `project` that creates a Draft from several products. `ProjectEditing.startFrom(viewer, command, prices)` and `start(plan)` share
  one private method that creates the Draft with the account's defaults. `source_plan_id` stays null.
  Quantities are each item's `unitsMade` from the analysis. A part is in `boughtParts` only when every offered item that uses it bought it. Each item's **analysis cost and margin** are stored on the project's product (`project_product.analysis_unit_cost` and
  `analysis_margin_percent`, nullable, migration `V20261206_2130`), shown beside the project's own, and **no analysis id is stored**. The public port in
  `industry` is a record such as `ProjectItemOffer(TypeId, quantity, Set<TypeId> boughtParts, analysisCost, analysisMargin)`,
  since `project` may not use `analysis`: it also lists the parts the analysis built, so that
  `ProjectEditing.boughtForAll` can leave a part built when any item built it. **Built 2026-12-06 (step 1):** the migration, `ProjectItemOffer`,
  `StartProjectFromItemsCommand`, `startFrom` and `AnalysisFigures`, with `StartFromItemsTest` and `ProjectEditingIT`. **Step 2** (`AnalysisQueries.offersFromMarked`) and **step 3** (`ProjectEntry.startFromItemsAndCost`, which fetches the prices of everything the
  items need, current ones and not the analysis's, then costs) are built too, so a project's cost can differ a little from the figures it keeps. **Step 4** (the page, chosen from [the mockup](../mockups/analysis-start-project.html): option B opening A, with editable quantities) is built:
  a bar at the foot of the analysis page while items are marked, `GET /analyses/{id}/start-project` for the dialog and `POST` to start, then the project opens.
  The post takes the items marked at that moment and the quantities typed, so an item marked since the dialog opened takes the analysis's quantity. A quantity
  of 0 leaves the item out (2026-12-08): the controller drops it before the command is made, so it adds no price to fetch, no bought or
  built part and no blueprint terms, and when all are 0 nothing starts. The command still refuses a quantity outside 1 to 1,000,000
  before anything is priced (a 0 would divide by zero in the recipes). A quantity over a project's
  limit of 1,000,000 is refused by `InvalidQuantityException`; the analysis's step must clamp or say so. Missing prices are fetched between two short transactions, as `PlanEntry.addProduct`
  does. **Prices (changed 2026-12-06, the developer): current Jita prices fetched when the project starts, not the ones the analysis used.** The
  breakdown holds one unit price for each bought item, and a project needs both sides of every price, so copying them would price the project
  differently from any other. **Built 2026-12-06 (the blueprint terms):** each item the analysis built, products and parts, goes to the project as a typed item with the
  ME, TE and blueprint cost per run the analysis costed it at, so a capital ship is not costed at ME 10 / TE 20, nor a contract copy at no blueprint
  cost (`AnalysisBreakdownV1.Built.blueprintCostPerRun`, optional: a result stored before has none, and its items keep the project's defaults;
  `ProjectItemOffer.terms`). An item built from invented copies is left to the project's invention settings. A part built for several items takes the
  dearer terms (the lowest ME, then the highest cost per run, then the lowest TE), as a bought part is bought only when every item bought it.
  **Not built yet:** the analysis's facility, research facility, builder and selling; a project started this way takes the account's project
  defaults for those, as one started from a plan does. The analysis's parts mode is
  carried only as the parts it bought. Time value and contract fee, which an analysis leaves out, come from the project defaults.

## Privacy and export

`analysis` data has an `AccountDataSource` from its first migration, so it is in the export and the deletion count. The
items a user marks (`analysis_mark`, 2026-12-04: by analysis and type, with the time and the margin when marked) are listed
with their analysis. It
lists what the user chose, not the results, which a run gives again. Support may not read the analysis tables. The
privacy statement changes with it ([#63](https://github.com/tvogel8570/EveAssist/issues/63)). The market tables hold
public data only.

## Build order

Each step is merged on its own, with its tests, and is useful or observable by itself.

| Step | Delivers | Checked by |
|---|---|---|
| 1. Order book | Concurrent page read, loader, `market_price` | Stored prices match the per-item path for the same orders; load time, tokens and memory in dev |
| 2. History | Loader and tables | A full pass in dev, with the error limit watched |
| 3. First ranking | `sde` additions, `analysis` tables, named analyses, branches, Tech I run with cheapest parts, a plain sorted list | A few items worked by hand against the result |
| 4. Filters | Volume filters, price warning, hiding unobtainable blueprints, contract prices | Cases from the measured data (Gnosis, a thin item, a copy-only blueprint) |
| 5. Page | Settings sections, panel, sorting, show more, CSV, breadcrumb | Browser tests; a look at 1440 px and below |
| 6. Tech II and projects | Whether a Tech II blueprint can be invented, the blueprint rule for Tech II that cannot be, and the last contract price (built 2026-12-02), invention in place of typed costs per branch (the developer, 2026-12-02), Start a project | An analysis item and the project started from it have the same materials and blueprint cost, and the same install cost while the adjusted prices are unchanged |

## Open questions

None at present. Left to measure: summing up a full day of 48 order book loads in production, an analysis run with
several users at once, and whether later days' history passes also find nothing unchanged.
