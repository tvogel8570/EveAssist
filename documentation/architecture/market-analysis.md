# Market analysis: design and build order

Status: drafted 2026-11-27. Nothing here is built. The [decisions below](#decisions-the-developer-2026-11-27) are
**agreed**; the rest is **proposed**, for the developer's review before any migration or code.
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
| Prices of a project started from an analysis | Copied from the analysis |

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

A run reads only stored data. It asks ESI nothing, so its time does not depend on ESI.

## Where the code lives

| Module | Adds | Notes |
|---|---|---|
| `esi` | Reading a region's whole order book and an item's market history | Public routes |
| `market` | The two loaders, their tables and a public read service: prices, history figures and blueprint copy prices for many items at once | Public data, so no viewer. `bpcPrice` takes one blueprint today |
| `sde` | The market tree, the items under a branch, each item's kind (tech level, capital ship, capital part), and each recipe's blueprint with whether it has a market group | In memory, as the other industry data ([agreed](data.md#costing-in-memory)). `Recipe` does not name its blueprint today |
| `industry` | A feature folder `internal.analysis` (`domain`, `application`, `persistence`, `web`) | Uses `costing`, `facility`, `project` (for its defaults and to start a project) and `shared`. One line in the feature table of `ArchitectureRules` |

No new module dependency is needed: `industry` may already use `identity`, `sde` and `market`.

The choice between building and buying a part (**cheapest**) is new domain code. It goes in `costing`, because a project
could use it later.

## Market data

### Order book

**Agreed:** an exception, like the public contract list, to fetching only for a signed-in user (see
[Background fetches](esi.md#background-fetches)). Plans and projects still fetch their prices only when a user asks.

- A loader reads `GET /markets/10000002/orders?order_type=all`, keeps Jita 4-4 orders, works out each item's buy and sell
  price with the existing `PriceRule`, and **stores only the prices**: one row per item in `market_price`
  (`type_id`, `sell`, `buy`, `as_of`). A run replaces the rows in one transaction.
- **`jita_order` and `jita_fetch` are not touched.** Plans and projects keep fetching item by item. Writing the book into
  those tables would mix an older bulk copy with newer per-item answers and their cached `ETag`s.
  - The cost: two sources of Jita prices, which can differ by a few minutes. Moving plans and projects to the snapshot
    would be its own change.
  - When the price share becomes a user setting, the snapshot needs the orders kept, or one price per share. Not built.
- **Pages must be read at the same time.** The client reads pages one after another and gives up when their
  `Last-Modified` changes. Measured 2026-11-27: 30 pages took 15.9 s, so about **222 s** for 419 pages, of the **300 s**
  ESI keeps a copy. Eight at a time took **32 s** with one `Last-Modified` (11 MB compressed). The client gets a
  concurrent read that keeps the same check.
- A load that starts late in the 300 s fails the check. It then waits for the next copy and tries once more.
- Only Jita orders are held while reading, so memory does not grow with the whole book. To be measured against the
  production memory limit.
- **Rate limit:** about 840 of 12,000 tokens in 15 minutes for each load. The loader leaves room for users: it uses
  fewer than the 8 simultaneous calls (4 is the starting value, so its time must be measured again).
- **Every 30 minutes** (agreed), with a switch, first delay and interval as properties, like the contract loader's.

### History

- For each item an analysis could rank (published manufacturable products with a market group), `GET
  /markets/10000002/history?type_id=`. The route expires daily at 11:05 UTC, so one pass a day after that.
- Stored as `market_history` (`type_id`, `day`, `volume`, `average`, `order_count`), keeping 30 days. `market_history_fetch`
  records when each item was read, so **"not collected yet" is different from "not traded"**.
- A day without a row counts as zero, as in the [measurement](../requirements/market-analysis.md#minimum-volume).
- About 4,000 requests: some **10 minutes** at the 7 a second seen. No rate limit is documented for the route, so the
  loader watches the error limit and the checkpoint in [Background fetches](esi.md#background-fetches) applies.
- A restart continues with the items not read since the last 11:05.

### While data is missing

- With no price snapshot, **Run** is refused and says the market data is still being collected.
- An item with no history yet is **shown and marked "no history"**, and the volume filters do not hide it (agreed).

## Running an analysis

One use case, synchronous, with the page's busy state:

1. Load the analysis and its settings; take the items under its branches from `sde`, leaving out
   [recipes that need their own product](https://github.com/tvogel8570/EveAssist/issues/76).
2. Load once, for all items: prices, history figures, adjusted prices, blueprint copy prices and the facility.
3. For each item, choose the parts to buy, cost it with `ProjectCosting` for 10 runs (1 for a capital ship or structure),
   and work out revenue, fees, margin and warnings.
4. Replace the stored result in one transaction.

- **`ProjectCosting` is reused unchanged**, with time value and contract fee zero. Selling fees and margin are the
  analysis's own, because a project's quote has no market fees.
- Its delivered cost **credits surplus parts** at the material price. The breakdown shows that line.
- Jobs are cut at **least cost**, the built-in split of a project.
- **Cheapest** (agreed as an estimate): a part's unit cost is its materials, at their cheapest, plus its job fee, worked out once per run of the
  analysis for a batch of 100 runs, and compared with its price. It is an estimate: rounding at the real batch size can
  differ. A part with no price is built. A recipe that leads back to itself buys that part.
- **Time:** about 1 s for all 4,030 items ([timed](../requirements/market-analysis.md#how-long-a-run-takes)), so no
  background job. A second run of the same analysis while one is going is refused.

## Tables

Account-owned, with `ON DELETE CASCADE` from the account ([Ownership](data.md#ownership)):

| Table | Holds |
|---|---|
| `analysis` | `public_id`, `owner_account_id`, name, `version`, the settings (facility, builder, hauling, price basis, parts, selling basis, fee percents, volume filters, show-unobtainable), and the last run: when, which version and SDE, how old its data was |
| `analysis_branch` | The chosen market groups and the Tech II cost per run typed for a branch or sub-group |
| `analysis_skill` | The builder's skill levels, copied from the project defaults when the analysis is created |
| `analysis_result` | One row per item of the last run: the sortable columns as columns, warnings and flags, and the breakdown as a `jsonb` display document with a format version |

- **The breakdown is stored, not worked out when opened**, so it always agrees with its row. Like a project's costing it
  is a display document, never read back into domain objects. Estimated a few kilobytes an item, so about 10 MB for an
  analysis of everything. To be measured.
- Settings start as a **copy** of the project defaults. Changing the defaults later does not change an analysis.
- A market group that a new SDE no longer has is listed as missing, and the user removes it.

## Page

- Sorting and filtering are **queries on `analysis_result`**: thousands of rows are quick to cost and heavy to send. Long
  lists use "show more", as inventory does. Items without a value sort last in both directions.
- The volume filters, the unobtainable switch and the sort change the list at once. Groups and settings mark the result
  as out of date until **Run again**.
- The breakdown panel is an htmx fragment. Layout, the circle on a row, the widening from 1440 px and the breadcrumb
  follow the [mockup](../mockups/market-analysis-page.html).
- **Start a project:** a new use case in `project` that creates a Draft from one product. Today a project starts only
  from a plan. It takes the analysis's settings, the item's choices of parts, ME, TE and blueprint cost, and **the prices
  the analysis used** (agreed), so the breakdown stores them. Time value and contract fee, which an analysis leaves out,
  come from the project defaults.

## Privacy and export

`analysis` data gets an `AccountDataSource`, so it is in the export and the deletion count from the first migration. The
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
| 6. Tech II and projects | Typed costs per branch, Start a project | An analysis item and the project started from it have the same materials and blueprint cost, and the same install cost while the adjusted prices are unchanged |

## Open questions

None at present. Left to measure while building: the loader's time at 4 calls at once and its memory against the
production limit, the size of a stored result, and the history pass against the error limit.
