# Cross-hub markets: would other trade hubs find more opportunities?

A one-off study made on 2026-12-08, at the developer's request, of whether reading the markets of the other four high-sec trade
hubs (not only Jita 4-4, see [Price source](../../requirements/market-logistics.md#price-source)) would find opportunities that
EveAssist misses, and whether it is worth building.

## Findings

1. **Buying in a smaller hub never beat buying in Jita, for goods bought to resell.** Of 3,580 item and hub pairs where a smaller
   hub's ask is more than 10% under Jita's listing price, 788 have Jita history in the app and **1 passes** the analysis filters
   (Templar I from Hek, about 11M ISK a day). Every sampled pair that passed when selling in a smaller hub was cheapest to buy in
   Jita. **This does not extend to materials** (finding 4).
2. **Selling to buy orders in another hub is not worth building.** Across all 20 hub pairs, 68 items clear a 5% return after the
   courier, and filling every such buy order once is worth about 64M ISK in all. Most are SKINs and other items listed at mistaken
   prices. Buy orders are firm bids, so the market closes these gaps.
3. **Listing sell orders in a smaller hub is worth building into market analysis.** Of 1,200 sampled pairs, 12 pass the
   analysis filters, which scales to **about 160 pairs (roughly 80 to 280)**: about 50 items the developer already builds and
   110 trade items. Each is worth **10 to 24M ISK a day**. The gaps are in traded prices, not only in asks: the smaller hub's
   30-day traded median is above Jita's own 30-day traded median (Widow +28% in Rens, Torrent +25% and XL Torpedo Launcher II
   +38% in Amarr, Ultratidal Entropic Disintegrator II about +100% in Dodixie and Rens, Large Remote Repair Augmentor II +173%
   in Hek).
4. **Materials are often cheaper outside Jita.** Of 1,566 recipe materials with a Jita price, 582 are cheaper at another hub
   after the courier. Measured against Jita's 30-day traded median rather than its current ask:

   | Materials cheaper at another hub | Count |
   |---|---|
   | Cheaper than Jita's traded median by 5% or more | 127 |
   | Cheaper only because today's Jita ask is above its traded median (the pattern in [Jita scammers](../../jita-scammer.md)) | 160 |
   | No Jita history in the app to judge by | 295 |

   The 127 include T1 hulls that T2 ships are built from (Hurricane 5% cheaper in Rens, Brutix 5% in Dodixie), capital parts
   (Capital Jump Drive 8% in Amarr, Capital Scalar Capacitor Unit 8% in Dodixie) and Templar I (18% in Hek).
5. **Hauling cost hardly matters.** The items that pass are valuable and small: at 100, 300 and 1,000 ISK/m³, 13, 12 and 11
   sampled pairs pass. The 1% collateral charge costs more than the volume.
6. **Volume decides.** About 43% of the sampled candidates traded on fewer than 10 of the last 30 days. The ones that pass sell
   about 1 unit a day in the smaller hub, so a 10% share is one sale every week or two per item.

## Method

| | |
|---|---|
| Hubs | Jita 4-4 (The Forge), Amarr VIII (Domain), Dodixie IX-19 (Sinq Laison), Rens VI-8 (Heimatar), Hek VIII-12 (Metropolis), station ids checked in the SDE |
| Order books | Each region read whole by `fetch_orders.py` at about 14:00 UTC on 2026-12-08 (419, 194, 122, 76 and 124 pages, 42 seconds in all); every region's pages had one `Last-Modified` |
| Price | As EveAssist prices Jita: the volume-weighted average of the best orders making up 5% of the volume, at the hub station only |
| Fees | Sales tax 3.375% and broker fee 1.5% for a sell order, sales tax only for a sale to a buy order (the [market analysis](../../requirements/market-analysis.md) defaults) |
| Courier | 300 ISK/m³ (packaged volume) plus 1% of the price as collateral, tried also at 100 and 1,000 ISK/m³. Assumed: no current Red Frog rate card was found, and an undated forum thread quotes a flat fee per route |
| Candidates | `gaps.py`: every item, every ordered pair of hubs, both ways of selling. For the history sample, a listing gap over 10% and over 1M ISK a unit: 16,073 pairs into the four smaller hubs |
| History | `fetch_history.py`: a seeded random sample of 150 items the developer builds (from the stored analyses) and 150 trade-only items per smaller hub, 1,200 calls of `GET /markets/{region_id}/history` at 90 a minute. All answered 200 |
| Filters | The analysis defaults: traded on at least 10 of 30 days, at least 10M ISK a day, selling at most 10% of the daily volume |
| Sale price | The lower of the hub's listing price and its 30-day traded median, so that an inflated ask is not counted as profit |
| Checks | `evaluate.py` scales the sample up by hub and kind; `check.py` compares the passing items' traded medians with Jita's; `buy_side.py` and `materials_check.py` test findings 1 and 4 against the app's stored Jita history |

The scripts take the data folder as their argument, for example `python3 -I gaps.py <folder>`. The data (about 45 MB of
orders, prices and the history sample) is not committed.

## Limits

- One snapshot of each order book.
- 12 passing pairs is a small sample, hence the wide range in finding 3.
- Listing into a thin market lowers its price, so the first sale may be the best one.
- Selling in a hub needs a character there to manage the orders.
- The app keeps Jita history only for items in an analysis, so items outside them could not be checked against Jita's traded
  prices.

## What building it would take

- **Code shape.** `TradeHub` is a record of a region and a station, and `market_price` is keyed by region, so more hubs are
  more rows, not a new design.
- **Order books.** Four more regions are about 500 pages, under a minute every 30 minutes.
- **History.** The costly part: one call per item per region, at 100 calls a minute per IP, and the loader already meets 429s
  ([#92](https://github.com/tvogel8570/EveAssist/issues/92)). Reading history only for items whose hub price beats Jita's
  would keep it small.
- **Pricing rule.** The sale price rule here (the lower of the listing and the traded median) is close to rule 1 in
  [Jita scammers](../../jita-scammer.md); the two should share one rule.
