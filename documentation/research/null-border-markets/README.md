# Null-border markets: do systems near null sec pay more than Jita?

A one-off study begun on 2026-12-26, at the developer's request, of the theory that the high-sec systems closest to null sec are
more profitable to sell in than Jita. **Steps 1 and 2 of the plan are done: one snapshot of asking prices. Nothing here shows what
sells.**

## Result so far

**The snapshot gives no support for the theory.** Near-null systems ask more than Jita, but so do other high-sec systems far from
null.

| Systems with 50 or more player sell orders (medians) | Near null | Matched control | Low sec |
|---|---|---|---|
| Systems | 26 | 26 | 6 |
| Ask / Jita ask, for the items stocked | 1.42 | 1.40 | 1.26 |
| Items with a net margin of 10% to 100% | 33.9% | 27.7% | 31.3% |
| Items with a net margin over 100% | 25.6% | 25.9% | 14.8% |

- **Same items, system pair by system pair:** the near-null price is 1.002 times the control price (13 pairs share 10 or more
  items; dearer near null in 8, p = 0.58). The median difference in the 10% to 100% share is -0.8 points.
- **Item by item across the groups** (added after the first run): 2,200 items, median ratio 0.925, dearer near null for 822 and
  cheaper for 1,307. Without Stacmon and Orvolle: 1,532 items, median ratio 1.000, 675 dearer and 766 cheaper.
- **Changing the threshold** to 20 or 200 orders, or the courier rate to 100 or 1,000 ISK/m³, does not turn this into a clear
  lead for near null. At 200 orders the control has the larger 10% to 100% share (45.7% against 40.9%, 12 systems each).
- **Near-null markets are not empty, but many systems have none:** 49% have 50 or more player orders (38% of all far high sec),
  and 36% have no sell order at all, which matches the share without an NPC station.
- **Stacmon and Orvolle** are large near-null markets with many items in the 10% to 100% band (1,135 and 1,075). Their matched
  controls have 420 (Leremblompes) and 844 (Jufvitte). Two systems cannot show that null sec is the reason. They may still be
  worth a look as places to sell.
- **Low sec** is a small group. Four of the 12 systems have no sell order. Its margins depend on the courier assumption (31.3% at
  900 ISK/m³ and 6%, 37.7% at high-sec rates).

The plan said to stop here if the near-null markets were nearly empty, or their price gaps no bigger than the control's. The second
is the case, so Step 3 (watching sales for 2 to 4 weeks) is not recommended as planned.

## Method

| | |
|---|---|
| Near null (group 1) | High sec (security 0.45 and up) within 3 gate jumps of a null system: 53 systems, 8 of them with no all-high-sec route to Jita |
| Control (group 2) | High sec 6 or more jumps from null (1,066 candidates). One per near-null system, without replacement, closest in order count and jumps from Jita |
| Low sec (group 3) | For each null system with a gate out of null and no high sec within 3 jumps, its closest low-sec systems: 12 |
| Hubs | Jita, Amarr, Dodixie, Rens and Hek are in no group |
| Data | Sell orders of 24 regions (1,134 pages, 902,616 orders in study systems and hubs), 2026-12-26 12:33 UTC |
| NPC orders | Left out (duration 365 days): 287,479 orders. They cost the same everywhere and made most "shared items" identical |
| Price | As EveAssist prices Jita: the volume-weighted average of the cheapest 5% of the volume, over a whole system |
| Profit | Local ask after 3.375% sales tax and 1.5% broker fee, less Jita 4-4 ask and courier |
| Courier | High sec 300 ISK/m³ plus 1% collateral; low sec 900 ISK/m³ plus 6% (collateral and an assumed 5% loss). Both are guesses |

## Limits

- **Asks only.** A high ask need not sell. Margins over 100% are shown apart because they are unlikely to.
- One snapshot, on 26 December.
- The bands count items, not ISK. They say nothing about how much could be sold.
- No player-structure orders appeared in any study system, so structure markets are not measured.
- Matching is on order count and distance from Jita only.

## Running it

Needs the dev database (for the SDE) and `requests`. `data/` is not committed.

```sh
python3 -I select_systems.py data
python3 -I fetch_orders.py data      # one snapshot, a few minutes
python3 -I analyze.py data           # report to the screen; also writes data/systems.csv
```
