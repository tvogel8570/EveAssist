# Jita scammers: testing two filters on the analysis results

A one-off check, made on 2026-12-04, of two proposed rules for telling a scam price at Jita 4-4 from a real selling opportunity.
It covers every item whose **most recent** analysis row has a margin above 25%: 1,500 items from the three stored analyses
("t2" run 2026-12-04, "2nd" run 2026-12-03, and "everything" run 2026-11-30 for the 310 items that only it covers).

The motivating pair:

- **Simple Asteroid Mining Crystal Type B I**: a scam price. A few Jita asks are far above the rest of the region.
- **Expanded Probe Launcher I**: a real opportunity. Cheap stock is gone, and sellers ask what buyers who won't travel will pay.

## The rules as tested

- **Rule 1, regional supply cap.** Take the sell orders in The Forge outside Jita 4-4, cheapest first, until they hold one day of
  traded volume (the 30-day regional average, at least 1 unit). The price of the order that completes the day is the cap. The
  item sells at the lower of the cap and the Jita price. Where the region outside Jita holds less than a day, there is no cap.
  Every analysis has a hauling rate of 0, so the cap carries no hauling cost.
- **Rule 2, thin or stale book.** Flag the item when Jita 4-4 has fewer than 3 sell orders (*thin*), or when every order that
  sets the price is older than 7 days (*stale*). The orders that set the price are those `PriceRule` averages: the cheapest
  orders making up 5% of the sell volume. "Age" is ESI's `issued`, which resets when a price is changed.

An item is an **Opportunity** if, after rule 1, its margin is still above 25% and rule 2 flags nothing.

## Data

- **Order book**: one ESI read of The Forge's whole sell side (`/markets/10000002/orders?order_type=sell`, 282 pages,
  Last-Modified 2026-12-04 01:37:57 UTC), kept for these 1,500 items: 26,200 orders. The "Jita sell now" price was recomputed from
  it by `PriceRule` (5% share), so every price in the table comes from the same moment.
- **History**: the stored regional history (`market_history`), last 30 days. Every item had been read; 116 have not traded in
  those 30 days, so no ESI history call was needed.
- **Cost**: the analysis row's stored cost per unit and fees. The margin formula reproduces the stored margins to within
  0.00001 percentage points.

## Findings

1. **Neither rule catches the crystal.**
   - *Rule 2*: The crystal had two asks from 14 and 17 Nov at 6.87M and 8.82M. Minutes before the read, a third seller listed at
     6,865,000, undercutting by 3k, so the price-setting order is fresh. Scam asks get refreshed too.
   - *Rule 1*: The region outside Jita holds 423 units at about 140k, but the item trades about 896 a day, so a full day is not on
     offer and nothing caps it.
2. **On supply volume, the two items look the same.** Each has about 0.48 days of supply outside Jita below the Jita price. What
   differs is **where the rest of the region sits**:
   - *Crystal*: The regional sellers are at 140k, the same level it has traded at (107k average). Only Jita is out of line.
   - *Launcher*: All the cheap regional stock has gone too. The remaining sellers are at 160k–257k, far above its traded 25k. The
     whole region has repriced, not just Jita.

   Measuring the cap at a smaller quantity shows the difference. At a quarter day of volume (column "Margin, ¼-day cap"), the
   crystal sells at 140.5k and its margin falls from 94% to 29%, while the launcher keeps 88%. The crystal's realistic margin is
   ordinary, and that is what the analysis should show. With a 25% bar, the crystal still passes at 29%: a quarter day fixes its
   *margin* but doesn't drop it from the list. Only 4 Opportunities fall under 25% with a quarter-day cap.
3. **Rule 2 mostly flags quiet markets, not scams.** It flags 282 items: 134 stale, 50 thin, and 98 both. 119 of them are priced
   within 1.3× of what they have traded at, so their prices are fair. An order nobody needs to undercut stays old. Order age
   measures competition, not honesty.
4. **Rule 1 at one day caps 29 items**, and 11 of those fall to 25% or below (shuttles, missiles, a Mammoth). Those 11 are real
   corrections: the item is sold nearby, cheaply and in depth.
5. **The watch list below** holds the 66 Opportunities priced more than 2× their traded average. Both rules passed them, but nothing
   has traded near those prices yet. This is the list to read by eye. The launcher is on it, and so is the crystal.

## Columns

- **Margin in run**: the margin the analysis stored, at the Jita price of its run.
- **Jita sell now**: `PriceRule`'s 5%-share price from the live order book.
- **Traded avg (30 d)**: the volume-weighted average price traded in the region over 30 days.
- **Units/day**: the units traded in the region over 30 days, divided by 30.
- **Jita ÷ traded**: the first of the two, divided by the second.
- **Price-setter age**: the age of the newest order among those that set the price.
- **Days of supply outside below Jita**: the units for sale in the region outside Jita 4-4 below the Jita price, divided by units/day.
- **Rule 1 cap (1 day)**: as defined above; "–" means the region outside Jita holds less than a day.
- **Margin after rule 1**: the margin at the lower of the cap and the Jita price.
- **Margin, ¼-day cap**: the same, with a quarter of a day as the quantity. For comparison only; it does not count toward the verdict.
- **Price fell since the run**: at today's Jita price, the margin is already 25% or less, before either rule.

## Counts

| Verdict | Items |
|---|--:|
| Opportunity | 1177 |
| Noise (rule 2) | 282 |
| Noise (rule 1) | 11 |
| Noise (both rules) | 0 |
| Price fell since the run | 18 |
| No Jita sell order now | 12 |
| **Total** | **1500** |

## Watch list: passed both rules, Jita sell more than 2× the traded average (66 items)

These are where the two rules are weakest: the price passed, but nothing has traded near it yet. Highest ratio first.

| Item | Run | Margin in run | Jita sell now | Traded avg (30 d) | Units/day | Jita ÷ traded | Jita sell orders | Price-setter age | Cheapest outside Jita | Days of supply outside below Jita | Rule 1 cap (1 day) | Margin after rule 1 | Margin, ¼-day cap | Rule 2 | Verdict |
|---|---|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|---|---|
| True Sansha Dual Giga Pulse Laser | t2 | 69.9% | 900M | 600k | 0.0 | 1499.7× | 3 | 2 d | – | 0.00 | – | 69.9% | 69.9% | ok | Opportunity |
| Expired Liberated Barbican Filament | everything | 86.1% | 19.87M | 205k | 0.4 | 96.9× | 8 | 7 d | – | 0.00 | – | 86.1% | 86.1% | ok | Opportunity |
| Megacyte Prospecting Array 1 | t2 | 85.9% | 368M | 4.25M | 0.0 | 86.5× | 3 | 2 d | – | 0.00 | – | 85.9% | 85.9% | ok | Opportunity |
| Simple Asteroid Mining Crystal Type B I | t2 | 93.8% | 6.86M | 107k | 895.7 | 64.2× | 3 | 0 h | 140k | 0.48 | – | 93.8% | 29.2% | ok | Opportunity |
| R.Db - Roden Shipyards | t2 | 87.4% | 12.50k | 237.65 | 811.5 | 52.6× | 15 | 2 h | – | 0.00 | – | 87.4% | 87.4% | ok | Opportunity |
| Civilian Thermal Shield Hardener | t2 | 92.3% | 49.94k | 3.70k | 4.1 | 13.5× | 7 | 19 h | 200k | 0.00 | 200k | 92.3% | 92.3% | ok | Opportunity |
| Expired Sentinel MZ Filament | everything | 68.8% | 10.00M | 834k | 0.6 | 12.0× | 3 | 14 h | – | 0.00 | – | 55.7% | 55.7% | ok | Opportunity |
| Glorified Decayed 10000MN Afterburner Mutaplasmid | everything | 25.5% | 34.07M | 3.00M | 0.2 | 11.3× | 10 | 2 h | – | 0.00 | – | 25.4% | 25.4% | ok | Opportunity |
| Large Ancillary Remote Shield Booster | t2 | 85.2% | 23.48M | 2.11M | 66.8 | 11.1× | 15 | 2 h | – | 0.00 | – | 85.2% | 85.2% | ok | Opportunity |
| True Sansha Medium Beam Laser Battery | t2 | 80.1% | 22.00M | 2.04M | 0.1 | 10.8× | 10 | 3 d | – | 0.00 | – | 80.1% | 80.1% | ok | Opportunity |
| Glorified Exigent Light Drone Durability Mutaplasmid | everything | 31.5% | 22.00M | 2.04M | 0.0 | 10.8× | 5 | 3 h | – | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Expanded Probe Launcher I | t2 | 90.5% | 257k | 24.95k | 1,342.8 | 10.3× | 23 | 0 h | 59.99k | 0.46 | – | 90.5% | 88.4% | ok | Opportunity |
| Imperial Navy Equite | t2 | 93.6% | 283M | 31.67M | 1.3 | 8.9× | 4 | 6 d | – | 0.00 | – | 93.6% | 93.6% | ok | Opportunity |
| Guristas Ion Field Projection Battery | t2 | 91.3% | 93.12M | 10.53M | 0.1 | 8.8× | 4 | 19 h | – | 0.00 | – | 91.3% | 91.3% | ok | Opportunity |
| Expired Azdaja Redoubt Filament | everything | 81.7% | 12.91M | 1.58M | 1.4 | 8.2× | 23 | 5 h | 90.00M | 0.00 | – | 81.2% | 81.2% | ok | Opportunity |
| Tenebrex Cyno Jammer | t2 | 41.4% | 1.70B | 232M | 0.0 | 7.3× | 10 | 1 h | – | 0.00 | – | 41.4% | 41.4% | ok | Opportunity |
| 'Basic' Kinetic Energized Membrane | t2 | 93.4% | 3.49M | 499k | 0.5 | 7.0× | 12 | 7 h | 3.45M | 1.88 | 3.45M | 93.4% | 93.4% | ok | Opportunity |
| Microwave M | t2 | 58.9% | 27.25k | 4.07k | 455.0 | 6.7× | 9 | 6 h | – | 0.00 | – | 58.9% | 58.9% | ok | Opportunity |
| Federation Navy Kinetic Coating | t2 | 94.9% | 3.99M | 668k | 1.8 | 6.0× | 9 | 7 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Republic Fleet Thermal Coating | t2 | 95.0% | 9.99M | 1.70M | 3.3 | 5.9× | 5 | 3 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Expired Conflux Eyrie Filament | everything | 60.1% | 9.90M | 1.83M | 0.4 | 5.4× | 5 | 4 d | – | 0.00 | – | 60.1% | 60.1% | ok | Opportunity |
| Medium Engine Thermal Shielding I | everything | 78.5% | 900k | 178k | 56.0 | 5.1× | 14 | 11 h | – | 0.00 | – | 77.3% | 77.3% | ok | Opportunity |
| Large Engine Thermal Shielding I | everything | 68.2% | 2.97M | 633k | 5.2 | 4.7× | 6 | 12 h | – | 0.00 | – | 68.2% | 68.2% | ok | Opportunity |
| Small Liquid Cooled Electronics I | everything | 39.3% | 65.34k | 14.09k | 50.8 | 4.6× | 32 | 11 h | 72.00k | 0.00 | – | 33.8% | 33.8% | ok | Opportunity |
| Large Inverted Signal Field Projector I | everything | 73.0% | 3.90M | 867k | 0.9 | 4.5× | 6 | 4 d | 5.00M | 0.00 | 5.00M | 73.0% | 73.0% | ok | Opportunity |
| Domination Small AutoCannon Battery | t2 | 91.7% | 49.55M | 11.34M | 0.0 | 4.4× | 17 | 2 d | – | 0.00 | – | 91.7% | 91.7% | ok | Opportunity |
| Reconfigured Subspace Calibrator | t2 | 77.5% | 2.33M | 539k | 201.8 | 4.3× | 6 | 1 h | – | 0.00 | – | 77.5% | 77.5% | ok | Opportunity |
| Standup Magnetometric ECM Script | t2 | 80.8% | 997k | 240k | 18.7 | 4.1× | 6 | 11 h | – | 0.00 | – | 80.8% | 80.8% | ok | Opportunity |
| Sansha Large Beam Laser Battery | t2 | 64.0% | 24.00M | 6.00M | 0.0 | 4.0× | 7 | 1 d | – | 0.00 | – | 64.0% | 64.0% | ok | Opportunity |
| Medium Core Defense Charge Economizer I | everything | 73.8% | 419k | 108k | 32.4 | 3.9× | 21 | 7 h | – | 0.00 | – | 72.9% | 72.9% | ok | Opportunity |
| Civilian EM Shield Hardener | t2 | 94.2% | 150k | 38.95k | 3.1 | 3.9× | 4 | 18 h | 160k | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| 75mm Gatling Rail I | t2 | 73.6% | 18.37k | 4.80k | 332.7 | 3.8× | 24 | 7 h | 14.99k | 0.15 | – | 73.6% | 73.6% | ok | Opportunity |
| Tungsten Charge XL | t2 | 58.3% | 1.49k | 428.38 | 516.7 | 3.5× | 19 | 3 d | – | 0.00 | – | 58.3% | 58.3% | ok | Opportunity |
| Large Memetic Algorithm Bank I | everything | 48.1% | 1.93M | 580k | 1.4 | 3.3× | 4 | 12 h | – | 0.00 | – | 47.9% | 47.9% | ok | Opportunity |
| Medium Remote Hull Repairer II | t2 | 60.8% | 4.99M | 1.57M | 3.7 | 3.2× | 3 | 1 d | – | 0.00 | – | 60.8% | 60.8% | ok | Opportunity |
| Guristas White Noise Generation Battery | t2 | 86.9% | 46.74M | 15.00M | 0.1 | 3.1× | 8 | 4 d | – | 0.00 | – | 86.9% | 86.9% | ok | Opportunity |
| Large Hull Repairer I | t2 | 28.8% | 370k | 123k | 16.8 | 3.0× | 10 | 1 d | 500k | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Federation Navy Explosive Energized Membrane | t2 | 94.1% | 13.63M | 4.69M | 4.9 | 2.9× | 7 | 3 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Arbalest Compact XL Cruise Missile Launcher | t2 | 60.0% | 147M | 50.46M | 0.1 | 2.9× | 5 | 1 h | – | 0.00 | – | 60.0% | 60.0% | ok | Opportunity |
| 'Natura' Warp Core Stabilizer I | t2 | 55.7% | 400M | 140M | 0.9 | 2.9× | 3 | 1 h | – | 0.00 | – | 55.7% | 55.7% | ok | Opportunity |
| 'Halberd' Mega Pulse Laser I | t2 | 29.5% | 103M | 36.84M | 0.7 | 2.8× | 4 | 5 h | – | 0.00 | – | 29.5% | 29.5% | ok | Opportunity |
| Domination Large AutoCannon Battery | t2 | 78.0% | 31.38M | 11.30M | 0.2 | 2.8× | 9 | 19 h | – | 0.00 | – | 78.0% | 78.0% | ok | Opportunity |
| Medium Core Defense Capacitor Safeguard I | everything | 29.5% | 122k | 43.88k | 139.8 | 2.8× | 12 | 14 h | 250k | 0.00 | – | 28.0% | 28.0% | ok | Opportunity |
| R.Db - Boundless Creations | t2 | 25.1% | 1.38k | 508.13 | 879.4 | 2.7× | 15 | 17 h | – | 0.00 | – | 25.1% | 25.1% | ok | Opportunity |
| Small Projectile Locus Coordinator I | everything | 53.7% | 79.75k | 29.56k | 49.6 | 2.7× | 5 | 1 d | 22.80k | 0.12 | – | 53.6% | 53.6% | ok | Opportunity |
| Glorified Unstable Small Energy Neutralizer Mutaplasmid | everything | 87.7% | 630M | 234M | 0.6 | 2.7× | 6 | 12 h | – | 0.00 | – | 91.9% | 91.9% | ok | Opportunity |
| 10MN Afterburner I | t2 | 50.5% | 143k | 53.24k | 365.3 | 2.7× | 8 | 6 h | 75.00k | 6.86 | 100k | 31.4% | 31.4% | ok | Opportunity |
| Uncommon Moon Mining Crystal Type C II | t2 | 50.7% | 2.62M | 1.02M | 0.5 | 2.6× | 3 | 15 h | – | 0.00 | – | 50.7% | 50.7% | ok | Opportunity |
| Republic Fleet Kinetic Shield Amplifier | t2 | 94.9% | 19.22M | 7.69M | 2.4 | 2.5× | 9 | 2 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Dark Blood Small Beam Laser Battery | t2 | 83.3% | 18.91M | 7.62M | 0.2 | 2.5× | 8 | 3 d | – | 0.00 | – | 83.3% | 83.3% | ok | Opportunity |
| Federation Navy Small Plasma Smartbomb | t2 | 94.9% | 45.27M | 19.35M | 10.6 | 2.3× | 12 | 3 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Xray S | t2 | 66.4% | 6.67k | 2.87k | 565.1 | 2.3× | 22 | 2 h | 7.13k | 0.00 | 10.00k | 66.4% | 66.4% | ok | Opportunity |
| 800mm Heavy 'Jolt' Repeating Cannon I | t2 | 81.9% | 13.97M | 6.03M | 2.5 | 2.3× | 9 | 5 h | – | 0.00 | – | 81.9% | 81.9% | ok | Opportunity |
| Thermal Coating I | t2 | 85.3% | 99.92k | 44.00k | 44.9 | 2.3× | 6 | 6 h | – | 0.00 | – | 85.3% | 85.3% | ok | Opportunity |
| Standup Guided Bomb Launcher I | t2 | 51.2% | 243M | 109M | 1.7 | 2.2× | 4 | 13 h | – | 0.00 | – | 51.2% | 51.2% | ok | Opportunity |
| Republic Fleet Explosive Coating | t2 | 95.0% | 9.98M | 4.50M | 1.5 | 2.2× | 9 | 1 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Xarasier X-Large Ancillary Shield Booster | t2 | 95.1% | 4.88B | 2.27B | 0.6 | 2.1× | 5 | 1 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| EM Energized Membrane I | t2 | 26.7% | 198k | 92.27k | 2.5 | 2.1× | 7 | 2 d | 250k | 0.00 | 250k | 26.7% | 26.7% | ok | Opportunity |
| Glorified Gravid Small Remote Armor Repairer Mutaplasmid | everything | 36.3% | 16.59M | 7.76M | 2.1 | 2.1× | 18 | 6 h | – | 0.00 | – | 34.8% | 34.8% | ok | Opportunity |
| 250mm 'Flintlock' Railgun | t2 | 31.2% | 4.25M | 2.03M | 2.7 | 2.1× | 12 | 9 h | – | 0.00 | – | 31.2% | 31.2% | ok | Opportunity |
| Ammatar Navy Multispectrum Energized Membrane | t2 | 95.1% | 295M | 142M | 0.5 | 2.1× | 3 | 4 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Medium Energy Nosferatu I | t2 | 47.0% | 492k | 237k | 47.0 | 2.1× | 9 | 2 h | 300k | 0.96 | 866k | 47.0% | 16.2% | ok | Opportunity |
| Radio M | t2 | 42.4% | 40.32k | 19.45k | 690.6 | 2.1× | 8 | 4 h | – | 0.00 | – | 42.4% | 42.4% | ok | Opportunity |
| Structure Market Network | t2 | 51.8% | 223M | 108M | 3.4 | 2.1× | 6 | 1 h | – | 0.00 | – | 51.8% | 51.8% | ok | Opportunity |
| Hammerhead SD-600 | t2 | 29.8% | 47.23k | 23.01k | 15.0 | 2.1× | 12 | 11 h | – | 0.00 | – | 29.8% | 29.8% | ok | Opportunity |
| Dual Heavy Pulse Laser I | t2 | 38.2% | 594k | 292k | 13.0 | 2.0× | 3 | 11 h | 575k | 0.08 | – | 38.2% | 38.2% | ok | Opportunity |

## All items (1500)

By verdict, then by margin after rule 1, highest first.

| Item | Run | Margin in run | Jita sell now | Traded avg (30 d) | Units/day | Jita ÷ traded | Jita sell orders | Price-setter age | Cheapest outside Jita | Days of supply outside below Jita | Rule 1 cap (1 day) | Margin after rule 1 | Margin, ¼-day cap | Rule 2 | Verdict |
|---|---|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|---|---|
| Praxis | t2 | 95.1% | 243M | 232M | 74.0 | 1.1× | 44 | 0 h | 241M | 0.01 | – | 95.1% | 95.1% | ok | Opportunity |
| Metamorphosis | t2 | 95.1% | 59.39M | 54.07M | 70.1 | 1.1× | 45 | 3 h | 88.45M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Sunesis | t2 | 95.1% | 11.33M | 13.36M | 84.5 | 0.8× | 72 | 4 h | 20.97M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| InterBus Shuttle | t2 | 95.1% | 4.99B | 3.61B | 0.3 | 1.4× | 5 | 3 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Leopard | t2 | 95.1% | 485M | 498M | 7.9 | 1.0× | 34 | 1 d | 579M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Khanid Navy Multispectrum Coating | t2 | 95.1% | 299M | – | 0.0 | – | 6 | 5 d | – | – | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy Tracking Computer | t2 | 95.1% | 109M | 113M | 43.6 | 1.0× | 32 | 13 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Ammatar Navy Multispectrum Coating | t2 | 95.1% | 139M | 125M | 0.1 | 1.1× | 7 | 6 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Xarasier Reactive Armor Hardener | t2 | 95.1% | 2.53B | 2.56B | 0.9 | 1.0× | 9 | 1 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Xarasier Large Ancillary Armor Repairer | t2 | 95.1% | 925M | 997M | 0.7 | 0.9× | 9 | 1 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Xarasier Small Ancillary Armor Repairer | t2 | 95.1% | 93.96M | 91.25M | 2.5 | 1.0× | 11 | 18 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Caldari Navy Rocket Launcher | t2 | 95.1% | 34.99M | 30.76M | 16.0 | 1.1× | 42 | 2 h | 50.00M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Xarasier X-Large Ancillary Shield Booster | t2 | 95.1% | 4.88B | 2.27B | 0.6 | 2.1× | 5 | 1 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Miasmos Quafe Ultra Edition | t2 | 95.1% | 5.44B | 5.21B | 0.1 | 1.0× | 4 | 2 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| xer Qosh’s Modified Expanded Cargohold | t2 | 95.1% | 816M | 814M | 0.3 | 1.0× | 12 | 5 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy Sensor Booster | t2 | 95.1% | 82.96M | 84.93M | 9.3 | 1.0× | 34 | 10 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy Co-Processor | t2 | 95.1% | 115M | 112M | 0.9 | 1.0× | 12 | 2 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Imperial Navy Capacitor Power Relay | t2 | 95.1% | 71.49M | 69.00M | 23.6 | 1.0× | 23 | 3 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet 1MN Afterburner | t2 | 95.1% | 43.99M | 45.27M | 2.1 | 1.0× | 18 | 3 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Torigo’s Modified Capacitor Flux Coil | t2 | 95.1% | 1.32B | 1.37B | 1.7 | 1.0× | 11 | 12 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Khanid Navy Cap Recharger | t2 | 95.1% | 114M | 99.45M | 0.3 | 1.1× | 7 | 3 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Imperial Navy Heat Sink | t2 | 95.1% | 99.39M | 103M | 235.9 | 1.0× | 68 | 4 d | 107M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| 'Aura' Warp Core Stabilizer I | t2 | 95.1% | 125M | 107M | 2.2 | 1.2× | 23 | 2 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Filmir’s Modified Mining Laser Upgrade | t2 | 95.1% | 950M | 1.02B | 2.8 | 0.9× | 39 | 4 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Navy Scan Rangefinding Array | t2 | 95.1% | 138M | 133M | 8.8 | 1.0× | 30 | 5 h | 250M | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy 1MN Afterburner | t2 | 95.1% | 30.96M | 26.88M | 10.2 | 1.2× | 15 | 5 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Xarasier Small Ancillary Shield Booster | t2 | 95.1% | 42.90M | 36.23M | 0.3 | 1.2× | 9 | 4 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Caldari Navy Co-Processor | t2 | 95.1% | 63.86M | 53.49M | 19.3 | 1.2× | 26 | 8 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Miasmos Amastris Edition | t2 | 95.1% | 2.17B | 1.67B | 0.3 | 1.3× | 6 | 1 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy Multispectrum Coating | t2 | 95.1% | 32.11M | 31.38M | 5.9 | 1.0× | 31 | 2 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet Gyrostabilizer | t2 | 95.1% | 90.17M | 90.87M | 99.0 | 1.0× | 44 | 16 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet Ballistic Control System | t2 | 95.1% | 118M | 113M | 80.4 | 1.0× | 16 | 1 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet Tracking Enhancer | t2 | 95.1% | 50.84M | 63.47M | 34.8 | 0.8× | 74 | 1 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet Warp Disruptor | t2 | 95.1% | 117M | 112M | 55.8 | 1.0× | 34 | 3 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Caldari Navy Heavy Assault Missile Launcher | t2 | 95.1% | 106M | 109M | 36.6 | 1.0× | 24 | 1 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Federation Navy Magnetic Field Stabilizer | t2 | 95.1% | 81.91M | 88.67M | 90.3 | 0.9× | 55 | 3 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Ammatar Navy Multispectrum Energized Membrane | t2 | 95.1% | 295M | 142M | 0.5 | 2.1× | 3 | 4 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Imperial Navy Small Capacitor Booster | t2 | 95.1% | 14.38M | 13.93M | 14.8 | 1.0× | 31 | 5 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Caldari Navy Medium Graviton Smartbomb | t2 | 95.1% | 119M | 110M | 1.4 | 1.1× | 11 | 19 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Khanid Navy Warp Scrambler | t2 | 95.1% | 99.08M | 107M | 0.2 | 0.9× | 7 | 2 d | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Republic Fleet Multispectrum Coating | t2 | 95.1% | 21.50M | 17.14M | 2.6 | 1.3× | 15 | 7 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Imperial Navy Medium Capacitor Booster | t2 | 95.1% | 58.05M | 54.35M | 3.4 | 1.1× | 11 | 2 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Imperial Navy Small Energy Neutralizer | t2 | 95.1% | 51.39M | 44.93M | 1.6 | 1.1× | 11 | 11 h | – | 0.00 | – | 95.1% | 95.1% | ok | Opportunity |
| Dark Blood Stasis Webifier | t2 | 95.0% | 105M | 110M | 80.4 | 1.0× | 72 | 2 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet Rapid Heavy Missile Launcher | t2 | 95.0% | 120M | 123M | 0.3 | 1.0× | 8 | 3 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Federation Navy Stasis Webifier | t2 | 95.0% | 55.11M | 57.52M | 330.1 | 1.0× | 92 | 1 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Caldari Navy Stasis Webifier | t2 | 95.0% | 55.10M | 54.65M | 44.9 | 1.0× | 28 | 10 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Ammatar Navy Cap Recharger | t2 | 95.0% | 42.01M | 36.47M | 6.1 | 1.2× | 16 | 3 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Vorton Tuning System I | t2 | 95.0% | 37.00M | 21.32M | 2.1 | 1.7× | 4 | 12 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Revelli’s Modified Integrated Analyzer | t2 | 95.0% | 1.21B | 1.03B | 2.8 | 1.2× | 21 | 1 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Civilian Damage Control | t2 | 95.0% | 989k | 706k | 12.9 | 1.4× | 7 | 20 h | 1.70M | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Caldari Navy Cruise Missile Launcher | t2 | 95.0% | 73.23M | 75.99M | 104.5 | 1.0× | 16 | 1 h | 80.00M | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet Thermal Coating | t2 | 95.0% | 9.99M | 1.70M | 3.3 | 5.9× | 5 | 3 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet Explosive Coating | t2 | 95.0% | 9.98M | 4.50M | 1.5 | 2.2× | 9 | 1 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Imperial Navy Multispectrum Coating | t2 | 95.0% | 13.00M | 12.47M | 43.4 | 1.0× | 17 | 0 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Ammatar Navy Medium Energy Neutralizer | t2 | 95.0% | 98.86M | 93.49M | 0.3 | 1.1× | 8 | 3 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Imperial Navy Cap Recharger | t2 | 95.0% | 27.99M | 27.76M | 132.0 | 1.0× | 4 | 2 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet 10MN Afterburner | t2 | 95.0% | 50.85M | 38.13M | 25.7 | 1.3× | 13 | 5 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Xarasier Medium Micro Jump Drive | t2 | 95.0% | 367M | 304M | 1.4 | 1.2× | 14 | 6 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Ammatar Navy Medium EMP Smartbomb | t2 | 95.0% | 57.42M | 53.10M | 0.1 | 1.1× | 14 | 8 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Caldari Navy Warp Scrambler | t2 | 95.0% | 48.43M | 44.22M | 86.8 | 1.1× | 24 | 0 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Caldari Navy Warp Disruptor | t2 | 95.0% | 47.95M | 42.64M | 90.7 | 1.1× | 23 | 11 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet 5MN Microwarpdrive | t2 | 95.0% | 42.67M | 31.83M | 4.4 | 1.3× | 14 | 7 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Torelle's Custom Magnetic Field Stabilizer | t2 | 95.0% | 38.99M | 37.84M | 0.2 | 1.0× | 3 | 5 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet Medium Proton Smartbomb | t2 | 95.0% | 50.00M | 84.77M | 0.2 | 0.6× | 3 | 3 d | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Republic Fleet EM Shield Amplifier | t2 | 95.0% | 21.97M | 23.86M | 4.0 | 0.9× | 29 | 5 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Zorya's Entropic Radiation Sink | t2 | 95.0% | 1.70B | 1.40B | 2.7 | 1.2× | 21 | 1 h | – | 0.00 | – | 95.0% | 95.0% | ok | Opportunity |
| Caldari Navy EM Shield Amplifier | t2 | 94.9% | 20.87M | 31.37M | 14.8 | 0.7× | 41 | 2 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Republic Fleet Cruise Missile Launcher | t2 | 94.9% | 38.77M | 42.65M | 1.0 | 0.9× | 9 | 8 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Republic Fleet Kinetic Shield Amplifier | t2 | 94.9% | 19.22M | 7.69M | 2.4 | 2.5× | 9 | 2 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Republic Fleet 50MN Microwarpdrive | t2 | 94.9% | 146M | 150M | 3.6 | 1.0× | 10 | 4 d | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Federation Navy Small Plasma Smartbomb | t2 | 94.9% | 45.27M | 19.35M | 10.6 | 2.3× | 12 | 3 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Federation Navy 5MN Microwarpdrive | t2 | 94.9% | 28.86M | 30.64M | 5.4 | 0.9× | 30 | 0 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Federation Navy 10MN Afterburner | t2 | 94.9% | 29.30M | 31.03M | 219.3 | 0.9× | 61 | 9 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Federation Navy Kinetic Coating | t2 | 94.9% | 3.99M | 668k | 1.8 | 6.0× | 9 | 7 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Federation Navy Bastion Module | t2 | 94.9% | 1.93B | 1.84B | 11.2 | 1.0× | 24 | 1 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Council Diplomatic Shuttle | t2 | 94.9% | 3.94M | 3.80M | 71.3 | 1.0× | 16 | 3 h | 5.00M | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Republic Fleet Heavy Assault Missile Launcher | t2 | 94.9% | 23.14M | 21.79M | 8.8 | 1.1× | 30 | 4 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Imperial Navy Small Energy Nosferatu | t2 | 94.9% | 22.28M | 24.53M | 10.5 | 0.9× | 27 | 1 h | – | 0.00 | – | 94.9% | 94.9% | ok | Opportunity |
| Caldari Navy Bastion Module | t2 | 94.8% | 1.67B | 1.57B | 9.1 | 1.1× | 18 | 5 d | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Federation Navy 50MN Microwarpdrive | t2 | 94.8% | 99.98M | 94.21M | 19.3 | 1.1× | 27 | 1 h | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Ammatar Navy Large EMP Smartbomb | t2 | 94.8% | 198M | 176M | 0.5 | 1.1× | 16 | 15 h | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Imperial Navy Large EMP Smartbomb | t2 | 94.8% | 189M | 174M | 160.6 | 1.1× | 46 | 4 d | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Caldari Navy Thermal Shield Amplifier | t2 | 94.8% | 10.94M | 11.48M | 6.5 | 1.0× | 42 | 5 h | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Imperial Navy Bastion Module | t2 | 94.8% | 1.35B | 1.31B | 5.7 | 1.0× | 16 | 9 h | – | 0.00 | – | 94.8% | 94.8% | ok | Opportunity |
| Dark Blood Large Armor Repairer | t2 | 94.7% | 74.86M | 70.04M | 36.5 | 1.1× | 64 | 6 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Imperial Navy Heavy Capacitor Booster | t2 | 94.7% | 30.95M | 32.13M | 8.3 | 1.0× | 40 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| 280mm 'Jolt' Artillery I | t2 | 94.7% | 27.81M | 24.30M | 0.3 | 1.1× | 8 | 1 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Republic Fleet Large Proton Smartbomb | t2 | 94.7% | 148M | 149M | 61.7 | 1.0× | 24 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Republic Fleet 500MN Microwarpdrive | t2 | 94.7% | 299M | 280M | 0.6 | 1.1× | 8 | 2 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Ammatar Navy Medium Energy Nosferatu | t2 | 94.7% | 54.80M | 53.94M | 0.4 | 1.0× | 6 | 3 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Imperial Navy Multispectrum Energized Membrane | t2 | 94.7% | 41.83M | 41.38M | 504.2 | 1.0× | 119 | 0 h | 67.00M | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Frostline 'Omnivore' Harvester Upgrade | t2 | 94.7% | 44.24M | 40.51M | 0.8 | 1.1× | 9 | 4 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Republic Fleet EM Coating | t2 | 94.7% | 2.24M | 1.21M | 1.8 | 1.8× | 4 | 2 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Caldari Navy Large Graviton Smartbomb | t2 | 94.7% | 140M | 134M | 91.1 | 1.0× | 25 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| ML-EKP 'Polybolos' Ballistic Control System | t2 | 94.7% | 42.93M | 43.67M | 5.6 | 1.0× | 30 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Imperial Navy Heavy Energy Neutralizer | t2 | 94.7% | 128M | 92.64M | 7.5 | 1.4× | 11 | 4 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Republic Fleet 100MN Afterburner | t2 | 94.7% | 63.98M | 69.63M | 5.7 | 0.9× | 51 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| 'Dunk' Salvage Drone | t2 | 94.7% | 5.57M | 5.83M | 233.2 | 1.0× | 44 | 1 h | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Republic Fleet Thermal Shield Amplifier | t2 | 94.7% | 7.85M | 6.04M | 3.7 | 1.3× | 6 | 3 d | – | 0.00 | – | 94.7% | 94.7% | ok | Opportunity |
| Strategos' Modified Siege Module | t2 | 94.6% | 15.95B | 8.00B | 0.1 | 2.0× | 6 | 1 d | – | 0.00 | – | 94.6% | 94.6% | ok | Opportunity |
| Federation Navy Large Plasma Smartbomb | t2 | 94.6% | 127M | 133M | 104.7 | 1.0× | 51 | 5 h | – | 0.00 | – | 94.6% | 94.6% | ok | Opportunity |
| Republic Fleet Small Proton Smartbomb | t2 | 94.6% | 15.47M | 11.77M | 5.3 | 1.3× | 16 | 2 h | – | 0.00 | – | 94.6% | 94.6% | ok | Opportunity |
| Caldari Navy Shield Boost Amplifier | t2 | 94.5% | 85.38M | 53.19M | 8.4 | 1.6× | 14 | 2 h | – | 0.00 | – | 94.5% | 94.5% | ok | Opportunity |
| Republic Fleet Shield Boost Amplifier | t2 | 94.5% | 83.66M | 80.47M | 4.5 | 1.0× | 17 | 5 h | – | 0.00 | – | 94.5% | 94.5% | ok | Opportunity |
| Imperial Navy EM Coating | t2 | 94.5% | 1.59M | 893k | 2.4 | 1.8× | 12 | 1 h | – | 0.00 | – | 94.5% | 94.5% | ok | Opportunity |
| Federation Navy 100MN Afterburner | t2 | 94.5% | 44.60M | 43.73M | 84.9 | 1.0× | 38 | 5 h | 65.00M | 0.00 | – | 94.5% | 94.5% | ok | Opportunity |
| Imperial Navy Small EMP Smartbomb | t2 | 94.4% | 12.56M | 10.64M | 14.1 | 1.2× | 23 | 6 h | – | 0.00 | – | 94.4% | 94.4% | ok | Opportunity |
| Ammatar Navy Heavy Energy Neutralizer | t2 | 94.4% | 84.59M | 79.85M | 1.5 | 1.1× | 8 | 3 d | – | 0.00 | – | 94.4% | 94.4% | ok | Opportunity |
| Veles Entropic Radiation Sink | t2 | 94.4% | 400M | 362M | 14.3 | 1.1× | 48 | 1 h | – | 0.00 | – | 94.4% | 94.4% | ok | Opportunity |
| 'Gallows' Light Missile Launcher | t2 | 94.3% | 17.46M | 20.52M | 10.4 | 0.9× | 27 | 7 h | 36.00M | 0.00 | – | 94.3% | 94.3% | ok | Opportunity |
| Federation Navy Multispectrum Energized Membrane | t2 | 94.3% | 22.36M | 23.32M | 71.7 | 1.0× | 40 | 1 h | – | 0.00 | – | 94.3% | 94.3% | ok | Opportunity |
| Federation Navy Remote Tracking Computer | t2 | 94.3% | 7.20M | 7.78M | 6.0 | 0.9× | 27 | 4 h | – | 0.00 | – | 94.3% | 94.3% | ok | Opportunity |
| Caldari Navy 200mm Railgun | t2 | 94.3% | 20.13M | 16.60M | 0.3 | 1.2× | 8 | 5 d | – | 0.00 | – | 94.3% | 94.3% | ok | Opportunity |
| Shadow | t2 | 94.2% | 2.09B | 2.19B | 0.1 | 1.0× | 6 | 16 h | – | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| Federation Navy 500MN Microwarpdrive | t2 | 94.2% | 140M | 134M | 6.6 | 1.0× | 16 | 5 d | – | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| Caldari Navy Small Graviton Smartbomb | t2 | 94.2% | 9.10M | 20.11M | 15.1 | 0.5× | 23 | 1 d | – | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| Civilian EM Shield Hardener | t2 | 94.2% | 150k | 38.95k | 3.1 | 3.9× | 4 | 18 h | 160k | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| Glorified Unstable Small Armor Repairer Mutaplasmid | everything | 94.3% | 652M | 498M | 1.1 | 1.3× | 7 | 14 h | – | 0.00 | – | 94.2% | 94.2% | ok | Opportunity |
| Federation Navy Explosive Coating | t2 | 94.1% | 1,000k | 760k | 2.3 | 1.3× | 11 | 19 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Federation Navy Explosive Energized Membrane | t2 | 94.1% | 13.63M | 4.69M | 4.9 | 2.9× | 7 | 3 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Republic Fleet EM Armor Hardener | t2 | 94.1% | 38.97M | 24.61M | 3.2 | 1.6× | 10 | 16 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Horm's Capital Energy Neutralizer | t2 | 94.1% | 2.80B | 2.69B | 0.3 | 1.0× | 13 | 1 d | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Dark Blood Capital Cap Battery | t2 | 94.1% | 2.00B | 2.12B | 0.3 | 0.9× | 28 | 6 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| BlastShot Condenser Pack S | t2 | 94.1% | 19.44k | 15.28k | 13,610.5 | 1.3× | 30 | 2 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Domination Capital Cap Battery | t2 | 94.1% | 1.82B | 1.51B | 0.7 | 1.2× | 11 | 6 d | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Imperial Navy Kinetic Energized Membrane | t2 | 94.1% | 13.00M | 11.15M | 6.8 | 1.2× | 27 | 6 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Imperial Navy Thermal Energized Membrane | t2 | 94.1% | 12.64M | 17.23M | 7.2 | 0.7× | 29 | 6 h | – | 0.00 | – | 94.1% | 94.1% | ok | Opportunity |
| Imperial Navy Thermal Coating | t2 | 94.0% | 899k | 576k | 3.2 | 1.6× | 14 | 1 d | – | 0.00 | – | 94.0% | 94.0% | ok | Opportunity |
| Imperial Navy Explosive Coating | t2 | 94.0% | 898k | 779k | 2.5 | 1.2× | 16 | 8 h | – | 0.00 | – | 94.0% | 94.0% | ok | Opportunity |
| Federation Navy EM Coating | t2 | 93.9% | 828k | 977k | 1.2 | 0.8× | 10 | 2 d | – | 0.00 | – | 93.9% | 93.9% | ok | Opportunity |
| 'Pike' Small EMP Smartbomb | t2 | 93.9% | 18.61M | 15.74M | 1.5 | 1.2× | 4 | 9 h | – | 0.00 | – | 93.9% | 93.9% | ok | Opportunity |
| Civilian Armor Repairer | t2 | 94.2% | 27.66k | 19.37k | 36.9 | 1.4× | 5 | 1 d | 20.00k | 2,856.10 | 20.00k | 93.9% | 93.9% | ok | Opportunity |
| 'Basic' Multispectrum Energized Membrane | t2 | 93.9% | 7.90M | 5.70M | 1.5 | 1.4× | 4 | 7 d | – | 0.00 | – | 93.9% | 93.9% | ok | Opportunity |
| SlamBolt Condenser Pack S | t2 | 93.9% | 15.92k | 13.63k | 1,819.4 | 1.2× | 10 | 4 h | – | 0.00 | – | 93.9% | 93.9% | ok | Opportunity |
| Republic Fleet Thermal Armor Hardener | t2 | 93.8% | 38.50M | 38.45M | 3.1 | 1.0× | 19 | 8 h | – | 0.00 | – | 93.8% | 93.8% | ok | Opportunity |
| 'Dyad' Co-Processor I | t2 | 93.8% | 15.77M | 15.66M | 14.4 | 1.0× | 26 | 3 h | 19.50M | 0.00 | – | 93.8% | 93.8% | ok | Opportunity |
| Consortium Vorton Tuning System | t2 | 93.8% | 1.75B | 1.54B | 1.3 | 1.1× | 20 | 0 h | – | 0.00 | – | 93.8% | 93.8% | ok | Opportunity |
| Simple Asteroid Mining Crystal Type B I | t2 | 93.8% | 6.86M | 107k | 895.7 | 64.2× | 3 | 0 h | 140k | 0.48 | – | 93.8% | 29.2% | ok | Opportunity |
| Imperial Navy Kinetic Coating | t2 | 93.7% | 700k | 385k | 2.9 | 1.8× | 15 | 4 h | – | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| Perseverance | t2 | 93.8% | 325M | 364M | 7.8 | 0.9× | 39 | 0 h | 400M | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| BlastShot Condenser Pack L | t2 | 93.7% | 41.09k | 37.15k | 36,124.9 | 1.1× | 19 | 2 h | – | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| 'Subverted' JVN-UC49 | t2 | 93.7% | 299M | 290M | 1.7 | 1.0× | 21 | 9 h | – | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| MesmerFlux Condenser Pack M | t2 | 93.7% | 27.00k | 22.94k | 2,503.0 | 1.2× | 9 | 7 h | – | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| Xarasier Capital Micro Jump Drive | t2 | 93.7% | 4.96B | 4.96B | 0.0 | 1.0× | 3 | 5 d | – | 0.00 | – | 93.7% | 93.7% | ok | Opportunity |
| Imperial Navy Explosive Energized Membrane | t2 | 93.6% | 8.76M | 7.33M | 6.0 | 1.2× | 37 | 2 h | – | 0.00 | – | 93.6% | 93.6% | ok | Opportunity |
| Imperial Navy Equite | t2 | 93.6% | 283M | 31.67M | 1.3 | 8.9× | 4 | 6 d | – | 0.00 | – | 93.6% | 93.6% | ok | Opportunity |
| GalvaSurge Condenser Pack M | t2 | 93.6% | 24.86k | 21.05k | 70,339.3 | 1.2× | 29 | 3 h | – | 0.00 | – | 93.6% | 93.6% | ok | Opportunity |
| 'Basic' Kinetic Energized Membrane | t2 | 93.4% | 3.49M | 499k | 0.5 | 7.0× | 12 | 7 h | 3.45M | 1.88 | 3.45M | 93.4% | 93.4% | ok | Opportunity |
| Glorified Unstable Small Armor Plate Mutaplasmid | everything | 93.8% | 180M | 139M | 1.0 | 1.3× | 12 | 2 d | – | 0.00 | – | 93.4% | 93.4% | ok | Opportunity |
| Caldari Navy Explosive Shield Amplifier | t2 | 93.3% | 2.09M | 1.26M | 3.4 | 1.7× | 15 | 4 h | – | 0.00 | – | 93.3% | 93.3% | ok | Opportunity |
| MesmerFlux Condenser Pack L | t2 | 93.3% | 33.06k | 19.28k | 591.1 | 1.7× | 8 | 13 h | – | 0.00 | – | 93.3% | 93.3% | ok | Opportunity |
| Glorified Unstable Warp Scrambler Mutaplasmid | everything | 92.7% | 548M | 399M | 3.9 | 1.4× | 20 | 12 h | – | 0.00 | – | 93.3% | 93.3% | ok | Opportunity |
| Federation Navy EM Energized Membrane | t2 | 93.2% | 7.02M | 5.34M | 3.4 | 1.3× | 19 | 7 h | – | 0.00 | – | 93.2% | 93.2% | ok | Opportunity |
| Federation Navy EM Armor Hardener | t2 | 93.2% | 19.96M | 19.59M | 3.6 | 1.0× | 17 | 3 h | – | 0.00 | – | 93.2% | 93.2% | ok | Opportunity |
| MesmerFlux Condenser Pack S | t2 | 93.0% | 9.43k | 8.39k | 520.9 | 1.1× | 8 | 3 d | – | 0.00 | – | 93.0% | 93.0% | ok | Opportunity |
| Domination Small Artillery Battery | t2 | 93.0% | 82.82M | 77.04M | 0.4 | 1.1× | 5 | 4 d | – | 0.00 | – | 93.0% | 93.0% | ok | Opportunity |
| Federation Navy Explosive Armor Hardener | t2 | 93.0% | 31.22M | 38.64M | 6.2 | 0.8× | 50 | 1 h | – | 0.00 | – | 93.0% | 93.0% | ok | Opportunity |
| Enduring Interdiction Nullifier | t2 | 93.0% | 1.29M | 1.36M | 78.5 | 0.9× | 23 | 6 h | – | 0.00 | – | 93.0% | 93.0% | ok | Opportunity |
| Compact Interdiction Nullifier | t2 | 93.0% | 1.28M | 1.33M | 340.9 | 1.0× | 47 | 0 h | 1.60M | 0.00 | – | 93.0% | 93.0% | ok | Opportunity |
| True Sansha Capital Capacitor Booster | t2 | 92.9% | 5.00B | 4.88B | 0.3 | 1.0× | 7 | 8 h | – | 0.00 | – | 92.9% | 92.9% | ok | Opportunity |
| Glorified Unstable 1MN Afterburner Mutaplasmid | everything | 93.0% | 548M | 504M | 1.3 | 1.1× | 25 | 1 d | – | 0.00 | – | 92.9% | 92.9% | ok | Opportunity |
| Sarikusa's Capital Energy Nosferatu | t2 | 92.8% | 1.55B | 1.67B | 0.1 | 0.9× | 7 | 14 h | – | 0.00 | – | 92.8% | 92.8% | ok | Opportunity |
| Federation Navy Thermal Armor Hardener | t2 | 92.6% | 19.83M | 24.74M | 4.4 | 0.8× | 39 | 3 h | – | 0.00 | – | 92.6% | 92.6% | ok | Opportunity |
| Imperial Navy Thermal Armor Hardener | t2 | 92.6% | 19.80M | 22.15M | 9.4 | 0.9× | 38 | 3 h | – | 0.00 | – | 92.6% | 92.6% | ok | Opportunity |
| Imperial Navy Heavy Energy Nosferatu | t2 | 92.6% | 43.39M | 30.61M | 4.4 | 1.4× | 16 | 1 h | – | 0.00 | – | 92.6% | 92.6% | ok | Opportunity |
| 'Gorget' Small Armor Repairer I | t2 | 92.3% | 10.56M | 10.91M | 1.1 | 1.0× | 7 | 2 d | – | 0.00 | – | 92.3% | 92.3% | ok | Opportunity |
| Imperial Navy Explosive Armor Hardener | t2 | 92.3% | 23.89M | 18.67M | 9.8 | 1.3× | 20 | 3 h | – | 0.00 | – | 92.3% | 92.3% | ok | Opportunity |
| Glorified Unstable Warp Disruptor Mutaplasmid | everything | 92.3% | 594M | 637M | 3.0 | 0.9× | 26 | 3 h | – | 0.00 | – | 92.3% | 92.3% | ok | Opportunity |
| Glorified Unstable Medium Energy Neutralizer Mutaplasmid | everything | 93.9% | 1.23B | 2.06B | 1.0 | 0.6× | 6 | 1 d | – | 0.00 | – | 92.3% | 92.3% | ok | Opportunity |
| Civilian Thermal Shield Hardener | t2 | 92.3% | 49.94k | 3.70k | 4.1 | 13.5× | 7 | 19 h | 200k | 0.00 | 200k | 92.3% | 92.3% | ok | Opportunity |
| Glorified Unstable 5MN Microwarpdrive Mutaplasmid | everything | 92.4% | 1.46B | 1.34B | 1.0 | 1.1× | 17 | 0 h | – | 0.00 | – | 92.2% | 92.2% | ok | Opportunity |
| Glorified Gravid Heavy Warp Disruptor Mutaplasmid | everything | 92.0% | 849M | – | 0.0 | – | 3 | 5 d | – | – | – | 92.0% | 92.0% | ok | Opportunity |
| Domination Stasis Webification Battery | t2 | 92.0% | 99.00M | 97.60M | 0.9 | 1.0× | 22 | 1 d | – | 0.00 | – | 92.0% | 92.0% | ok | Opportunity |
| Glorified Unstable Small Energy Neutralizer Mutaplasmid | everything | 87.7% | 630M | 234M | 0.6 | 2.7× | 6 | 12 h | – | 0.00 | – | 91.9% | 91.9% | ok | Opportunity |
| Imperial Navy EM Armor Hardener | t2 | 91.9% | 12.07M | 12.89M | 9.9 | 0.9× | 27 | 7 h | – | 0.00 | – | 91.9% | 91.9% | ok | Opportunity |
| Zorya's Light Entropic Disintegrator | t2 | 91.9% | 370M | 270M | 4.2 | 1.4× | 13 | 1 h | – | 0.00 | – | 91.8% | 91.8% | ok | Opportunity |
| Angel Stasis Webification Battery | t2 | 91.8% | 94.18M | 80.95M | 0.2 | 1.2× | 11 | 2 d | – | 0.00 | – | 91.8% | 91.8% | ok | Opportunity |
| Domination Small AutoCannon Battery | t2 | 91.7% | 49.55M | 11.34M | 0.0 | 4.4× | 17 | 2 d | – | 0.00 | – | 91.7% | 91.7% | ok | Opportunity |
| Synthetic Hull Conversion Inertial Stabilizers | t2 | 91.6% | 74.99M | 77.26M | 0.7 | 1.0× | 11 | 20 h | – | 0.00 | – | 91.6% | 91.6% | ok | Opportunity |
| Domination Medium AutoCannon Battery | t2 | 91.5% | 99.96M | 60.00M | 0.9 | 1.7× | 5 | 8 h | – | 0.00 | – | 91.5% | 91.5% | ok | Opportunity |
| Consortium Mobile Tractor Unit | t2 | 91.5% | 978M | 870M | 6.5 | 1.1× | 47 | 3 h | – | 0.00 | – | 91.5% | 91.5% | ok | Opportunity |
| Civilian Stasis Webifier | t2 | 91.5% | 23.00k | 14.37k | 29.6 | 1.6× | 20 | 5 h | 45.00k | 0.00 | – | 91.5% | 91.5% | ok | Opportunity |
| Glorified Unstable 50MN Microwarpdrive Mutaplasmid | everything | 91.6% | 1.46B | 1.17B | 1.8 | 1.2× | 13 | 15 h | – | 0.00 | – | 91.5% | 91.5% | ok | Opportunity |
| Republic Fleet Kinetic Armor Hardener | t2 | 91.4% | 15.61M | 13.57M | 3.4 | 1.2× | 24 | 5 h | – | 0.00 | – | 91.4% | 91.4% | ok | Opportunity |
| Caldari Navy Kinetic Shield Amplifier | t2 | 91.4% | 997k | 3.43M | 8.9 | 0.3× | 18 | 3 d | – | 0.00 | – | 91.4% | 91.4% | ok | Opportunity |
| Guristas Ion Field Projection Battery | t2 | 91.3% | 93.12M | 10.53M | 0.1 | 8.8× | 4 | 19 h | – | 0.00 | – | 91.3% | 91.3% | ok | Opportunity |
| Glorified Unstable X-Large Shield Booster Mutaplasmid | everything | 91.2% | 1.37B | 1.44B | 1.9 | 0.9× | 21 | 2 h | – | 0.00 | – | 91.1% | 91.1% | ok | Opportunity |
| Republic Fleet Explosive Armor Hardener | t2 | 91.1% | 16.73M | 18.55M | 2.5 | 0.9× | 34 | 0 h | – | 0.00 | – | 91.1% | 91.1% | ok | Opportunity |
| Glorified Unstable 100MN Afterburner Mutaplasmid | everything | 90.3% | 2.99B | 2.19B | 1.6 | 1.4× | 4 | 1 d | – | 0.00 | – | 91.1% | 91.1% | ok | Opportunity |
| Glorified Unstable Heavy Energy Nosferatu Mutaplasmid | everything | 91.0% | 240M | 157M | 0.5 | 1.5× | 24 | 2 h | – | 0.00 | – | 90.9% | 90.9% | ok | Opportunity |
| Capital Energy Locus Coordinator I | everything | 91.0% | 145M | 148M | 0.1 | 1.0× | 4 | 5 h | – | 0.00 | – | 90.9% | 90.9% | ok | Opportunity |
| 'Longbow' Small Focused Pulse Laser I | t2 | 90.8% | 5.18M | 3.62M | 1.2 | 1.4× | 9 | 11 h | – | 0.00 | – | 90.8% | 90.8% | ok | Opportunity |
| Federation Navy Thermal Energized Membrane | t2 | 90.6% | 3.00M | 2.62M | 3.3 | 1.1× | 17 | 2 d | – | 0.00 | – | 90.6% | 90.6% | ok | Opportunity |
| Expanded Probe Launcher I | t2 | 90.5% | 257k | 24.95k | 1,342.8 | 10.3× | 23 | 0 h | 59.99k | 0.46 | – | 90.5% | 88.4% | ok | Opportunity |
| True Sansha Capital Shield Booster | t2 | 90.4% | 2.28B | 2.26B | 0.1 | 1.0× | 6 | 8 h | – | 0.00 | – | 90.4% | 90.4% | ok | Opportunity |
| Dread Guristas Cruise Missile Battery | t2 | 90.4% | 35.74M | 35.91M | 0.1 | 1.0× | 6 | 7 h | – | 0.00 | – | 90.4% | 90.4% | ok | Opportunity |
| Domination Capital Shield Booster | t2 | 90.2% | 2.20B | 2.02B | 0.7 | 1.1× | 3 | 5 d | – | 0.00 | – | 90.2% | 90.2% | ok | Opportunity |
| Federation Navy Kinetic Armor Hardener | t2 | 90.0% | 11.38M | 17.05M | 3.2 | 0.7× | 35 | 5 h | – | 0.00 | – | 90.0% | 90.0% | ok | Opportunity |
| Glorified Unstable Medium Cap Battery Mutaplasmid | everything | 90.2% | 144M | 152M | 0.6 | 0.9× | 35 | 8 h | – | 0.00 | – | 90.0% | 90.0% | ok | Opportunity |
| Zorya's Heavy Entropic Disintegrator | t2 | 89.2% | 321M | 296M | 4.7 | 1.1× | 25 | 1 h | 326M | 0.00 | – | 89.2% | 89.2% | ok | Opportunity |
| 1MN Analog Booster Afterburner | t2 | 88.9% | 89.99M | 89.25M | 1.3 | 1.0× | 14 | 4 d | – | 0.00 | – | 88.9% | 88.9% | ok | Opportunity |
| Poteque 'Prospector' Salvaging SV-906 | everything | 88.9% | 469M | 470M | 0.2 | 1.0× | 14 | 5 d | – | 0.00 | – | 88.9% | 88.9% | ok | Opportunity |
| 'Mace' Dual Light Beam Laser I | t2 | 88.8% | 2.00M | 1.52M | 0.7 | 1.3× | 9 | 1 d | – | 0.00 | – | 88.8% | 88.8% | ok | Opportunity |
| Dread Guristas White Noise Generation Battery | t2 | 88.7% | 59.90M | 57.20M | 0.7 | 1.0× | 10 | 3 d | 117M | 0.00 | 117M | 88.7% | 88.7% | ok | Opportunity |
| Zorya's Supratidal Entropic Disintegrator | t2 | 88.7% | 460M | 427M | 4.4 | 1.1× | 19 | 13 h | – | 0.00 | – | 88.7% | 88.7% | ok | Opportunity |
| Blood Control Tower Small | t2 | 88.6% | 1.55B | – | 0.0 | – | 4 | 5 d | – | – | – | 88.6% | 88.6% | ok | Opportunity |
| Federation Navy Kinetic Energized Membrane | t2 | 88.5% | 2.06M | 2.49M | 4.4 | 0.8× | 11 | 9 h | – | 0.00 | – | 88.5% | 88.5% | ok | Opportunity |
| Caldari Navy Locust | t2 | 88.1% | 46.25M | 46.64M | 0.4 | 1.0× | 6 | 15 h | – | 0.00 | – | 88.1% | 88.1% | ok | Opportunity |
| Angel Medium Artillery Battery | t2 | 87.9% | 48.90M | – | 0.0 | – | 3 | 5 d | – | – | – | 87.9% | 87.9% | ok | Opportunity |
| 'Basic' EM Energized Membrane | t2 | 87.9% | 819k | 428k | 0.5 | 1.9× | 25 | 8 h | 795k | 2.14 | 795k | 87.7% | 87.7% | ok | Opportunity |
| Dread Guristas Spatial Destabilization Battery | t2 | 87.6% | 49.84M | 35.33M | 0.6 | 1.4× | 10 | 3 d | – | 0.00 | – | 87.6% | 87.6% | ok | Opportunity |
| 'Balefire' Rocket Launcher | t2 | 87.5% | 999k | 832k | 3.9 | 1.2× | 6 | 5 h | – | 0.00 | – | 87.5% | 87.5% | ok | Opportunity |
| R.Db - Roden Shipyards | t2 | 87.4% | 12.50k | 237.65 | 811.5 | 52.6× | 15 | 2 h | – | 0.00 | – | 87.4% | 87.4% | ok | Opportunity |
| Capital Energy Collision Accelerator I | everything | 87.3% | 120M | 120M | 0.0 | 1.0× | 4 | 1 d | – | 0.00 | – | 87.2% | 87.2% | ok | Opportunity |
| 'Basic' Layered Energized Membrane | t2 | 87.2% | 750k | 619k | 0.3 | 1.2× | 4 | 1 d | – | 0.00 | – | 87.2% | 87.2% | ok | Opportunity |
| Imperial Navy EM Energized Membrane | t2 | 86.9% | 1.66M | 4.44M | 6.7 | 0.4× | 28 | 7 h | – | 0.00 | – | 86.9% | 86.9% | ok | Opportunity |
| Guristas White Noise Generation Battery | t2 | 86.9% | 46.74M | 15.00M | 0.1 | 3.1× | 8 | 4 d | – | 0.00 | – | 86.9% | 86.9% | ok | Opportunity |
| True Sansha Small Pulse Laser Battery | t2 | 86.9% | 19.09M | 23.48M | 0.0 | 0.8× | 7 | 6 d | – | 0.00 | – | 86.9% | 86.9% | ok | Opportunity |
| Glorified Unstable Small Shield Extender Mutaplasmid | everything | 84.3% | 23.99M | 18.57M | 0.8 | 1.3× | 14 | 2 d | – | 0.00 | – | 86.8% | 86.8% | ok | Opportunity |
| StrikeSnipe Ultra S | t2 | 86.8% | 6.40k | 6.68k | 15,199.4 | 1.0× | 5 | 17 h | – | 0.00 | – | 86.8% | 86.8% | ok | Opportunity |
| 150mm 'Musket' Railgun | t2 | 86.7% | 1.14M | 974k | 3.1 | 1.2× | 15 | 2 h | – | 0.00 | – | 86.7% | 86.7% | ok | Opportunity |
| Glorified Unstable Heavy Energy Neutralizer Mutaplasmid | everything | 85.1% | 830M | 736M | 0.8 | 1.1× | 24 | 22 h | – | 0.00 | – | 86.7% | 86.7% | ok | Opportunity |
| 'Ghost' Burst Jammer | t2 | 86.6% | 49.04M | 48.57M | 1.2 | 1.0× | 20 | 2 h | – | 0.00 | – | 86.6% | 86.6% | ok | Opportunity |
| ElectroPunch Ultra S | t2 | 86.5% | 6.20k | 6.10k | 35,097.3 | 1.0× | 14 | 3 h | – | 0.00 | – | 86.5% | 86.5% | ok | Opportunity |
| Glorified Unstable Large Armor Plate Mutaplasmid | everything | 86.5% | 1.08B | 1.06B | 1.0 | 1.0× | 23 | 22 h | – | 0.00 | – | 86.5% | 86.5% | ok | Opportunity |
| Glorified Unstable Stasis Webifier Mutaplasmid | everything | 85.2% | 1.50B | 1.59B | 3.8 | 0.9× | 24 | 2 h | – | 0.00 | – | 86.3% | 86.3% | ok | Opportunity |
| Shadow Control Tower | t2 | 86.3% | 4.85B | 4.50B | 0.0 | 1.1× | 4 | 5 d | – | 0.00 | – | 86.3% | 86.3% | ok | Opportunity |
| Mid-grade Wedge Omega | everything | 86.9% | 1.60B | 1.66B | 0.3 | 1.0× | 6 | 1 d | – | 0.00 | – | 86.2% | 86.2% | ok | Opportunity |
| Glorified Gravid Small Armor Repairer Mutaplasmid | everything | 86.3% | 18.85M | 17.06M | 0.4 | 1.1× | 13 | 1 d | – | 0.00 | – | 86.2% | 86.2% | ok | Opportunity |
| 'Basic' Explosive Energized Membrane | t2 | 86.2% | 664k | 333k | 0.4 | 2.0× | 9 | 6 d | – | 0.00 | – | 86.2% | 86.2% | ok | Opportunity |
| Small 'Wolf' Shield Extender | t2 | 86.2% | 8.20M | 10.52M | 3.5 | 0.8× | 20 | 18 h | – | 0.00 | – | 86.2% | 86.2% | ok | Opportunity |
| Expired Liberated Barbican Filament | everything | 86.1% | 19.87M | 205k | 0.4 | 96.9× | 8 | 7 d | – | 0.00 | – | 86.1% | 86.1% | ok | Opportunity |
| Dread Guristas Ion Field Projection Battery | t2 | 86.1% | 39.20M | 35.86M | 0.6 | 1.1× | 8 | 3 d | – | 0.00 | – | 86.1% | 86.1% | ok | Opportunity |
| Glorified Decayed Large Cap Battery Mutaplasmid | everything | 86.1% | 26.95M | 28.34M | 3.9 | 1.0× | 15 | 2 h | – | 0.00 | – | 86.0% | 86.0% | ok | Opportunity |
| Megacyte Prospecting Array 1 | t2 | 85.9% | 368M | 4.25M | 0.0 | 86.5× | 3 | 2 d | – | 0.00 | – | 85.9% | 85.9% | ok | Opportunity |
| StrikeSnipe Ultra M | t2 | 85.6% | 10.99k | 11.62k | 66,264.8 | 0.9× | 9 | 16 h | – | 0.00 | – | 85.6% | 85.6% | ok | Opportunity |
| Talwar Fleet Issue | t2 | 85.5% | 17.38M | 17.01M | 16.0 | 1.0× | 6 | 3 h | 39.90M | 0.00 | – | 85.5% | 85.5% | ok | Opportunity |
| True Sansha Medium Pulse Laser Battery | t2 | 85.4% | 32.96M | 24.75M | 1.5 | 1.3× | 12 | 3 d | – | 0.00 | – | 85.4% | 85.4% | ok | Opportunity |
| Thermal Coating I | t2 | 85.3% | 99.92k | 44.00k | 44.9 | 2.3× | 6 | 6 h | – | 0.00 | – | 85.3% | 85.3% | ok | Opportunity |
| Large Ancillary Remote Shield Booster | t2 | 85.2% | 23.48M | 2.11M | 66.8 | 11.1× | 15 | 2 h | – | 0.00 | – | 85.2% | 85.2% | ok | Opportunity |
| Capital Explosive Shield Reinforcer I | everything | 85.3% | 27.00M | – | 0.0 | – | 3 | 2 d | – | – | – | 85.1% | 85.1% | ok | Opportunity |
| Dread Guristas Control Tower Small | t2 | 84.7% | 998M | – | 0.0 | – | 6 | 2 d | – | – | – | 84.7% | 84.7% | ok | Opportunity |
| Shadow Sensor Dampening Battery | t2 | 84.6% | 36.55M | 24.82M | 0.1 | 1.5× | 5 | 5 d | – | 0.00 | – | 84.6% | 84.6% | ok | Opportunity |
| Glorified Decayed Capital Shield Booster Mutaplasmid | everything | 84.6% | 82.94M | 69.73M | 0.8 | 1.2× | 26 | 17 h | – | 0.00 | – | 84.5% | 84.5% | ok | Opportunity |
| Glorified Gravid Warp Disruptor Mutaplasmid | everything | 82.3% | 27.99M | 23.47M | 7.2 | 1.2× | 7 | 1 h | – | 0.00 | – | 84.4% | 84.4% | ok | Opportunity |
| Neural Lace 'Bluefire' Net Ablation 960-10 | everything | 84.0% | 242M | 210M | 1.4 | 1.2× | 13 | 2 d | – | 0.00 | – | 84.1% | 84.1% | ok | Opportunity |
| Ammatar Navy Heavy Energy Nosferatu | t2 | 84.1% | 9.90M | 8.45M | 0.8 | 1.2× | 11 | 13 h | – | 0.00 | – | 84.1% | 84.1% | ok | Opportunity |
| Dark Blood Small Beam Laser Battery | t2 | 83.3% | 18.91M | 7.62M | 0.2 | 2.5× | 8 | 3 d | – | 0.00 | – | 83.3% | 83.3% | ok | Opportunity |
| Dark Blood Medium Pulse Laser Battery | t2 | 83.2% | 26.90M | 17.52M | 0.3 | 1.5× | 7 | 3 d | – | 0.00 | – | 83.2% | 83.2% | ok | Opportunity |
| Dark Blood Large Pulse Laser Battery | t2 | 82.8% | 45.01M | 44.11M | 0.1 | 1.0× | 3 | 8 h | – | 0.00 | – | 82.8% | 82.8% | ok | Opportunity |
| 'Squire' Small Remote Capacitor Transmitter | t2 | 82.5% | 2.00M | 2.30M | 0.2 | 0.9× | 15 | 6 d | – | 0.00 | – | 82.5% | 82.5% | ok | Opportunity |
| Small 'Integrative' Hull Repair Unit | t2 | 82.1% | 26.99M | 25.90M | 0.3 | 1.0× | 4 | 2 d | – | 0.00 | – | 82.1% | 82.1% | ok | Opportunity |
| StrikeSnipe Ultra L | t2 | 81.9% | 13.00k | 11.66k | 17,692.8 | 1.1× | 7 | 3 h | – | 0.00 | – | 81.9% | 81.9% | ok | Opportunity |
| 800mm Heavy 'Jolt' Repeating Cannon I | t2 | 81.9% | 13.97M | 6.03M | 2.5 | 2.3× | 9 | 5 h | – | 0.00 | – | 81.9% | 81.9% | ok | Opportunity |
| Shadow Control Tower Medium | t2 | 81.8% | 1.64B | – | 0.0 | – | 6 | 2 d | – | – | – | 81.8% | 81.8% | ok | Opportunity |
| 'Full Duplex' Ballistic Control System | t2 | 81.8% | 61.23M | 49.27M | 15.3 | 1.2× | 10 | 7 h | – | 0.00 | – | 81.8% | 81.8% | ok | Opportunity |
| True Sansha Large Pulse Laser Battery | t2 | 81.8% | 41.42M | 27.69M | 0.1 | 1.5× | 10 | 2 d | – | 0.00 | – | 81.8% | 81.8% | ok | Opportunity |
| Dread Guristas Phase Inversion Battery | t2 | 81.4% | 27.79M | 22.04M | 0.8 | 1.3× | 8 | 3 d | – | 0.00 | – | 81.4% | 81.4% | ok | Opportunity |
| Probe Fleet Issue | t2 | 81.3% | 8.18M | 8.23M | 12.7 | 1.0× | 32 | 0 h | 28.79M | 0.00 | – | 81.3% | 81.3% | ok | Opportunity |
| ElectroPunch Ultra L | t2 | 81.2% | 12.35k | 12.35k | 440,014.3 | 1.0× | 27 | 2 h | – | 0.00 | – | 81.2% | 81.2% | ok | Opportunity |
| Expired Azdaja Redoubt Filament | everything | 81.7% | 12.91M | 1.58M | 1.4 | 8.2× | 23 | 5 h | 90.00M | 0.00 | – | 81.2% | 81.2% | ok | Opportunity |
| Glorified Gravid Medium Armor Repairer Mutaplasmid | everything | 81.2% | 35.06M | 39.81M | 2.0 | 0.9× | 12 | 3 d | – | 0.00 | – | 81.2% | 81.2% | ok | Opportunity |
| Glorified Unstable Small Cap Battery Mutaplasmid | everything | 81.1% | 199M | 163M | 0.6 | 1.2× | 13 | 10 h | – | 0.00 | – | 81.1% | 81.1% | ok | Opportunity |
| Capital Auxiliary Thrusters I | everything | 81.0% | 150M | 158M | 0.0 | 0.9× | 9 | 22 h | – | 0.00 | – | 81.0% | 81.0% | ok | Opportunity |
| Standup Magnetometric ECM Script | t2 | 80.8% | 997k | 240k | 18.7 | 4.1× | 6 | 11 h | – | 0.00 | – | 80.8% | 80.8% | ok | Opportunity |
| Sansha Medium Pulse Laser Battery | t2 | 80.7% | 22.20M | – | 0.0 | – | 8 | 1 d | – | – | – | 80.7% | 80.7% | ok | Opportunity |
| Glorified Gravid Medium Energy Neutralizer Mutaplasmid | everything | 82.4% | 36.90M | 33.05M | 2.5 | 1.1× | 20 | 10 h | – | 0.00 | – | 80.4% | 80.4% | ok | Opportunity |
| Medium Vorton Projector I | t2 | 80.2% | 160M | 121M | 2.3 | 1.3× | 10 | 9 h | – | 0.00 | – | 80.2% | 80.2% | ok | Opportunity |
| Blood Medium Pulse Laser Battery | t2 | 80.1% | 21.38M | – | 0.0 | – | 3 | 5 d | – | – | – | 80.1% | 80.1% | ok | Opportunity |
| True Sansha Medium Beam Laser Battery | t2 | 80.1% | 22.00M | 2.04M | 0.1 | 10.8× | 10 | 3 d | – | 0.00 | – | 80.1% | 80.1% | ok | Opportunity |
| True Sansha Energy Neutralizing Battery | t2 | 80.1% | 19.16M | 16.74M | 0.7 | 1.1× | 14 | 1 d | – | 0.00 | – | 80.1% | 80.1% | ok | Opportunity |
| Dark Blood 25000mm Steel Plates | t2 | 80.0% | 664M | 605M | 0.2 | 1.1× | 11 | 5 h | – | 0.00 | – | 80.0% | 80.0% | ok | Opportunity |
| 'Knight' Medium Remote Capacitor Transmitter | t2 | 79.9% | 5.80M | 4.18M | 3.3 | 1.4× | 17 | 1 h | – | 0.00 | – | 79.9% | 79.9% | ok | Opportunity |
| Dark Blood Capital Energy Nosferatu | t2 | 79.8% | 880M | 655M | 0.1 | 1.3× | 7 | 6 d | – | 0.00 | – | 79.8% | 79.8% | ok | Opportunity |
| Glorified Unstable Ballistic Control System Mutaplasmid | everything | 79.5% | 589M | 686M | 3.0 | 0.9× | 29 | 1 h | – | 0.00 | – | 79.5% | 79.5% | ok | Opportunity |
| Guristas Control Tower Small | t2 | 79.3% | 648M | – | 0.0 | – | 3 | 5 d | – | – | – | 79.3% | 79.3% | ok | Opportunity |
| Shadow Serpentis 50000MN Microwarpdrive | t2 | 79.3% | 1.20B | 1.13B | 0.1 | 1.1× | 7 | 3 h | – | 0.00 | – | 79.3% | 79.3% | ok | Opportunity |
| Serpentis Warp Scrambling Battery | t2 | 79.1% | 23.85M | 25.32M | 0.3 | 0.9× | 14 | 19 h | – | 0.00 | – | 79.1% | 79.1% | ok | Opportunity |
| ElectroPunch Ultra M | t2 | 78.8% | 6.40k | 7.25k | 877,499.1 | 0.9× | 38 | 1 h | – | 0.00 | – | 78.8% | 78.8% | ok | Opportunity |
| Guristas Torpedo Battery | t2 | 78.5% | 19.28M | – | 0.0 | – | 8 | 17 h | – | – | – | 78.5% | 78.5% | ok | Opportunity |
| Small Vorton Projector I | t2 | 78.3% | 93.65M | 81.45M | 1.0 | 1.1× | 21 | 8 h | – | 0.00 | – | 78.3% | 78.3% | ok | Opportunity |
| Guristas Cruise Missile Battery | t2 | 78.2% | 10.00M | 10.00M | 0.1 | 1.0× | 5 | 4 d | 14.90M | 0.00 | 14.90M | 78.2% | 78.2% | ok | Opportunity |
| Domination Large AutoCannon Battery | t2 | 78.0% | 31.38M | 11.30M | 0.2 | 2.8× | 9 | 19 h | – | 0.00 | – | 78.0% | 78.0% | ok | Opportunity |
| Polarized Torpedo Launcher | t2 | 78.0% | 26.05M | 26.51M | 211.9 | 1.0× | 38 | 1 h | – | 0.00 | – | 78.0% | 78.0% | ok | Opportunity |
| Hobgoblin SD-300 | t2 | 77.9% | 24.57k | 16.12k | 415.7 | 1.5× | 15 | 3 h | – | 0.00 | – | 77.9% | 77.9% | ok | Opportunity |
| High-grade Savior Omega | everything | 77.8% | 1.30B | 1.01B | 1.4 | 1.3× | 4 | 3 h | – | 0.00 | – | 77.8% | 77.8% | ok | Opportunity |
| Glorified Unstable Damage Control Mutaplasmid | everything | 80.1% | 1.05B | 1.41B | 0.6 | 0.8× | 22 | 8 h | – | 0.00 | – | 77.7% | 77.7% | ok | Opportunity |
| Domination 10000MN Afterburner | t2 | 77.7% | 768M | 463M | 0.9 | 1.7× | 7 | 1 d | – | 0.00 | – | 77.7% | 77.7% | ok | Opportunity |
| Reconfigured Subspace Calibrator | t2 | 77.5% | 2.33M | 539k | 201.8 | 4.3× | 6 | 1 h | – | 0.00 | – | 77.5% | 77.5% | ok | Opportunity |
| Medium Engine Thermal Shielding I | everything | 78.5% | 900k | 178k | 56.0 | 5.1× | 14 | 11 h | – | 0.00 | – | 77.3% | 77.3% | ok | Opportunity |
| High-grade Mimesis Epsilon | everything | 77.3% | 359M | 295M | 2.4 | 1.2× | 19 | 1 d | – | 0.00 | – | 77.3% | 77.3% | ok | Opportunity |
| Glorified Unstable Magnetic Field Stabilizer Mutaplasmid | everything | 80.0% | 237M | 305M | 2.1 | 0.8× | 35 | 19 h | – | 0.00 | – | 77.0% | 77.0% | ok | Opportunity |
| Glorified Gravid Large Armor Plate Mutaplasmid | everything | 76.8% | 57.56M | 53.01M | 2.2 | 1.1× | 25 | 12 h | – | 0.00 | – | 76.8% | 76.8% | ok | Opportunity |
| Dark Blood Capital Flex Armor Hardener | t2 | 76.8% | 358M | 310M | 0.2 | 1.2× | 26 | 8 h | – | 0.00 | – | 76.8% | 76.8% | ok | Opportunity |
| Small Consortium Vorton Projector | t2 | 76.7% | 277M | 289M | 1.2 | 1.0× | 23 | 8 h | – | 0.00 | – | 76.7% | 76.7% | ok | Opportunity |
| High-grade Nirvana Omega | everything | 73.8% | 1.29B | 1.11B | 13.0 | 1.2× | 8 | 3 h | – | 0.00 | – | 76.4% | 76.4% | ok | Opportunity |
| Glorified Gravid Medium Armor Plate Mutaplasmid | everything | 76.5% | 27.73M | 26.45M | 1.3 | 1.0× | 11 | 1 d | – | 0.00 | – | 76.4% | 76.4% | ok | Opportunity |
| Mid-grade Savior Omega | everything | 71.4% | 700M | 539M | 1.2 | 1.3× | 6 | 0 h | – | 0.00 | – | 76.0% | 76.0% | ok | Opportunity |
| Angel Medium AutoCannon Battery | t2 | 76.0% | 18.75M | 21.43M | 0.1 | 0.9× | 7 | 19 h | – | 0.00 | – | 76.0% | 76.0% | ok | Opportunity |
| Domination Control Tower Medium | t2 | 76.0% | 1.16B | 829M | 0.1 | 1.4× | 6 | 1 d | – | 0.00 | – | 76.0% | 76.0% | ok | Opportunity |
| Shadow Serpentis Capital Flex Armor Hardener | t2 | 75.7% | 340M | 315M | 0.1 | 1.1× | 6 | 3 h | – | 0.00 | – | 75.7% | 75.7% | ok | Opportunity |
| Glorified Gravid Small Armor Plate Mutaplasmid | everything | 75.7% | 6.84M | 5.00M | 0.7 | 1.4× | 17 | 10 h | – | 0.00 | – | 75.7% | 75.7% | ok | Opportunity |
| 'Yurt' Mobile Depot | t2 | 75.6% | 31.47M | 29.46M | 20.9 | 1.1× | 28 | 0 h | 37.50M | 0.00 | – | 75.6% | 75.6% | ok | Opportunity |
| Magnetometric ECM I | t2 | 75.6% | 139k | 124k | 66.1 | 1.1× | 12 | 8 h | 223k | 0.00 | – | 75.6% | 75.6% | ok | Opportunity |
| 'Pickaxe' Rapid Light Missile Launcher | t2 | 75.1% | 8.31M | 6.88M | 5.8 | 1.2× | 10 | 15 h | – | 0.00 | – | 75.1% | 75.1% | ok | Opportunity |
| Glorified Gravid Large Armor Repairer Mutaplasmid | everything | 75.2% | 39.16M | 36.28M | 1.9 | 1.1× | 20 | 17 h | – | 0.00 | – | 75.1% | 75.1% | ok | Opportunity |
| Glorified Gravid Medium Shield Booster Mutaplasmid | everything | 82.7% | 15.94M | 29.40M | 1.3 | 0.5× | 9 | 1 d | – | 0.00 | – | 75.1% | 75.1% | ok | Opportunity |
| High-grade Rapture Omega | everything | 75.2% | 1.18B | 1.10B | 1.8 | 1.1× | 32 | 14 h | – | 0.00 | – | 74.8% | 74.8% | ok | Opportunity |
| Dread Guristas Control Tower | t2 | 74.6% | 2.09B | 2.10B | 0.0 | 1.0× | 5 | 3 d | – | 0.00 | – | 74.6% | 74.6% | ok | Opportunity |
| Capital Nuclear Pulse Generator | t2 | 74.2% | 1.21M | – | 0.0 | – | 6 | 13 h | – | – | – | 74.2% | 74.2% | ok | Opportunity |
| Dread Guristas Capital Flex Shield Hardener | t2 | 74.2% | 298M | 285M | 0.2 | 1.0× | 11 | 1 d | – | 0.00 | – | 74.2% | 74.2% | ok | Opportunity |
| Medium Consortium Vorton Projector | t2 | 74.1% | 692M | 689M | 2.7 | 1.0× | 32 | 11 h | – | 0.00 | – | 74.1% | 74.1% | ok | Opportunity |
| Capital Energy Burst Aerator I | everything | 78.5% | 40.28M | 60.90M | 0.1 | 0.7× | 6 | 3 d | – | 0.00 | – | 74.0% | 74.0% | ok | Opportunity |
| Glorified Unstable Entropic Radiation Sink Mutaplasmid | everything | 73.9% | 270M | 222M | 3.5 | 1.2× | 13 | 1 d | – | 0.00 | – | 73.8% | 73.8% | ok | Opportunity |
| True Sansha Capital Energy Neutralizer | t2 | 73.6% | 578M | – | 0.0 | – | 8 | 3 d | – | – | – | 73.6% | 73.6% | ok | Opportunity |
| 75mm Gatling Rail I | t2 | 73.6% | 18.37k | 4.80k | 332.7 | 3.8× | 24 | 7 h | 14.99k | 0.15 | – | 73.6% | 73.6% | ok | Opportunity |
| Cynosural Navigation | t2 | 73.3% | 432M | 315M | 0.1 | 1.4× | 6 | 1 d | – | 0.00 | – | 73.3% | 73.3% | ok | Opportunity |
| High-grade Mimesis Omega | everything | 73.3% | 733M | 661M | 1.7 | 1.1× | 6 | 3 h | – | 0.00 | – | 73.3% | 73.3% | ok | Opportunity |
| Glorified Decayed Medium Armor Repairer Mutaplasmid | everything | 73.2% | 9.98M | 8.71M | 1.2 | 1.1× | 6 | 3 d | – | 0.00 | – | 73.1% | 73.1% | ok | Opportunity |
| Glorified Decayed Large Armor Plate Mutaplasmid | everything | 74.0% | 15.96M | 19.32M | 0.7 | 0.8× | 13 | 2 h | – | 0.00 | – | 73.1% | 73.1% | ok | Opportunity |
| Large Inverted Signal Field Projector I | everything | 73.0% | 3.90M | 867k | 0.9 | 4.5× | 6 | 4 d | 5.00M | 0.00 | 5.00M | 73.0% | 73.0% | ok | Opportunity |
| Medium Core Defense Charge Economizer I | everything | 73.8% | 419k | 108k | 32.4 | 3.9× | 21 | 7 h | – | 0.00 | – | 72.9% | 72.9% | ok | Opportunity |
| Small Scoped Vorton Projector | t2 | 72.8% | 290M | 165M | 0.4 | 1.8× | 6 | 3 d | – | 0.00 | – | 72.8% | 72.8% | ok | Opportunity |
| Glorified Unstable Large Ancillary Armor Repairer Mutaplasmid | everything | 68.5% | 179M | 138M | 0.3 | 1.3× | 11 | 1 d | – | 0.00 | – | 72.7% | 72.7% | ok | Opportunity |
| Low-grade Mimesis Epsilon | everything | 72.7% | 98.40M | 98.48M | 0.3 | 1.0× | 5 | 1 d | – | 0.00 | – | 72.7% | 72.7% | ok | Opportunity |
| Glorified Gravid 10MN Afterburner Mutaplasmid | everything | 69.1% | 57.96M | 61.38M | 1.5 | 0.9× | 6 | 6 d | – | 0.00 | – | 72.7% | 72.7% | ok | Opportunity |
| High-grade Hydra Omega | everything | 74.0% | 1.27B | 1.20B | 4.2 | 1.1× | 12 | 3 h | – | 0.00 | – | 72.6% | 72.6% | ok | Opportunity |
| Glorified Gravid Small Shield Booster Mutaplasmid | everything | 72.9% | 3.90M | 3.25M | 1.1 | 1.2× | 9 | 6 h | – | 0.00 | – | 72.4% | 72.4% | ok | Opportunity |
| Sansha Control Tower Small | t2 | 72.2% | 444M | 425M | 0.0 | 1.0× | 3 | 6 d | – | 0.00 | – | 72.2% | 72.2% | ok | Opportunity |
| Glorified Decayed Medium Energy Neutralizer Mutaplasmid | everything | 76.4% | 9.50M | 8.57M | 0.5 | 1.1× | 25 | 3 h | – | 0.00 | – | 71.9% | 71.9% | ok | Opportunity |
| Standup Mantis II | t2 | 71.9% | 101M | 96.05M | 0.8 | 1.1× | 7 | 22 h | – | 0.00 | – | 71.9% | 71.9% | ok | Opportunity |
| Glorified Unstable Medium Ancillary Armor Repairer Mutaplasmid | everything | 71.9% | 292M | 306M | 0.1 | 1.0× | 11 | 4 d | – | 0.00 | – | 71.9% | 71.9% | ok | Opportunity |
| Noise-15 'Needlejack' Filament | everything | 72.2% | 8.58M | 8.28M | 13.3 | 1.0× | 7 | 7 h | – | 0.00 | – | 71.7% | 71.7% | ok | Opportunity |
| Sansha Energy Neutralizing Battery | t2 | 71.2% | 12.10M | – | 0.0 | – | 7 | 2 h | – | – | – | 71.2% | 71.2% | ok | Opportunity |
| 650mm Medium 'Jolt' Artillery I | t2 | 71.2% | 1.90M | 1.66M | 1.5 | 1.1× | 13 | 5 h | – | 0.00 | – | 71.2% | 71.2% | ok | Opportunity |
| Entropic Radiation Sink I | t2 | 71.2% | 1.01M | 935k | 333.1 | 1.1× | 46 | 0 h | – | 0.00 | – | 71.2% | 71.2% | ok | Opportunity |
| Afocal Precise Dual Giga Beam Laser | t2 | 71.2% | 172M | – | 0.0 | – | 4 | 4 d | – | – | – | 71.2% | 71.2% | ok | Opportunity |
| Rare Moon Mining Crystal Type B II | t2 | 71.1% | 3.16M | 3.48M | 18.6 | 0.9× | 24 | 5 h | – | 0.00 | – | 71.1% | 71.1% | ok | Opportunity |
| Glorified Unstable Assault Damage Control Mutaplasmid | everything | 61.0% | 300M | 234M | 0.4 | 1.3× | 11 | 6 h | – | 0.00 | – | 71.1% | 71.1% | ok | Opportunity |
| Nova Javelin Rocket | t2 | 71.0% | 123.15 | 87.00 | 308,489.4 | 1.4× | 18 | 22 h | 137.50 | 0.00 | – | 71.0% | 71.0% | ok | Opportunity |
| Erratic Ore Mining Crystal Type B II | t2 | 70.9% | 2.60M | 2.42M | 57.0 | 1.1× | 7 | 5 h | – | 0.00 | – | 70.9% | 70.9% | ok | Opportunity |
| Shield EM Resistance Script | t2 | 70.9% | 33.60k | 26.10k | 115.4 | 1.3× | 13 | 5 d | – | 0.00 | – | 70.9% | 70.9% | ok | Opportunity |
| Signal-15 'Needlejack' Filament | everything | 70.9% | 9.76M | 7.77M | 54.8 | 1.3× | 24 | 3 h | – | 0.00 | – | 70.7% | 70.7% | ok | Opportunity |
| Guristas Control Tower Medium | t2 | 70.6% | 878M | – | 0.0 | – | 4 | 18 h | – | – | – | 70.6% | 70.6% | ok | Opportunity |
| Glorified Gravid Medium Energy Nosferatu Mutaplasmid | everything | 70.5% | 11.83M | 10.70M | 0.6 | 1.1× | 12 | 2 h | – | 0.00 | – | 70.2% | 70.2% | ok | Opportunity |
| Standup Antaeus II | t2 | 70.0% | 92.13M | – | 0.0 | – | 11 | 21 h | – | – | – | 70.0% | 70.0% | ok | Opportunity |
| Dark Blood Capital Energy Neutralizer | t2 | 70.0% | 495M | 467M | 0.2 | 1.1× | 27 | 11 h | – | 0.00 | – | 70.0% | 70.0% | ok | Opportunity |
| Glorified Gravid Warp Scrambler Mutaplasmid | everything | 68.0% | 11.16M | 12.46M | 4.1 | 0.9× | 22 | 6 d | – | 0.00 | – | 70.0% | 70.0% | ok | Opportunity |
| Dual Light Pulse Laser I | t2 | 69.9% | 36.74k | 38.40k | 65.5 | 1.0× | 31 | 6 h | 65.00k | 0.00 | – | 69.9% | 69.9% | ok | Opportunity |
| True Sansha Dual Giga Pulse Laser | t2 | 69.9% | 900M | 600k | 0.0 | 1499.7× | 3 | 2 d | – | 0.00 | – | 69.9% | 69.9% | ok | Opportunity |
| Domination Capital Flex Shield Hardener | t2 | 69.8% | 248M | 211M | 0.2 | 1.2× | 5 | 4 d | – | 0.00 | – | 69.8% | 69.8% | ok | Opportunity |
| Capital Absorption Thruster Array | t2 | 69.7% | 220M | 220M | 1.3 | 1.0× | 6 | 4 h | – | 0.00 | – | 69.7% | 69.7% | ok | Opportunity |
| High-grade Rapture Epsilon | everything | 69.5% | 819M | 766M | 2.7 | 1.1× | 28 | 7 h | – | 0.00 | – | 69.6% | 69.6% | ok | Opportunity |
| Sansha Control Tower Medium | t2 | 69.6% | 849M | – | 0.0 | – | 6 | 7 d | – | – | – | 69.6% | 69.6% | ok | Opportunity |
| Dark Blood Capital Armor Repairer | t2 | 69.5% | 1.42B | 1.32B | 0.3 | 1.1× | 12 | 1 d | – | 0.00 | – | 69.5% | 69.5% | ok | Opportunity |
| Glorified Gravid 50MN Microwarpdrive Mutaplasmid | everything | 68.2% | 78.89M | 70.06M | 2.6 | 1.1× | 10 | 9 h | – | 0.00 | – | 69.5% | 69.5% | ok | Opportunity |
| Glorified Exigent Heavy Drone Durability Mutaplasmid | everything | 69.3% | 66.69M | 55.20M | 0.3 | 1.2× | 10 | 2 d | – | 0.00 | – | 69.3% | 69.3% | ok | Opportunity |
| Standup Cyclops II | t2 | 69.1% | 89.27M | 73.27M | 2.4 | 1.2× | 9 | 15 h | – | 0.00 | – | 69.1% | 69.1% | ok | Opportunity |
| Missile Guidance Computer I | t2 | 69.0% | 27.62k | 27.19k | 400.0 | 1.0× | 22 | 3 h | 59.99k | 0.00 | – | 69.0% | 69.0% | ok | Opportunity |
| Thermal Coating II | t2 | 68.7% | 387k | 483k | 86.6 | 0.8× | 86 | 3 h | 970k | 0.00 | – | 68.7% | 68.7% | ok | Opportunity |
| Low-grade Mimesis Omega | everything | 68.6% | 209M | 198M | 0.2 | 1.1× | 8 | 6 d | – | 0.00 | – | 68.6% | 68.6% | ok | Opportunity |
| Large Engine Thermal Shielding I | everything | 68.2% | 2.97M | 633k | 5.2 | 4.7× | 6 | 12 h | – | 0.00 | – | 68.2% | 68.2% | ok | Opportunity |
| Capital EM Shield Reinforcer I | everything | 41.7% | 10.00M | 7.23M | 3.3 | 1.4× | 3 | 17 h | – | 0.00 | – | 68.2% | 68.2% | ok | Opportunity |
| 'Page' Capacitor Flux Coil I | t2 | 68.1% | 138M | 146M | 5.9 | 1.0× | 32 | 0 h | – | 0.00 | – | 68.1% | 68.1% | ok | Opportunity |
| Dark Blood Control Tower Medium | t2 | 67.6% | 800M | 723M | 0.0 | 1.1× | 3 | 2 d | – | 0.00 | – | 67.6% | 67.6% | ok | Opportunity |
| Radar ECM I | t2 | 67.6% | 98.93k | 60.00k | 51.1 | 1.6× | 6 | 11 h | – | 0.00 | – | 67.6% | 67.6% | ok | Opportunity |
| Omnidirectional Tracking Link I | t2 | 70.2% | 25.17k | 37.04k | 86.7 | 0.7× | 14 | 0 h | 24.99k | 0.02 | – | 67.5% | 67.5% | ok | Opportunity |
| Blood Control Tower Medium | t2 | 67.4% | 780M | – | 0.0 | – | 4 | 6 d | – | – | – | 67.4% | 67.4% | ok | Opportunity |
| Glorified Gravid Large Shield Extender Mutaplasmid | everything | 66.8% | 86.99M | 82.73M | 2.6 | 1.1× | 24 | 1 h | – | 0.00 | – | 67.2% | 67.2% | ok | Opportunity |
| Standup Tyrfing II | t2 | 66.8% | 86.04M | 66.02M | 1.6 | 1.3× | 4 | 15 h | – | 0.00 | – | 66.8% | 66.8% | ok | Opportunity |
| Glorified Decayed Large Armor Repairer Mutaplasmid | everything | 67.9% | 13.80M | 9.40M | 0.3 | 1.5× | 3 | 2 d | – | 0.00 | – | 66.5% | 66.5% | ok | Opportunity |
| Xray S | t2 | 66.4% | 6.67k | 2.87k | 565.1 | 2.3× | 22 | 2 h | 7.13k | 0.00 | 10.00k | 66.4% | 66.4% | ok | Opportunity |
| Low-grade Wedge Omega | everything | 70.6% | 299M | 324M | 0.4 | 0.9× | 8 | 3 h | – | 0.00 | – | 66.4% | 66.4% | ok | Opportunity |
| Polarized Small Focused Pulse Laser | t2 | 66.3% | 4.31M | 3.98M | 123.1 | 1.1× | 36 | 5 h | – | 0.00 | – | 66.3% | 66.3% | ok | Opportunity |
| Capital Ghoul Compact Energy Nosferatu | t2 | 66.1% | 140M | 126M | 0.5 | 1.1× | 9 | 16 h | – | 0.00 | – | 66.1% | 66.1% | ok | Opportunity |
| High-grade Mimesis Gamma | everything | 66.0% | 202M | 193M | 1.7 | 1.0× | 16 | 4 h | – | 0.00 | – | 66.0% | 66.0% | ok | Opportunity |
| Tracking Computer I | t2 | 65.9% | 24.63k | 22.87k | 751.3 | 1.1× | 12 | 1 h | 29.65k | 0.00 | – | 65.9% | 65.9% | ok | Opportunity |
| Mid-grade Mimesis Delta | everything | 65.8% | 105M | 104M | 0.5 | 1.0× | 4 | 5 d | – | 0.00 | – | 65.8% | 65.8% | ok | Opportunity |
| Glorified Gravid 100MN Afterburner Mutaplasmid | everything | 65.8% | 78.89M | 77.60M | 2.1 | 1.0× | 14 | 9 h | – | 0.00 | – | 65.8% | 65.8% | ok | Opportunity |
| Mid-grade Rapture Epsilon | everything | 66.2% | 419M | 340M | 3.6 | 1.2× | 16 | 3 h | – | 0.00 | – | 65.8% | 65.8% | ok | Opportunity |
| Mid-grade Mimesis Epsilon | everything | 65.7% | 109M | 113M | 0.5 | 1.0× | 17 | 5 d | – | 0.00 | – | 65.7% | 65.7% | ok | Opportunity |
| Exploration Detector 1 | t2 | 65.6% | 155M | 154M | 0.1 | 1.0× | 6 | 6 h | – | 0.00 | – | 65.6% | 65.6% | ok | Opportunity |
| High-grade Nirvana Epsilon | everything | 63.6% | 735M | 689M | 14.1 | 1.1× | 28 | 2 h | – | 0.00 | – | 65.3% | 65.3% | ok | Opportunity |
| Glorified Decayed Large Shield Extender Mutaplasmid | everything | 65.4% | 9.77M | 10.18M | 4.1 | 1.0× | 8 | 2 h | – | 0.00 | – | 65.0% | 65.0% | ok | Opportunity |
| High-grade Mimesis Delta | everything | 65.1% | 203M | 198M | 2.3 | 1.0× | 26 | 4 h | – | 0.00 | – | 64.8% | 64.8% | ok | Opportunity |
| Mobile Small Warp Disruptor II | t2 | 64.8% | 8.23M | 4.68M | 65.9 | 1.8× | 17 | 1 h | 9.00M | 0.00 | – | 64.8% | 64.8% | ok | Opportunity |
| Small 'Upir' Energy Nosferatu | t2 | 64.7% | 34.93M | 34.59M | 1.7 | 1.0× | 6 | 13 h | 45.00M | 0.00 | 45.00M | 64.7% | 64.7% | ok | Opportunity |
| Limited Expanded 'Archiver' Cargo | t2 | 64.5% | 24.89M | 21.51M | 6.5 | 1.2× | 17 | 2 h | – | 0.00 | – | 64.5% | 64.5% | ok | Opportunity |
| Glorified Gravid Heavy Energy Nosferatu Mutaplasmid | everything | 64.4% | 13.90M | 12.96M | 1.3 | 1.1× | 4 | 3 d | – | 0.00 | – | 64.4% | 64.4% | ok | Opportunity |
| Capital Bay Loading Accelerator I | everything | 74.7% | 89.99M | 124M | 0.7 | 0.7× | 10 | 6 h | – | 0.00 | – | 64.4% | 64.4% | ok | Opportunity |
| Small Remote Armor Repairer I | t2 | 64.2% | 31.61k | 46.19k | 161.7 | 0.7× | 28 | 7 d | 160k | 0.00 | – | 64.4% | 64.4% | ok | Opportunity |
| Glorified Decayed Heavy Warp Scrambler Mutaplasmid | everything | 64.7% | 16.40M | 15.64M | 0.5 | 1.0× | 13 | 19 h | – | 0.00 | – | 64.4% | 64.4% | ok | Opportunity |
| Standup Dromi II | t2 | 64.4% | 72.52M | 56.83M | 2.9 | 1.3× | 6 | 1 h | – | 0.00 | – | 64.4% | 64.4% | ok | Opportunity |
| Glorified Decayed Small Energy Neutralizer Mutaplasmid | everything | 65.2% | 3.37M | 3.51M | 1.5 | 1.0× | 17 | 7 h | – | 0.00 | – | 64.3% | 64.3% | ok | Opportunity |
| Mid-grade Mimesis Omega | everything | 63.3% | 258M | 248M | 0.6 | 1.0× | 13 | 0 h | – | 0.00 | – | 64.0% | 64.0% | ok | Opportunity |
| Sansha Large Beam Laser Battery | t2 | 64.0% | 24.00M | 6.00M | 0.0 | 4.0× | 7 | 1 d | – | 0.00 | – | 64.0% | 64.0% | ok | Opportunity |
| 'Packrat' Mobile Tractor Unit | t2 | 63.8% | 26.98M | 26.49M | 142.2 | 1.0× | 56 | 20 h | 40.00M | 0.00 | – | 63.8% | 63.8% | ok | Opportunity |
| Common Moon Mining Crystal Type C II | t2 | 63.7% | 3.28M | 3.29M | 0.4 | 1.0× | 6 | 3 d | – | 0.00 | – | 63.7% | 63.7% | ok | Opportunity |
| Erratic Ore Mining Crystal Type A II | t2 | 65.8% | 1.58M | 1.50M | 31.7 | 1.1× | 5 | 3 h | 1.20M | 9.16 | 1.48M | 63.7% | 56.4% | ok | Opportunity |
| 125mm Gatling AutoCannon I | t2 | 63.3% | 12.45k | 7.45k | 475.4 | 1.7× | 13 | 3 h | 12.46k | 0.00 | – | 63.3% | 63.3% | ok | Opportunity |
| Glorified Radical Drone Damage Amplifier Mutaplasmid | everything | 63.7% | 1.07B | 1.11B | 0.7 | 1.0× | 20 | 8 h | – | 0.00 | – | 63.2% | 63.2% | ok | Opportunity |
| Small Standard Container | t2 | 62.9% | 12.28k | 8.50k | 433.4 | 1.4× | 12 | 3 h | 7.89k | 0.19 | 46.18k | 62.9% | 62.9% | ok | Opportunity |
| Standup Cenobite II | t2 | 62.8% | 62.72M | 38.37M | 0.3 | 1.6× | 13 | 2 h | – | 0.00 | – | 62.8% | 62.8% | ok | Opportunity |
| Capital Hybrid Burst Aerator I | everything | 62.9% | 114M | 114M | 0.4 | 1.0× | 5 | 5 h | – | 0.00 | – | 62.8% | 62.8% | ok | Opportunity |
| 'Chainmail' 200mm Steel Plates | t2 | 62.3% | 7.49M | 8.05M | 5.6 | 0.9× | 49 | 5 h | – | 0.00 | – | 62.3% | 62.3% | ok | Opportunity |
| Capital Radiation Conversion Unit | t2 | 61.7% | 81.55M | 80.42M | 2.7 | 1.0× | 11 | 11 h | – | 0.00 | – | 61.7% | 61.7% | ok | Opportunity |
| Large Remote Armor Repairer I | t2 | 61.6% | 185k | 176k | 62.5 | 1.0× | 11 | 3 h | 178k | 0.10 | – | 61.6% | 61.6% | ok | Opportunity |
| Strong Exile Booster | everything | 58.2% | 29.65M | 19.20M | 85.2 | 1.5× | 11 | 0 h | – | 0.00 | – | 61.6% | 61.6% | ok | Opportunity |
| Guidance Disruptor I | t2 | 61.6% | 99.52k | 129k | 56.9 | 0.8× | 19 | 4 h | 99.99k | 0.00 | – | 61.6% | 61.6% | ok | Opportunity |
| Polarized Neutron Blaster Cannon | t2 | 61.4% | 15.99M | 13.87M | 141.4 | 1.2× | 50 | 1 h | – | 0.00 | – | 61.4% | 61.4% | ok | Opportunity |
| Polarized Light Neutron Blaster | t2 | 61.4% | 3.80M | 3.21M | 127.2 | 1.2× | 45 | 2 h | – | 0.00 | – | 61.4% | 61.4% | ok | Opportunity |
| Shield Explosive Resistance Script | t2 | 61.0% | 36.80k | 25.09k | 88.2 | 1.5× | 16 | 4 h | – | 0.00 | – | 61.0% | 61.0% | ok | Opportunity |
| Praetor TD-900 | t2 | 61.0% | 246k | 162k | 6.7 | 1.5× | 17 | 8 h | – | 0.00 | – | 61.0% | 61.0% | ok | Opportunity |
| Small Plasma Smartbomb II | t2 | 60.9% | 700k | 576k | 9.1 | 1.2× | 10 | 4 h | 500k | 0.11 | – | 60.9% | 60.9% | ok | Opportunity |
| High-grade Hydra Epsilon | everything | 60.8% | 754M | 731M | 5.0 | 1.0× | 12 | 11 h | – | 0.00 | – | 60.9% | 60.9% | ok | Opportunity |
| Large AutoCannon Battery | t2 | 60.8% | 14.50M | 11.55M | 1.8 | 1.3× | 7 | 8 h | – | 0.00 | – | 60.8% | 60.8% | ok | Opportunity |
| Medium Remote Hull Repairer II | t2 | 60.8% | 4.99M | 1.57M | 3.7 | 3.2× | 3 | 1 d | – | 0.00 | – | 60.8% | 60.8% | ok | Opportunity |
| Glorified Gravid 500MN Microwarpdrive Mutaplasmid | everything | 57.9% | 44.42M | 46.16M | 1.2 | 1.0× | 9 | 8 h | – | 0.00 | – | 60.8% | 60.8% | ok | Opportunity |
| Mjolnir Rage XL Torpedo | t2 | 60.7% | 16.13k | 9.52k | 28,317.2 | 1.7× | 9 | 1 h | – | 0.00 | – | 60.7% | 60.7% | ok | Opportunity |
| Capital Hydraulic Bay Thrusters I | everything | 60.6% | 70.00M | 58.66M | 0.5 | 1.2× | 3 | 16 h | – | 0.00 | – | 60.6% | 60.6% | ok | Opportunity |
| 'Shady' Sensor Booster | t2 | 60.4% | 14.35M | 11.54M | 6.8 | 1.2× | 4 | 4 d | – | 0.00 | – | 60.4% | 60.4% | ok | Opportunity |
| Large Proton Smartbomb I | t2 | 60.2% | 1.67M | 1.12M | 51.7 | 1.5× | 11 | 9 h | – | 0.00 | – | 60.2% | 60.2% | ok | Opportunity |
| Small Algid Hybrid Administrations Unit I | everything | 61.6% | 629k | 525k | 61.5 | 1.2× | 29 | 1 h | 750k | 0.00 | – | 60.2% | 60.2% | ok | Opportunity |
| Expired Conflux Eyrie Filament | everything | 60.1% | 9.90M | 1.83M | 0.4 | 5.4× | 5 | 4 d | – | 0.00 | – | 60.1% | 60.1% | ok | Opportunity |
| Mid-grade Mimesis Beta | everything | 60.0% | 79.87M | 75.69M | 0.8 | 1.1× | 7 | 2 d | – | 0.00 | – | 60.0% | 60.0% | ok | Opportunity |
| Arbalest Compact XL Cruise Missile Launcher | t2 | 60.0% | 147M | 50.46M | 0.1 | 2.9× | 5 | 1 h | – | 0.00 | – | 60.0% | 60.0% | ok | Opportunity |
| Low-grade Wedge Epsilon | everything | 61.5% | 220M | 228M | 0.6 | 1.0× | 9 | 18 h | – | 0.00 | – | 59.9% | 59.9% | ok | Opportunity |
| Small 'Caltrop' Energy Neutralizer | t2 | 59.8% | 30.00M | 26.30M | 1.3 | 1.1× | 13 | 1 d | – | 0.00 | – | 59.8% | 59.8% | ok | Opportunity |
| Capital Liquid Cooled Electronics I | everything | 59.8% | 12.93M | – | 0.0 | – | 4 | 22 h | – | – | – | 59.7% | 59.7% | ok | Opportunity |
| Nocxium Prospecting Array 3 | t2 | 59.7% | 350M | 349M | 0.1 | 1.0× | 4 | 6 d | – | 0.00 | – | 59.7% | 59.7% | ok | Opportunity |
| Warp Scrambler I | t2 | 59.6% | 187k | 106k | 914.9 | 1.8× | 17 | 3 h | 180k | 0.01 | – | 59.6% | 59.6% | ok | Opportunity |
| Blood Control Tower | t2 | 59.6% | 1.20B | 1.38B | 0.1 | 0.9× | 4 | 6 d | – | 0.00 | – | 59.6% | 59.6% | ok | Opportunity |
| 'Augmented' Infiltrator | t2 | 59.6% | 22.50M | 22.14M | 63.1 | 1.0× | 16 | 1 d | – | 0.00 | – | 59.6% | 59.6% | ok | Opportunity |
| High-grade Mimesis Beta | everything | 59.4% | 157M | 148M | 1.8 | 1.1× | 15 | 6 h | – | 0.00 | – | 59.3% | 59.3% | ok | Opportunity |
| Power Monitoring Division 2 | t2 | 59.3% | 399M | 312M | 0.3 | 1.3× | 3 | 6 h | – | 0.00 | – | 59.3% | 59.3% | ok | Opportunity |
| Simple Asteroid Mining Crystal Type C II | t2 | 59.3% | 1.13M | 1.06M | 25.4 | 1.1× | 10 | 4 h | – | 0.00 | – | 59.3% | 59.3% | ok | Opportunity |
| 'Inception' Target Painter | t2 | 59.1% | 19.98M | 21.64M | 3.7 | 0.9× | 33 | 1 d | – | 0.00 | – | 59.1% | 59.1% | ok | Opportunity |
| Anode Scoped Dual Giga Beam Laser | t2 | 59.1% | 116M | – | 0.0 | – | 5 | 12 h | – | – | – | 59.1% | 59.1% | ok | Opportunity |
| 'Excavator' Ice Harvesting Drone | t2 | 59.1% | 326M | 302M | 7.0 | 1.1× | 22 | 0 h | 339M | 0.00 | – | 59.1% | 59.1% | ok | Opportunity |
| Mexallon Prospecting Array 3 | t2 | 59.1% | 344M | 398M | 0.1 | 0.9× | 5 | 6 d | – | 0.00 | – | 59.1% | 59.1% | ok | Opportunity |
| Medium Remote Shield Booster I | t2 | 59.0% | 68.00k | 62.18k | 51.8 | 1.1× | 8 | 1 d | 100k | 0.00 | 187k | 59.0% | 59.0% | ok | Opportunity |
| Microwave M | t2 | 58.9% | 27.25k | 4.07k | 455.0 | 6.7× | 9 | 6 h | – | 0.00 | – | 58.9% | 58.9% | ok | Opportunity |
| Arbalest Compact Rapid Torpedo Launcher | t2 | 58.9% | 149M | – | 0.0 | – | 9 | 7 h | – | – | – | 58.9% | 58.9% | ok | Opportunity |
| Standup Firbolg II | t2 | 58.8% | 25.64M | 25.71M | 24.3 | 1.0× | 27 | 3 h | – | 0.00 | – | 58.8% | 58.8% | ok | Opportunity |
| Medium Ancillary Armor Repairer | t2 | 58.5% | 1.61M | 1.63M | 503.9 | 1.0× | 26 | 2 h | 1.55M | 0.00 | – | 58.5% | 58.5% | ok | Opportunity |
| Coherent Asteroid Mining Crystal Type C II | t2 | 58.4% | 1.51M | 1.39M | 9.5 | 1.1× | 5 | 3 d | 3.50M | 0.00 | – | 58.4% | 58.4% | ok | Opportunity |
| Standup Ametat II | t2 | 58.3% | 79.89M | 51.64M | 1.2 | 1.5× | 10 | 16 h | – | 0.00 | – | 58.3% | 58.3% | ok | Opportunity |
| Tungsten Charge XL | t2 | 58.3% | 1.49k | 428.38 | 516.7 | 3.5× | 19 | 3 d | – | 0.00 | – | 58.3% | 58.3% | ok | Opportunity |
| Multifrequency M | t2 | 58.2% | 33.64k | 22.05k | 2,271.9 | 1.5× | 18 | 1 h | 39.00k | 0.00 | – | 58.2% | 58.2% | ok | Opportunity |
| Capital Solace Scoped Remote Armor Repairer | t2 | 58.2% | 111M | 101M | 5.7 | 1.1× | 14 | 1 h | – | 0.00 | – | 58.2% | 58.2% | ok | Opportunity |
| Glorified Gravid X-Large Shield Booster Mutaplasmid | everything | 28.9% | 58.48M | 34.11M | 1.6 | 1.7× | 6 | 3 h | – | 0.00 | – | 57.8% | 57.8% | ok | Opportunity |
| Cargo Scanner I | t2 | 57.7% | 7.89k | 10.24k | 160.3 | 0.8× | 53 | 9 h | 39.99k | 0.00 | – | 57.7% | 57.7% | ok | Opportunity |
| Polarized Rocket Launcher | t2 | 57.6% | 2.37M | 2.31M | 99.1 | 1.0× | 62 | 2 h | – | 0.00 | – | 57.6% | 57.6% | ok | Opportunity |
| Glorified Gravid Entropic Radiation Sink Mutaplasmid | everything | 67.2% | 58.09M | 31.28M | 3.6 | 1.9× | 13 | 6 h | – | 0.00 | – | 57.6% | 57.6% | ok | Opportunity |
| 'Hustler' Heavy Neutron Blaster I | t2 | 57.5% | 15.95M | 8.25M | 3.2 | 1.9× | 9 | 1 h | – | 0.00 | – | 57.5% | 57.5% | ok | Opportunity |
| Mid-grade Mimesis Gamma | everything | 55.9% | 77.98M | 82.85M | 0.5 | 0.9× | 15 | 1 d | – | 0.00 | – | 57.5% | 57.5% | ok | Opportunity |
| Capital Warhead Calefaction Catalyst I | everything | 57.1% | 78.97M | 86.56M | 0.2 | 0.9× | 8 | 4 d | – | 0.00 | – | 57.1% | 57.1% | ok | Opportunity |
| Capital Hybrid Collision Accelerator I | everything | 59.6% | 109M | 124M | 0.0 | 0.9× | 8 | 1 h | – | 0.00 | – | 57.1% | 57.1% | ok | Opportunity |
| Target Painter I | t2 | 57.4% | 105k | 72.95k | 236.4 | 1.4× | 11 | 0 h | 90.00k | 0.06 | – | 57.1% | 57.1% | ok | Opportunity |
| Standup Reprocessing Facility I | t2 | 57.1% | 44.81M | 27.81M | 7.5 | 1.6× | 4 | 5 h | – | 0.00 | – | 57.1% | 57.1% | ok | Opportunity |
| Scorch S | t2 | 56.9% | 67.06k | 69.00k | 5,459.0 | 1.0× | 55 | 1 h | 99.90k | 0.00 | – | 56.9% | 56.9% | ok | Opportunity |
| Small Blaster Battery | t2 | 56.4% | 3.50M | 4.24M | 1.5 | 0.8× | 18 | 4 h | – | 0.00 | – | 56.4% | 56.4% | ok | Opportunity |
| Arbalest Compact XL Torpedo Launcher | t2 | 56.3% | 131M | 90.66M | 0.6 | 1.4× | 4 | 6 d | – | 0.00 | – | 56.3% | 56.3% | ok | Opportunity |
| Acolyte TD-300 | t2 | 56.2% | 8.80k | 9.83k | 210.9 | 0.9× | 20 | 8 h | – | 0.00 | – | 56.2% | 56.2% | ok | Opportunity |
| Mobile Phase Anchor | t2 | 56.2% | 9.10M | 6.92M | 18.1 | 1.3× | 10 | 11 h | 9.10M | 0.22 | – | 56.2% | 56.2% | ok | Opportunity |
| Glorified Exigent Light Drone Projection Mutaplasmid | everything | 58.4% | 9.30M | 6.10M | 0.1 | 1.5× | 16 | 1 d | – | 0.00 | – | 56.0% | 56.0% | ok | Opportunity |
| TE-2100 Ample XL Torpedo Launcher | t2 | 56.0% | 116M | 112M | 0.7 | 1.0× | 13 | 1 d | – | 0.00 | – | 56.0% | 56.0% | ok | Opportunity |
| 'Natura' Warp Core Stabilizer I | t2 | 55.7% | 400M | 140M | 0.9 | 2.9× | 3 | 1 h | – | 0.00 | – | 55.7% | 55.7% | ok | Opportunity |
| Expired Sentinel MZ Filament | everything | 68.8% | 10.00M | 834k | 0.6 | 12.0× | 3 | 14 h | – | 0.00 | – | 55.7% | 55.7% | ok | Opportunity |
| Standup Scarab II | t2 | 55.7% | 48.49M | 47.84M | 1.9 | 1.0× | 7 | 4 d | – | 0.00 | – | 55.7% | 55.7% | ok | Opportunity |
| Fusion S | t2 | 55.4% | 30.58 | 18.12 | 1,012,107.1 | 1.7× | 8 | 3 h | 25.00 | 0.55 | – | 55.4% | 52.1% | ok | Opportunity |
| Low-grade Rapture Epsilon | everything | 55.9% | 263M | 239M | 4.4 | 1.1× | 21 | 3 h | – | 0.00 | – | 55.2% | 55.2% | ok | Opportunity |
| Minor Threat Detection Array 2 | t2 | 55.1% | 429M | 423M | 0.2 | 1.0× | 3 | 6 h | – | 0.00 | – | 55.1% | 55.1% | ok | Opportunity |
| Minor Threat Detection Array 3 | t2 | 55.1% | 684M | 685M | 0.3 | 1.0× | 6 | 6 h | – | 0.00 | – | 55.1% | 55.1% | ok | Opportunity |
| Capital Hybrid Metastasis Adjuster I | everything | 58.5% | 61.19M | 83.82M | 0.5 | 0.7× | 6 | 1 h | – | 0.00 | – | 55.0% | 55.0% | ok | Opportunity |
| Sensor Optimization Charge | t2 | 55.0% | 840.03 | 590.98 | 133,144.0 | 1.4× | 23 | 2 h | 400.00 | 0.00 | – | 55.0% | 55.0% | ok | Opportunity |
| Glorified Decayed 5MN Microwarpdrive Mutaplasmid | everything | 55.0% | 6.99M | 6.62M | 2.5 | 1.1× | 17 | 6 h | – | 0.00 | – | 55.0% | 55.0% | ok | Opportunity |
| Nova Precision XL Cruise Missile | t2 | 54.7% | 10.10k | 6.14k | 996.0 | 1.6× | 12 | 2 d | – | 0.00 | – | 54.7% | 54.7% | ok | Opportunity |
| Small Particle Dispersion Augmentor I | everything | 54.7% | 66.94k | 40.80k | 93.6 | 1.6× | 10 | 15 h | 85.00k | 0.00 | – | 54.7% | 54.7% | ok | Opportunity |
| Medium Hybrid Discharge Elutriation I | everything | 54.7% | 813k | 493k | 1.1 | 1.6× | 7 | 21 h | – | 0.00 | – | 54.7% | 54.7% | ok | Opportunity |
| 'Augmented' Hobgoblin | t2 | 54.6% | 4.10M | 4.05M | 323.1 | 1.0× | 43 | 1 h | 25.56M | 0.00 | – | 54.6% | 54.6% | ok | Opportunity |
| Shield Command Burst II | t2 | 54.6% | 3.09M | 2.03M | 426.9 | 1.5× | 39 | 0 h | 2.20M | 0.05 | – | 54.6% | 54.6% | ok | Opportunity |
| Glorified Gravid Small Shield Extender Mutaplasmid | everything | 55.3% | 2.00M | 1.75M | 0.8 | 1.1× | 26 | 1 h | – | 0.00 | – | 54.5% | 54.5% | ok | Opportunity |
| Small Thermal Shield Reinforcer I | everything | 58.1% | 49.57k | 44.53k | 429.0 | 1.1× | 35 | 0 h | 100k | 0.00 | – | 54.4% | 54.4% | ok | Opportunity |
| 'Cold Wind' Kinetic Reaper | t2 | 54.3% | 1.18B | 1.18B | 0.0 | 1.0× | 6 | 2 h | – | 0.00 | – | 54.3% | 54.3% | ok | Opportunity |
| Capital Projectile Metastasis Adjuster I | everything | 61.6% | 11.05M | 15.77M | 0.2 | 0.7× | 12 | 0 h | – | 0.00 | – | 54.3% | 54.3% | ok | Opportunity |
| Structure Construction Parts | t2 | 54.1% | 69.99M | 51.56M | 3.0 | 1.4× | 3 | 10 h | – | 0.00 | – | 54.1% | 54.1% | ok | Opportunity |
| Small Algid Energy Administrations Unit I | everything | 54.7% | 127k | 113k | 74.5 | 1.1× | 13 | 1 h | 136k | 0.00 | – | 53.9% | 53.9% | ok | Opportunity |
| Small Artillery Battery | t2 | 53.8% | 3.29M | 2.92M | 12.5 | 1.1× | 8 | 13 h | – | 0.00 | – | 53.8% | 53.8% | ok | Opportunity |
| Cruise Missile Launcher I | t2 | 53.8% | 139k | 206k | 154.9 | 0.7× | 32 | 3 h | 125k | 0.09 | 150k | 53.8% | 53.8% | ok | Opportunity |
| Auto Targeting System I | t2 | 53.8% | 12.75k | 12.61k | 627.6 | 1.0× | 11 | 6 d | 29.99k | 0.00 | – | 53.8% | 53.8% | ok | Opportunity |
| Thermal Shield Amplifier II | t2 | 53.8% | 999k | 685k | 225.8 | 1.5× | 5 | 5 h | 685k | 0.28 | – | 53.8% | 40.0% | ok | Opportunity |
| Small Projectile Locus Coordinator I | everything | 53.7% | 79.75k | 29.56k | 49.6 | 2.7× | 5 | 1 d | 22.80k | 0.12 | – | 53.6% | 53.6% | ok | Opportunity |
| Cynosural Suppression | t2 | 53.5% | 450M | – | 0.0 | – | 4 | 15 h | – | – | – | 53.5% | 53.5% | ok | Opportunity |
| Inferno Rage XL Torpedo | t2 | 53.4% | 17.78k | 12.02k | 10,917.8 | 1.5× | 5 | 7 h | – | 0.00 | – | 53.4% | 53.4% | ok | Opportunity |
| Multispectrum Coating II | t2 | 53.4% | 225k | 246k | 923.4 | 0.9× | 67 | 3 h | 500k | 0.00 | – | 53.4% | 53.4% | ok | Opportunity |
| Capital Energy Metastasis Adjuster I | everything | 54.3% | 14.67M | 19.04M | 0.8 | 0.8× | 7 | 1 d | – | 0.00 | – | 53.4% | 53.4% | ok | Opportunity |
| High-grade Nirvana Delta | everything | 52.7% | 478M | 466M | 13.5 | 1.0× | 20 | 3 h | – | 0.00 | – | 53.4% | 53.4% | ok | Opportunity |
| Mjolnir Auto-Targeting Cruise Missile I | t2 | 53.3% | 610.56 | 338.35 | 1,055,803.3 | 1.8× | 4 | 4 h | – | 0.00 | – | 53.3% | 53.3% | ok | Opportunity |
| Entropic Radiation Sink II | t2 | 53.0% | 2.10M | 2.19M | 931.8 | 1.0× | 77 | 0 h | 181M | 0.00 | – | 53.0% | 53.0% | ok | Opportunity |
| Large Pulse Laser Battery | t2 | 52.9% | 11.82M | 9.40M | 4.2 | 1.3× | 12 | 5 h | – | 0.00 | – | 52.9% | 52.9% | ok | Opportunity |
| Small Kinetic Shield Reinforcer I | everything | 48.8% | 47.65k | 30.14k | 172.5 | 1.6× | 5 | 7 h | 20.50k | 0.01 | – | 52.7% | 52.7% | ok | Opportunity |
| Capital Magpulse Thruster | t2 | 52.7% | 848k | 871k | 173.7 | 1.0× | 11 | 3 h | – | 0.00 | – | 52.7% | 52.7% | ok | Opportunity |
| 'Augmented' Hornet | t2 | 52.6% | 4.45M | 4.44M | 190.8 | 1.0× | 20 | 1 h | 7.99M | 0.00 | – | 52.6% | 52.6% | ok | Opportunity |
| Capital Remote Hull Repairer II | t2 | 52.3% | 158M | 180M | 0.0 | 0.9× | 5 | 1 d | – | 0.00 | – | 52.3% | 52.3% | ok | Opportunity |
| Mercoxit Asteroid Mining Crystal Type C II | t2 | 52.2% | 3.36M | 2.84M | 2.1 | 1.2× | 8 | 3 d | – | 0.00 | – | 52.2% | 52.2% | ok | Opportunity |
| Advanced Logistics Network | t2 | 52.2% | 399M | – | 0.0 | – | 4 | 4 d | – | – | – | 52.2% | 52.2% | ok | Opportunity |
| EMP M | t2 | 52.1% | 184.39 | 123.22 | 1,451,914.8 | 1.5× | 19 | 4 h | 449.40 | 0.00 | – | 52.1% | 52.1% | ok | Opportunity |
| Scarab II | t2 | 52.0% | 46.70M | 31.46M | 13.4 | 1.5× | 25 | 0 h | 67.50M | 0.00 | – | 52.0% | 52.0% | ok | Opportunity |
| Glorified Decayed X-Large Shield Booster Mutaplasmid | everything | 61.1% | 25.99M | 16.29M | 0.3 | 1.6× | 21 | 13 h | – | 0.00 | – | 52.0% | 52.0% | ok | Opportunity |
| Microwave XL | t2 | 52.0% | 1.40M | 966k | 1.5 | 1.4× | 8 | 5 h | – | 0.00 | – | 52.0% | 52.0% | ok | Opportunity |
| Structure Market Network | t2 | 51.8% | 223M | 108M | 3.4 | 2.1× | 6 | 1 h | – | 0.00 | – | 51.8% | 51.8% | ok | Opportunity |
| Shield Thermal Resistance Script | t2 | 51.4% | 26.94k | 21.83k | 63.7 | 1.2× | 10 | 6 h | – | 0.00 | – | 51.4% | 51.4% | ok | Opportunity |
| Standup Guided Bomb Launcher I | t2 | 51.2% | 243M | 109M | 1.7 | 2.2× | 4 | 13 h | – | 0.00 | – | 51.2% | 51.2% | ok | Opportunity |
| Medium Beam Laser Battery | t2 | 51.2% | 6.78M | 7.04M | 8.8 | 1.0× | 18 | 11 h | 6.56M | 0.34 | – | 51.2% | 49.8% | ok | Opportunity |
| Standup Layered Armor Plating II | t2 | 51.2% | 229M | 170M | 5.7 | 1.3× | 8 | 3 h | – | 0.00 | – | 51.2% | 51.2% | ok | Opportunity |
| Small Polycarbon Engine Housing I | everything | 55.8% | 88.77k | 72.28k | 797.4 | 1.2× | 31 | 3 h | 117k | 0.00 | – | 51.2% | 51.2% | ok | Opportunity |
| TE-2100 Ample XL Cruise Missile Launcher | t2 | 51.1% | 106M | 95.62M | 0.4 | 1.1× | 5 | 7 h | – | 0.00 | – | 51.1% | 51.1% | ok | Opportunity |
| 10000MN Monopropellant Enduring Afterburner | t2 | 50.9% | 83.05M | 81.71M | 11.6 | 1.0× | 33 | 1 h | – | 0.00 | – | 50.9% | 50.9% | ok | Opportunity |
| Medium Compact Vorton Projector | t2 | 50.9% | 287M | 197M | 0.1 | 1.5× | 6 | 3 d | – | 0.00 | – | 50.9% | 50.9% | ok | Opportunity |
| Explosive Shield Amplifier I | t2 | 50.9% | 83.84k | 46.72k | 14.5 | 1.8× | 17 | 5 h | 49.99k | 0.69 | 99.99k | 50.9% | 20.9% | ok | Opportunity |
| Multispectral ECM I | t2 | 50.8% | 109k | 55.34k | 26.3 | 2.0× | 9 | 3 h | – | 0.00 | – | 50.8% | 50.8% | ok | Opportunity |
| Gamma S | t2 | 50.7% | 7.39k | 4.29k | 877.0 | 1.7× | 40 | 8 h | 15.00k | 0.00 | – | 50.7% | 50.7% | ok | Opportunity |
| Uncommon Moon Mining Crystal Type C II | t2 | 50.7% | 2.62M | 1.02M | 0.5 | 2.6× | 3 | 15 h | – | 0.00 | – | 50.7% | 50.7% | ok | Opportunity |
| Glorified Unstable Large Remote Armor Repairer Mutaplasmid | everything | 42.5% | 403M | 212M | 3.1 | 1.9× | 11 | 2 h | – | 0.00 | – | 50.5% | 50.5% | ok | Opportunity |
| Mjolnir Javelin Rocket | t2 | 50.5% | 67.74 | 64.18 | 252,572.8 | 1.1× | 18 | 2 h | 70.00 | 0.00 | – | 50.5% | 50.5% | ok | Opportunity |
| Genetic Safeguard Filter | t2 | 50.4% | 88.68M | 88.11M | 74.7 | 1.0× | 16 | 3 h | – | 0.00 | – | 50.4% | 50.4% | ok | Opportunity |
| Small AutoCannon Battery | t2 | 50.3% | 3.00M | 2.58M | 6.6 | 1.2× | 8 | 7 d | – | 0.00 | – | 50.3% | 50.3% | ok | Opportunity |
| Infrared XL | t2 | 50.1% | 782k | 476k | 1.3 | 1.6× | 9 | 8 h | – | 0.00 | – | 50.1% | 50.1% | ok | Opportunity |
| 'Portcullis' Reactor Control Unit I | t2 | 49.8% | 5.60M | 5.10M | 5.5 | 1.1× | 37 | 13 h | – | 0.00 | – | 49.8% | 49.8% | ok | Opportunity |
| Glorified Decayed 10MN Afterburner Mutaplasmid | everything | 49.2% | 10.55M | 9.33M | 1.5 | 1.1× | 16 | 4 d | – | 0.00 | – | 49.7% | 49.7% | ok | Opportunity |
| 'Firewall' Signal Amplifier | t2 | 49.7% | 9.23M | 12.01M | 4.1 | 0.8× | 34 | 1 h | – | 0.00 | – | 49.7% | 49.7% | ok | Opportunity |
| Small Beam Laser Battery | t2 | 49.6% | 2.97M | 2.38M | 11.0 | 1.2× | 13 | 6 h | – | 0.00 | – | 49.6% | 49.6% | ok | Opportunity |
| Medium Pulse Laser Battery | t2 | 49.6% | 6.38M | 5.92M | 7.0 | 1.1× | 12 | 3 d | – | 0.00 | – | 49.6% | 49.6% | ok | Opportunity |
| Major Threat Detection Array 3 | t2 | 49.6% | 601M | 569M | 1.0 | 1.1× | 11 | 3 h | – | 0.00 | – | 49.6% | 49.6% | ok | Opportunity |
| Veles Heavy Entropic Disintegrator | t2 | 49.6% | 65.48M | 63.86M | 64.0 | 1.0× | 45 | 16 h | – | 0.00 | – | 49.6% | 49.6% | ok | Opportunity |
| Shield Kinetic Resistance Script | t2 | 49.4% | 23.73k | 14.39k | 75.0 | 1.6× | 14 | 4 h | – | 0.00 | – | 49.4% | 49.4% | ok | Opportunity |
| X-Large 'Locomotive' Shield Booster | t2 | 49.4% | 6.83M | 7.31M | 1.9 | 0.9× | 48 | 1 h | – | 0.00 | – | 49.4% | 49.4% | ok | Opportunity |
| High-grade Nirvana Gamma | everything | 51.8% | 429M | 397M | 13.9 | 1.1× | 32 | 2 h | – | 0.00 | – | 49.3% | 49.3% | ok | Opportunity |
| Minor Threat Detection Array 1 | t2 | 49.2% | 114M | 88.40M | 0.6 | 1.3× | 7 | 2 d | – | 0.00 | – | 49.2% | 49.2% | ok | Opportunity |
| Missile Precision Disruption Script | t2 | 49.1% | 18.71k | 17.07k | 1,345.8 | 1.1× | 38 | 1 h | – | 0.00 | – | 49.1% | 49.1% | ok | Opportunity |
| Hail S | t2 | 49.0% | 59.59 | 60.05 | 2,730,011.8 | 1.0× | 37 | 0 h | 11.20k | 0.00 | – | 49.0% | 49.0% | ok | Opportunity |
| 'Crucible' Small Cap Battery | t2 | 48.9% | 75.99M | 76.54M | 1.7 | 1.0× | 8 | 3 d | – | 0.00 | – | 48.9% | 48.9% | ok | Opportunity |
| Scourge Rage Rocket | t2 | 48.7% | 64.83 | 60.16 | 2,538,445.6 | 1.1× | 28 | 3 d | 67.00 | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Aurora S | t2 | 48.7% | 63.87k | 65.06k | 1,986.6 | 1.0× | 32 | 1 h | 98.00k | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Conflagration S | t2 | 48.7% | 55.25k | 62.27k | 6,374.6 | 0.9× | 84 | 1 h | 126k | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Small EM Shield Reinforcer I | everything | 53.1% | 43.54k | 49.95k | 1,082.6 | 0.9× | 75 | 0 h | 71.30k | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Glorified Unstable X-Large Ancillary Shield Booster Mutaplasmid | everything | 34.0% | 440M | 353M | 0.8 | 1.2× | 24 | 2 d | – | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Standard L | t2 | 68.8% | 85.00k | 47.65k | 1,596.7 | 1.8× | 11 | 0 h | – | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Capital Cap Battery I | t2 | 48.7% | 5.39M | 4.75M | 2.2 | 1.1× | 4 | 10 h | – | 0.00 | – | 48.7% | 48.7% | ok | Opportunity |
| Large Targeting System Subcontroller I | everything | 48.7% | 9.75M | 7.06M | 2.8 | 1.4× | 8 | 12 h | – | 0.00 | – | 48.6% | 48.6% | ok | Opportunity |
| Corporate Hangar Array | t2 | 48.3% | 7.52M | 7.47M | 7.0 | 1.0× | 16 | 3 d | 7.96M | 0.00 | – | 48.3% | 48.3% | ok | Opportunity |
| Standup Locust II | t2 | 48.2% | 18.27M | 18.19M | 1.6 | 1.0× | 6 | 2 d | – | 0.00 | – | 48.2% | 48.2% | ok | Opportunity |
| Medium Scoped Vorton Projector | t2 | 48.1% | 270M | 261M | 0.6 | 1.0× | 10 | 9 h | – | 0.00 | – | 48.1% | 48.1% | ok | Opportunity |
| Tracking Disruptor I | t2 | 48.1% | 70.95k | 71.80k | 108.8 | 1.0× | 24 | 1 h | 67.00k | 0.33 | – | 48.1% | 45.3% | ok | Opportunity |
| Structure Office Center | t2 | 48.0% | 64.68M | 52.95M | 1.8 | 1.2× | 5 | 4 d | – | 0.00 | – | 48.0% | 48.0% | ok | Opportunity |
| Scourge Rage Torpedo | t2 | 48.0% | 2.67k | 1.67k | 1,242,619.0 | 1.6× | 5 | 1 h | 2.00k | 0.01 | – | 48.0% | 48.0% | ok | Opportunity |
| Medium Ancillary Shield Booster | t2 | 48.0% | 406k | 400k | 387.7 | 1.0× | 55 | 1 h | 400k | 0.01 | – | 48.0% | 48.0% | ok | Opportunity |
| Superconducting Magnetometric Amplifier | t2 | 48.0% | 2.10M | 1.97M | 2.1 | 1.1× | 18 | 4 h | – | 0.00 | – | 48.0% | 48.0% | ok | Opportunity |
| Large Memetic Algorithm Bank I | everything | 48.1% | 1.93M | 580k | 1.4 | 3.3× | 4 | 12 h | – | 0.00 | – | 47.9% | 47.9% | ok | Opportunity |
| Polarized 200mm AutoCannon | t2 | 47.9% | 1.37M | 1.19M | 64.6 | 1.2× | 22 | 1 h | – | 0.00 | – | 47.9% | 47.9% | ok | Opportunity |
| 280mm Howitzer Artillery I | t2 | 47.9% | 53.71k | 45.96k | 687.7 | 1.2× | 20 | 1 h | 32.00k | 0.12 | – | 47.9% | 47.9% | ok | Opportunity |
| Medium Proton Smartbomb II | t2 | 47.9% | 989k | 787k | 11.1 | 1.3× | 11 | 4 h | – | 0.00 | – | 47.9% | 47.9% | ok | Opportunity |
| Variegated Asteroid Mining Crystal Type C II | t2 | 47.7% | 1.83M | 1.10M | 1.6 | 1.7× | 9 | 1 d | – | 0.00 | – | 47.7% | 47.7% | ok | Opportunity |
| Standup Co-Processor Array I | t2 | 47.7% | 15.00M | 9.18M | 1.4 | 1.6× | 6 | 1 d | – | 0.00 | – | 47.7% | 47.7% | ok | Opportunity |
| Nanowire Composites | t2 | 47.7% | 106k | 97.14k | 984.4 | 1.1× | 21 | 3 h | – | 0.00 | – | 47.7% | 47.7% | ok | Opportunity |
| Medium Hull Maintenance Bot II | t2 | 47.6% | 2.23M | 2.05M | 14.5 | 1.1× | 19 | 3 h | – | 0.00 | – | 47.6% | 47.6% | ok | Opportunity |
| Standup Gungnir II | t2 | 47.6% | 62.25M | 37.65M | 0.4 | 1.7× | 12 | 2 h | – | 0.00 | – | 47.6% | 47.6% | ok | Opportunity |
| Torpedo Launcher I | t2 | 47.5% | 150k | 124k | 170.2 | 1.2× | 7 | 5 h | – | 0.00 | – | 47.5% | 47.5% | ok | Opportunity |
| Small Pulse Laser Battery | t2 | 47.4% | 2.83M | 2.32M | 6.8 | 1.2× | 20 | 8 h | – | 0.00 | – | 47.4% | 47.4% | ok | Opportunity |
| Large Remote Capacitor Transmitter I | t2 | 47.4% | 500k | 314k | 31.6 | 1.6× | 9 | 5 d | 795k | 0.00 | – | 47.4% | 47.4% | ok | Opportunity |
| Standup Gram II | t2 | 47.4% | 13.35M | 18.05M | 6.0 | 0.7× | 9 | 4 d | – | 0.00 | – | 47.4% | 47.4% | ok | Opportunity |
| Auto Targeting System II | t2 | 47.4% | 814k | 879k | 124.8 | 0.9× | 60 | 0 h | 1.80M | 0.00 | – | 47.4% | 47.4% | ok | Opportunity |
| Capital Drone Durability Enhancer I | everything | 47.9% | 52.00M | 42.70M | 1.2 | 1.2× | 3 | 6 h | – | 0.00 | – | 47.0% | 47.0% | ok | Opportunity |
| Medium Energy Nosferatu I | t2 | 47.0% | 492k | 237k | 47.0 | 2.1× | 9 | 2 h | 300k | 0.96 | 866k | 47.0% | 16.2% | ok | Opportunity |
| Small Energy Locus Coordinator I | everything | 47.0% | 88.99k | 82.52k | 105.5 | 1.1× | 10 | 9 h | 100k | 0.00 | – | 47.0% | 47.0% | ok | Opportunity |
| Glorified Exigent Medium Drone Firepower Mutaplasmid | everything | 47.3% | 380M | 212M | 0.9 | 1.8× | 8 | 0 h | – | 0.00 | – | 47.0% | 47.0% | ok | Opportunity |
| Mid-grade Rapture Gamma | everything | 48.7% | 221M | 182M | 3.4 | 1.2× | 12 | 1 h | – | 0.00 | – | 46.8% | 46.8% | ok | Opportunity |
| Heat Dissipation Array | t2 | 46.7% | 8.00M | 7.93M | 11.9 | 1.0× | 7 | 7 h | – | 0.00 | – | 46.7% | 46.7% | ok | Opportunity |
| Barrage XL | t2 | 46.7% | 1.98k | 1.52k | 122,304.2 | 1.3× | 20 | 3 h | – | 0.00 | – | 46.7% | 46.7% | ok | Opportunity |
| Small Gravity Capacitor Upgrade I | everything | 46.7% | 52.90k | 41.50k | 1,050.8 | 1.3× | 42 | 2 h | 99.00k | 0.00 | 104k | 46.6% | 46.6% | ok | Opportunity |
| Medium Hull Repairer II | t2 | 46.6% | 1.87M | 1.81M | 8.8 | 1.0× | 16 | 4 h | – | 0.00 | – | 46.6% | 46.6% | ok | Opportunity |
| X-Large Ancillary Shield Booster | t2 | 46.6% | 3.51M | 3.75M | 393.8 | 0.9× | 61 | 12 h | 4.07M | 0.00 | – | 46.6% | 46.6% | ok | Opportunity |
| Shield Power Relay I | t2 | 46.5% | 38.10k | 44.75k | 87.3 | 0.9× | 27 | 7 h | 79.99k | 0.00 | – | 46.5% | 46.5% | ok | Opportunity |
| Standard XL | t2 | 46.5% | 816k | 804k | 17.3 | 1.0× | 11 | 13 h | – | 0.00 | – | 46.5% | 46.5% | ok | Opportunity |
| Veles Supratidal Entropic Disintegrator | t2 | 46.0% | 65.09M | 67.37M | 37.2 | 1.0× | 40 | 10 h | – | 0.00 | – | 46.4% | 46.4% | ok | Opportunity |
| Scourge Auto-Targeting Light Missile I | t2 | 46.4% | 19.99 | 18.67 | 2,075,840.2 | 1.1× | 34 | 4 h | 11.11 | 0.00 | – | 46.4% | 46.4% | ok | Opportunity |
| Light Hull Maintenance Bot I | t2 | 46.6% | 17.82k | 10.49k | 132.1 | 1.7× | 5 | 0 h | 15.00k | 0.24 | – | 46.2% | 46.2% | ok | Opportunity |
| Electronic Hardening Charge | t2 | 46.2% | 688.65 | 488.73 | 110,465.0 | 1.4× | 8 | 4 h | – | 0.00 | – | 46.2% | 46.2% | ok | Opportunity |
| Medium Particle Dispersion Projector I | everything | 46.2% | 270k | 284k | 62.6 | 0.9× | 6 | 11 h | – | 0.00 | – | 46.1% | 46.1% | ok | Opportunity |
| Superconducting Ladar Amplifier | t2 | 46.1% | 3.48M | 2.95M | 16.5 | 1.2× | 4 | 12 h | – | 0.00 | – | 46.1% | 46.1% | ok | Opportunity |
| Torpedo Battery | t2 | 46.1% | 5.77M | 4.92M | 4.0 | 1.2× | 7 | 4 d | – | 0.00 | – | 46.1% | 46.1% | ok | Opportunity |
| Compact Vorton Tuning System I | t2 | 46.0% | 53.20M | 45.90M | 0.4 | 1.2× | 7 | 6 h | – | 0.00 | – | 46.0% | 46.0% | ok | Opportunity |
| Uncommon Moon Mining Crystal Type B II | t2 | 46.0% | 1.44M | 1.03M | 68.2 | 1.4× | 16 | 5 h | – | 0.00 | – | 46.0% | 46.0% | ok | Opportunity |
| Genetic Structure Repairer | t2 | 45.9% | 6.60M | 5.69M | 76.5 | 1.2× | 7 | 1 d | – | 0.00 | – | 45.9% | 45.9% | ok | Opportunity |
| Standup Dragonfly II | t2 | 45.8% | 20.66M | 19.98M | 11.9 | 1.0× | 12 | 1 d | – | 0.00 | – | 45.8% | 45.8% | ok | Opportunity |
| Mjolnir Torpedo | t2 | 45.7% | 649.29 | 537.56 | 970,988.0 | 1.2× | 40 | 2 h | 698.40 | 0.00 | – | 45.7% | 45.7% | ok | Opportunity |
| Glorified Decayed Capital Energy Neutralizer Mutaplasmid | everything | 43.2% | 18.90M | 12.11M | 0.3 | 1.6× | 6 | 5 d | – | 0.00 | – | 45.7% | 45.7% | ok | Opportunity |
| Glorified Decayed Small Remote Armor Repairer Mutaplasmid | everything | 43.0% | 2.00M | 1.90M | 2.3 | 1.0× | 26 | 13 h | – | 0.00 | – | 45.6% | 45.6% | ok | Opportunity |
| Superconducting Radar Amplifier | t2 | 45.6% | 2.00M | 1.40M | 3.9 | 1.4× | 3 | 8 h | – | 0.00 | – | 45.6% | 45.6% | ok | Opportunity |
| Megacyte Prospecting Array 3 | t2 | 45.5% | 250M | 250M | 0.1 | 1.0× | 4 | 6 d | – | 0.00 | – | 45.5% | 45.5% | ok | Opportunity |
| Targeting Range Dampening Script | t2 | 45.4% | 17.30k | 11.05k | 2,166.3 | 1.6× | 7 | 3 h | 99.99k | 0.00 | – | 45.4% | 45.4% | ok | Opportunity |
| Enhanced Neurolink Protection Cell | t2 | 45.2% | 19.78B | 19.64B | 0.4 | 1.0× | 9 | 6 h | – | 0.00 | – | 45.2% | 45.2% | ok | Opportunity |
| Large Hull Repairer II | t2 | 45.1% | 3.45M | 3.19M | 2.9 | 1.1× | 11 | 1 d | – | 0.00 | – | 45.1% | 45.1% | ok | Opportunity |
| Glorified Decayed Medium Shield Booster Mutaplasmid | everything | 45.2% | 3.84M | 3.30M | 1.3 | 1.2× | 13 | 13 h | – | 0.00 | – | 45.1% | 45.1% | ok | Opportunity |
| Standup Termite II | t2 | 45.0% | 39.08M | 38.06M | 0.4 | 1.0× | 11 | 2 d | – | 0.00 | – | 45.0% | 45.0% | ok | Opportunity |
| Standup Signal Amplifier II | t2 | 44.9% | 42.50M | 32.82M | 1.0 | 1.3× | 15 | 16 h | – | 0.00 | – | 44.9% | 44.9% | ok | Opportunity |
| Missile Range Script | t2 | 44.8% | 17.09k | 14.84k | 2,228.3 | 1.2× | 34 | 1 h | 12.56k | 0.16 | – | 44.8% | 44.8% | ok | Opportunity |
| Standup Siren II | t2 | 44.7% | 32.27M | 32.37M | 7.0 | 1.0× | 30 | 5 h | – | 0.00 | – | 44.7% | 44.7% | ok | Opportunity |
| Mid-grade Hydra Epsilon | everything | 47.8% | 290M | 323M | 5.6 | 0.9× | 36 | 6 h | – | 0.00 | – | 44.7% | 44.7% | ok | Opportunity |
| Medium Armor Repairer I | t2 | 44.6% | 152k | 89.72k | 165.2 | 1.7× | 16 | 3 h | 153k | 0.00 | – | 44.6% | 44.6% | ok | Opportunity |
| Mining Survey Chipset I | t2 | 44.5% | 7.94k | 7.84k | 345.1 | 1.0× | 26 | 1 h | 5.00k | 0.68 | 9.99k | 44.5% | 14.7% | ok | Opportunity |
| Scan Resolution Dampening Script | t2 | 44.4% | 16.99k | 22.95k | 1,100.7 | 0.7× | 36 | 2 h | 99.98k | 0.00 | – | 44.5% | 44.5% | ok | Opportunity |
| Amarr Control Tower | t2 | 44.5% | 550M | 495M | 2.5 | 1.1× | 14 | 3 h | – | 0.00 | – | 44.5% | 44.5% | ok | Opportunity |
| Neurolink Protection Cell | t2 | 44.5% | 792M | 769M | 21.1 | 1.0× | 29 | 4 h | – | 0.00 | – | 44.5% | 44.5% | ok | Opportunity |
| Sensor Booster I | t2 | 44.4% | 38.87k | 32.36k | 462.3 | 1.2× | 9 | 3 h | 50.84k | 0.00 | – | 44.4% | 44.4% | ok | Opportunity |
| High-grade Hydra Gamma | everything | 49.1% | 460M | 454M | 4.6 | 1.0× | 31 | 6 h | – | 0.00 | – | 44.4% | 44.4% | ok | Opportunity |
| Standup Malleus II | t2 | 44.3% | 60.57M | 50.65M | 2.2 | 1.2× | 14 | 3 d | – | 0.00 | – | 44.3% | 44.3% | ok | Opportunity |
| Nova Heavy Assault Missile | t2 | 48.4% | 80.99 | 65.83 | 581,202.9 | 1.2× | 16 | 0 h | 74.44 | 7.99 | 74.44 | 44.2% | 44.2% | ok | Opportunity |
| Raitaru | t2 | 44.2% | 620M | 623M | 6.2 | 1.0× | 29 | 2 h | – | 0.00 | – | 44.2% | 44.2% | ok | Opportunity |
| 'Marshall' Magnetometric ECM | t2 | 44.2% | 9.00M | 7.16M | 3.2 | 1.3× | 11 | 13 h | – | 0.00 | – | 44.2% | 44.2% | ok | Opportunity |
| Large Beam Laser Battery | t2 | 45.8% | 13.94M | 12.31M | 1.6 | 1.1× | 5 | 11 h | 13.51M | 3.06 | 13.51M | 44.2% | 44.2% | ok | Opportunity |
| Medium Remote Armor Repairer I | t2 | 44.1% | 48.16k | 59.63k | 53.0 | 0.8× | 9 | 2 d | 65.00k | 0.00 | – | 44.1% | 44.1% | ok | Opportunity |
| Medium Secure Container | t2 | 44.1% | 49.99k | 47.79k | 26.0 | 1.0× | 9 | 2 d | 40.05k | 0.69 | 56.95k | 44.1% | 31.4% | ok | Opportunity |
| Dual 250mm Railgun II | t2 | 44.1% | 4.73M | 2.96M | 10.4 | 1.6× | 11 | 4 h | – | 0.00 | – | 44.1% | 44.1% | ok | Opportunity |
| Complex Asteroid Mining Crystal Type C II | t2 | 44.1% | 1.99M | 1.60M | 4.4 | 1.2× | 12 | 0 h | – | 0.00 | – | 44.1% | 44.1% | ok | Opportunity |
| Standup Stasis Webifier II | t2 | 44.0% | 56.50M | 50.40M | 4.2 | 1.1× | 3 | 2 h | – | 0.00 | – | 44.0% | 44.0% | ok | Opportunity |
| Capital Remote Shield Booster II | t2 | 43.9% | 175M | 124M | 2.4 | 1.4× | 24 | 0 h | – | 0.00 | – | 43.9% | 43.9% | ok | Opportunity |
| Tactical Capsuleer Recloner | t2 | 43.8% | 219M | – | 0.0 | – | 8 | 5 d | – | – | – | 43.8% | 43.8% | ok | Opportunity |
| Small Tracking Diagnostic Subroutines I | everything | 43.8% | 49.95k | 62.80k | 16.7 | 0.8× | 13 | 2 d | – | 0.00 | – | 43.8% | 43.8% | ok | Opportunity |
| Huge Secure Container | t2 | 43.7% | 193k | 200k | 48.5 | 1.0× | 55 | 7 h | 200k | 0.00 | 800k | 43.7% | 43.7% | ok | Opportunity |
| Salvager I | t2 | 43.6% | 77.62k | 63.51k | 1,636.7 | 1.2× | 50 | 1 h | 80.42k | 0.00 | 100k | 43.6% | 43.6% | ok | Opportunity |
| Glorified Decayed 100MN Afterburner Mutaplasmid | everything | 45.9% | 15.74M | 13.31M | 1.9 | 1.2× | 12 | 10 h | – | 0.00 | – | 43.6% | 43.6% | ok | Opportunity |
| Minmatar Control Tower Small | t2 | 43.6% | 126M | 115M | 5.3 | 1.1× | 14 | 3 h | – | 0.00 | – | 43.6% | 43.6% | ok | Opportunity |
| Minmatar Control Tower Medium | t2 | 43.5% | 270M | 229M | 1.3 | 1.2× | 3 | 13 h | – | 0.00 | – | 43.5% | 43.5% | ok | Opportunity |
| Medium Artillery Battery | t2 | 43.4% | 5.80M | 5.62M | 7.4 | 1.0× | 8 | 2 d | – | 0.00 | – | 43.4% | 43.4% | ok | Opportunity |
| Photon Scattering Array | t2 | 43.4% | 7.50M | 8.48M | 12.6 | 0.9× | 11 | 3 d | 7.00M | 0.08 | – | 43.4% | 43.4% | ok | Opportunity |
| Large Artillery Battery | t2 | 43.4% | 15.08M | 15.15M | 2.2 | 1.0× | 9 | 7 h | – | 0.00 | – | 43.4% | 43.4% | ok | Opportunity |
| CONCORD XL Cruise Missile Launcher | t2 | 43.3% | 547M | 443M | 1.0 | 1.2× | 7 | 17 h | – | 0.00 | – | 43.3% | 43.3% | ok | Opportunity |
| Ice Harvester II | t2 | 43.3% | 5.77M | 4.77M | 371.7 | 1.2× | 29 | 1 h | 5.00M | 0.27 | – | 43.3% | 40.7% | ok | Opportunity |
| Explosive Coating II | t2 | 43.3% | 195k | 180k | 67.1 | 1.1× | 24 | 22 h | 380k | 0.00 | – | 43.3% | 43.3% | ok | Opportunity |
| Glorified Decayed Medium Remote Armor Repairer Mutaplasmid | everything | 44.2% | 8.34M | 4.67M | 1.6 | 1.8× | 26 | 7 h | – | 0.00 | – | 43.3% | 43.3% | ok | Opportunity |
| Nova Fury Light Missile | t2 | 43.2% | 98.72 | 82.58 | 1,399,540.9 | 1.2× | 34 | 1 h | 125.00 | 0.00 | – | 43.2% | 43.2% | ok | Opportunity |
| Optimized Nano-Engines | t2 | 43.2% | 1.22M | 965k | 102.3 | 1.3× | 21 | 9 h | – | 0.00 | – | 43.2% | 43.2% | ok | Opportunity |
| Large EMP Smartbomb II | t2 | 43.2% | 2.70M | 2.90M | 461.7 | 0.9× | 67 | 0 h | – | 0.00 | – | 43.2% | 43.2% | ok | Opportunity |
| Scan Acquisition Array II | t2 | 43.1% | 921k | 913k | 106.9 | 1.0× | 30 | 1 d | 1.20M | 0.00 | – | 43.2% | 43.2% | ok | Opportunity |
| Medium 'Ditch' Energy Neutralizer | t2 | 43.2% | 72.45M | 61.01M | 4.2 | 1.2× | 4 | 2 h | – | 0.00 | – | 43.2% | 43.2% | ok | Opportunity |
| Light Electron Blaster I | t2 | 43.2% | 18.89k | 17.67k | 113.5 | 1.1× | 17 | 4 h | 39.97k | 0.00 | 39.98k | 43.2% | 43.2% | ok | Opportunity |
| Mjolnir Rage Rocket | t2 | 43.1% | 58.09 | 68.72 | 843,557.0 | 0.8× | 65 | 1 h | 125.00 | 0.00 | – | 43.1% | 43.1% | ok | Opportunity |
| Small EMP Smartbomb II | t2 | 43.0% | 449k | 431k | 43.6 | 1.0× | 14 | 7 h | – | 0.00 | – | 43.0% | 43.0% | ok | Opportunity |
| Standup Gungnir I | t2 | 42.9% | 38.47M | 35.69M | 1.0 | 1.1× | 12 | 10 h | – | 0.00 | – | 42.9% | 42.9% | ok | Opportunity |
| 'Augmented' Mining Drone | t2 | 42.9% | 12.96M | 12.70M | 196.1 | 1.0× | 20 | 3 h | 13.00M | 0.00 | – | 42.9% | 42.9% | ok | Opportunity |
| Medium Standard Container | t2 | 42.9% | 19.78k | 19.25k | 148.1 | 1.0× | 12 | 7 h | 29.99k | 0.00 | 93.78k | 42.9% | 42.9% | ok | Opportunity |
| Scourge Rage Heavy Assault Missile | t2 | 42.9% | 98.81 | 82.20 | 6,321,048.8 | 1.2× | 22 | 1 h | 82.50 | 0.77 | – | 42.9% | 41.7% | ok | Opportunity |
| Capital F-S9 Regolith Compact Shield Extender | t2 | 42.9% | 67.38M | 52.23M | 9.7 | 1.3× | 9 | 3 h | – | 0.00 | – | 42.9% | 42.9% | ok | Opportunity |
| Heavy J5 Enduring Warp Disruptor | t2 | 42.7% | 70.74M | 63.84M | 0.6 | 1.1× | 20 | 8 h | – | 0.00 | – | 42.7% | 42.7% | ok | Opportunity |
| Expedition Command Burst II | t2 | 42.7% | 2.28M | 2.38M | 13.2 | 1.0× | 11 | 5 h | – | 0.00 | – | 42.7% | 42.7% | ok | Opportunity |
| Gallente Control Tower Small | t2 | 42.6% | 123M | 108M | 3.9 | 1.1× | 12 | 3 h | – | 0.00 | – | 42.6% | 42.6% | ok | Opportunity |
| 25000mm Rolled Tungsten Compact Plates | t2 | 42.6% | 90.39M | 73.81M | 31.4 | 1.2× | 43 | 1 h | 99.00M | 0.00 | – | 42.6% | 42.6% | ok | Opportunity |
| Aurora M | t2 | 42.5% | 174k | 195k | 1,440.0 | 0.9× | 38 | 3 h | 230k | 0.00 | – | 42.5% | 42.5% | ok | Opportunity |
| 'Augmented' Ogre | t2 | 42.5% | 23.40M | 20.39M | 75.1 | 1.1× | 10 | 0 h | 30.00M | 0.00 | – | 42.5% | 42.5% | ok | Opportunity |
| Skirmish Command Burst I | t2 | 42.5% | 674k | 512k | 104.5 | 1.3× | 8 | 3 h | – | 0.00 | – | 42.5% | 42.5% | ok | Opportunity |
| Radio M | t2 | 42.4% | 40.32k | 19.45k | 690.6 | 2.1× | 8 | 4 h | – | 0.00 | – | 42.4% | 42.4% | ok | Opportunity |
| Medium Graviton Smartbomb II | t2 | 42.4% | 1.10M | 1.05M | 8.4 | 1.1× | 5 | 4 h | – | 0.00 | – | 42.4% | 42.4% | ok | Opportunity |
| Exploration Detector 3 | t2 | 42.4% | 250M | 303M | 0.3 | 0.8× | 4 | 4 d | – | 0.00 | – | 42.4% | 42.4% | ok | Opportunity |
| Scourge Rage XL Torpedo | t2 | 42.3% | 8.12k | 7.95k | 15,327.4 | 1.0× | 17 | 9 h | – | 0.00 | – | 42.3% | 42.3% | ok | Opportunity |
| Scan Pinpointing Array II | t2 | 42.3% | 909k | 905k | 144.9 | 1.0× | 28 | 0 h | 2.50M | 0.00 | – | 42.3% | 42.3% | ok | Opportunity |
| Mobile Medium Warp Disruptor II | t2 | 42.2% | 13.44M | 10.63M | 23.7 | 1.3× | 17 | 1 h | – | 0.00 | – | 42.3% | 42.3% | ok | Opportunity |
| Tracking Enhancer I | t2 | 42.2% | 50.75k | 43.71k | 92.3 | 1.2× | 4 | 2 h | 59.99k | 0.00 | – | 42.2% | 42.2% | ok | Opportunity |
| Aurora XL | t2 | 42.2% | 2.42M | 2.37M | 21.5 | 1.0× | 21 | 1 h | – | 0.00 | – | 42.2% | 42.2% | ok | Opportunity |
| Standup Target Painter II | t2 | 42.2% | 83.96M | 76.73M | 5.1 | 1.1× | 14 | 3 h | – | 0.00 | – | 42.2% | 42.2% | ok | Opportunity |
| Hornet EC-300 | t2 | 41.9% | 9.79k | 11.01k | 14,380.3 | 0.9× | 44 | 6 h | 15.00k | 0.00 | – | 42.0% | 42.0% | ok | Opportunity |
| Inertial Stabilizers II | t2 | 42.0% | 331k | 324k | 5,226.9 | 1.0× | 50 | 0 h | 350k | 0.00 | – | 41.9% | 41.9% | ok | Opportunity |
| Cruise Missile Battery | t2 | 41.8% | 2.61M | 2.52M | 7.1 | 1.0× | 14 | 3 d | 2.48M | 0.56 | 3.00M | 41.8% | 38.9% | ok | Opportunity |
| Kinetic Armor Hardener I | t2 | 41.8% | 293k | 187k | 48.7 | 1.6× | 5 | 5 h | – | 0.00 | – | 41.8% | 41.8% | ok | Opportunity |
| Capital Ion Thruster | t2 | 41.8% | 689k | 623k | 109.5 | 1.1× | 7 | 3 d | – | 0.00 | – | 41.8% | 41.8% | ok | Opportunity |
| Locust II | t2 | 41.7% | 10.94M | 12.07M | 3.8 | 0.9× | 34 | 12 h | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| Medium Emission Scope Sharpener I | everything | 42.0% | 444k | 340k | 3.6 | 1.3× | 13 | 19 h | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| Large Core Defense Charge Economizer I | everything | 41.9% | 885k | 516k | 5.2 | 1.7× | 11 | 1 d | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| Standup Variable Spectrum ECM II | t2 | 41.7% | 101M | 102M | 3.3 | 1.0× | 14 | 3 h | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| Heavy 'Vrykolakas' Energy Nosferatu | t2 | 41.7% | 29.73M | 27.61M | 3.4 | 1.1× | 13 | 5 d | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| 'Bastion' 400mm Steel Plates | t2 | 41.7% | 67.44M | 42.63M | 5.8 | 1.6× | 16 | 1 d | – | 0.00 | – | 41.7% | 41.7% | ok | Opportunity |
| Ballistic Deflection Array | t2 | 41.6% | 8.00M | 8.18M | 10.9 | 1.0× | 13 | 3 d | 7.50M | 0.09 | – | 41.6% | 41.6% | ok | Opportunity |
| Modulated Strip Miner II | t2 | 41.5% | 5.06M | 4.95M | 767.6 | 1.0× | 25 | 2 h | 5.08M | 0.00 | – | 41.5% | 41.5% | ok | Opportunity |
| Overdrive Injector System II | t2 | 41.5% | 429k | 434k | 1,046.8 | 1.0× | 40 | 0 h | 450k | 0.00 | – | 41.5% | 41.5% | ok | Opportunity |
| Tenebrex Cyno Jammer | t2 | 41.4% | 1.70B | 232M | 0.0 | 7.3× | 10 | 1 h | – | 0.00 | – | 41.4% | 41.4% | ok | Opportunity |
| Modulated Deep Core Strip Miner II | t2 | 41.3% | 5.04M | 4.33M | 146.5 | 1.2× | 26 | 0 h | 4.37M | 0.01 | – | 41.3% | 41.3% | ok | Opportunity |
| Major Threat Detection Array 1 | t2 | 41.2% | 97.60M | 78.19M | 1.3 | 1.2× | 5 | 16 h | – | 0.00 | – | 41.2% | 41.2% | ok | Opportunity |
| Dual 425mm AutoCannon II | t2 | 41.2% | 4.27M | 2.49M | 66.4 | 1.7× | 13 | 2 h | – | 0.00 | – | 41.2% | 41.2% | ok | Opportunity |
| Mantis II | t2 | 41.1% | 31.83M | 29.52M | 53.6 | 1.1× | 56 | 2 h | 34.69M | 0.00 | 37.75M | 41.1% | 41.1% | ok | Opportunity |
| Ubiquitous Moon Mining Crystal Type A II | t2 | 41.1% | 833k | 732k | 465.6 | 1.1× | 33 | 1 d | 1.00M | 0.00 | – | 41.1% | 41.1% | ok | Opportunity |
| Gallente Control Tower Medium | t2 | 41.1% | 258M | 260M | 0.5 | 1.0× | 9 | 3 h | – | 0.00 | – | 41.1% | 41.1% | ok | Opportunity |
| Standup Malleus I | t2 | 41.0% | 37.12M | 36.01M | 0.8 | 1.0× | 7 | 4 h | – | 0.00 | – | 41.0% | 41.0% | ok | Opportunity |
| Tracking Speed Disruption Script | t2 | 41.0% | 15.90k | 17.78k | 1,520.4 | 0.9× | 37 | 1 h | 99.98k | 0.00 | – | 41.0% | 41.0% | ok | Opportunity |
| Large Plasma Smartbomb II | t2 | 41.0% | 2.28M | 3.38M | 82.9 | 0.7× | 30 | 5 h | – | 0.00 | – | 41.0% | 41.0% | ok | Opportunity |
| Medium 'Strigoi' Energy Nosferatu | t2 | 41.0% | 62.08M | 52.17M | 1.3 | 1.2× | 9 | 6 h | – | 0.00 | – | 41.0% | 41.0% | ok | Opportunity |
| Polarized Heavy Assault Missile Launcher | t2 | 40.9% | 2.59M | 2.59M | 83.6 | 1.0× | 56 | 1 d | – | 0.00 | – | 40.9% | 40.9% | ok | Opportunity |
| Medium Blaster Battery | t2 | 40.9% | 5.40M | 4.76M | 1.7 | 1.1× | 7 | 11 h | – | 0.00 | – | 40.9% | 40.9% | ok | Opportunity |
| Nova Rocket | t2 | 40.5% | 6.56 | 8.11 | 566,018.8 | 0.8× | 28 | 7 h | 7.60 | 0.00 | 9.82 | 40.6% | 40.6% | ok | Opportunity |
| Standup Satyr II | t2 | 40.6% | 15.09M | 13.74M | 1.6 | 1.1× | 11 | 3 d | – | 0.00 | – | 40.6% | 40.6% | ok | Opportunity |
| XL Cruise Missile Launcher II | t2 | 40.6% | 244M | 211M | 9.4 | 1.2× | 12 | 2 h | – | 0.00 | – | 40.6% | 40.6% | ok | Opportunity |
| Information Command Burst I | t2 | 40.5% | 649k | 377k | 59.0 | 1.7× | 7 | 1 h | – | 0.00 | – | 40.5% | 40.5% | ok | Opportunity |
| Gleam XL | t2 | 40.4% | 2.65M | 2.51M | 25.6 | 1.1× | 16 | 2 d | 2.90M | 0.00 | 2.90M | 40.4% | 40.4% | ok | Opportunity |
| Capital Flex Shield Hardener II | t2 | 40.3% | 98.78M | 79.22M | 3.4 | 1.2× | 9 | 2 h | – | 0.00 | – | 40.3% | 40.3% | ok | Opportunity |
| Xray XL | t2 | 40.3% | 1.48M | 840k | 18.9 | 1.8× | 16 | 1 d | – | 0.00 | – | 40.3% | 40.3% | ok | Opportunity |
| Light Neutron Blaster I | t2 | 40.3% | 42.94k | 33.69k | 1,205.7 | 1.3× | 15 | 1 h | 43.42k | 0.00 | – | 40.3% | 40.3% | ok | Opportunity |
| Metallofullerene Plating | t2 | 40.3% | 158k | 141k | 814.0 | 1.1× | 17 | 3 h | – | 0.00 | – | 40.3% | 40.3% | ok | Opportunity |
| Medium Energy Metastasis Adjuster I | everything | 40.2% | 442k | 417k | 7.3 | 1.1× | 9 | 1 d | – | 0.00 | – | 40.2% | 40.2% | ok | Opportunity |
| Capital Ladar Sensor Cluster | t2 | 40.1% | 504k | 416k | 45.0 | 1.2× | 7 | 1 h | – | 0.00 | – | 40.1% | 40.1% | ok | Opportunity |
| Standup Satyr I | t2 | 40.0% | 10.01M | 8.07M | 5.0 | 1.2× | 9 | 1 d | – | 0.00 | – | 40.0% | 40.0% | ok | Opportunity |
| Mobile Observatory | t2 | 40.0% | 60.44M | 58.34M | 37.6 | 1.0× | 13 | 2 h | 61.00M | 0.00 | – | 40.0% | 40.0% | ok | Opportunity |
| Vigil | t2 | 39.9% | 593k | 647k | 44.1 | 0.9× | 35 | 7 h | 582k | 0.02 | 999k | 39.9% | 39.9% | ok | Opportunity |
| Exceptional Moon Mining Crystal Type B II | t2 | 39.9% | 1.20M | 707k | 42.4 | 1.7× | 6 | 5 h | 1.21M | 0.00 | – | 39.9% | 39.9% | ok | Opportunity |
| Light Shield Maintenance Bot II | t2 | 39.9% | 576k | 497k | 147.6 | 1.2× | 17 | 10 h | 585k | 0.00 | – | 39.9% | 39.9% | ok | Opportunity |
| Sovereignty Hub | t2 | 39.9% | 608M | 662M | 5.3 | 0.9× | 20 | 3 h | – | 0.00 | – | 39.9% | 39.9% | ok | Opportunity |
| Small Shield Booster II | t2 | 39.9% | 281k | 301k | 215.5 | 0.9× | 63 | 0 h | 356k | 0.00 | – | 39.9% | 39.9% | ok | Opportunity |
| Capital Cap Battery II | t2 | 39.8% | 18.08M | 17.41M | 29.2 | 1.0× | 19 | 3 h | – | 0.00 | – | 39.8% | 39.8% | ok | Opportunity |
| Large Energy Discharge Elutriation I | everything | 39.8% | 992k | 686k | 2.3 | 1.4× | 11 | 4 d | 3.33M | 0.00 | 3.33M | 39.8% | 39.8% | ok | Opportunity |
| Capital Warhead Rigor Catalyst I | everything | 41.1% | 43.63M | 42.99M | 3.9 | 1.0× | 15 | 12 h | – | 0.00 | – | 39.7% | 39.7% | ok | Opportunity |
| Null XL | t2 | 39.7% | 2.62k | 2.64k | 80,686.1 | 1.0× | 16 | 6 h | – | 0.00 | – | 39.7% | 39.7% | ok | Opportunity |
| Large Polycarbon Engine Housing I | everything | 46.9% | 2.03M | 1.80M | 30.3 | 1.1× | 32 | 1 h | – | 0.00 | – | 39.6% | 39.6% | ok | Opportunity |
| Warrior SW-300 | t2 | 39.6% | 12.47k | 10.92k | 506.7 | 1.1× | 9 | 12 h | – | 0.00 | – | 39.6% | 39.6% | ok | Opportunity |
| Overdrive Injector System I | t2 | 39.6% | 88.78k | 52.80k | 320.4 | 1.7× | 8 | 3 h | 57.50k | 0.18 | – | 39.6% | 39.6% | ok | Opportunity |
| Standup Locust I | t2 | 39.6% | 9.92M | 8.57M | 2.5 | 1.2× | 14 | 1 h | 11.00M | 0.00 | 11.00M | 39.6% | 39.6% | ok | Opportunity |
| Large Graviton Smartbomb II | t2 | 39.5% | 2.18M | 1.94M | 208.6 | 1.1× | 17 | 1 h | – | 0.00 | – | 39.5% | 39.5% | ok | Opportunity |
| Azbel | t2 | 39.4% | 4.28B | 4.02B | 1.8 | 1.1× | 8 | 5 h | 4.76B | 0.00 | – | 39.4% | 39.4% | ok | Opportunity |
| 50MN Microwarpdrive II | t2 | 39.4% | 4.65M | 4.33M | 390.1 | 1.1× | 22 | 4 h | 5.10M | 0.00 | – | 39.4% | 39.4% | ok | Opportunity |
| Medium Gravity Capacitor Upgrade I | everything | 39.6% | 237k | 235k | 12.4 | 1.0× | 20 | 11 h | 2.40M | 0.00 | 2.40M | 39.3% | 39.3% | ok | Opportunity |
| Medium EMP Smartbomb II | t2 | 39.3% | 1.06M | 1.00M | 46.6 | 1.1× | 5 | 4 h | – | 0.00 | – | 39.3% | 39.3% | ok | Opportunity |
| Small Remote Shield Booster II | t2 | 39.3% | 324k | 299k | 70.8 | 1.1× | 45 | 5 h | 450k | 0.00 | – | 39.3% | 39.3% | ok | Opportunity |
| Vespa EC-600 | t2 | 39.3% | 49.01k | 51.83k | 1,861.8 | 0.9× | 47 | 6 h | 183k | 0.00 | – | 39.3% | 39.3% | ok | Opportunity |
| Capital Kinetic Armor Reinforcer I | everything | 41.2% | 67.54M | 70.90M | 0.4 | 1.0× | 4 | 10 h | – | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| Medium Projectile Collision Accelerator I | everything | 41.1% | 479k | 562k | 25.9 | 0.9× | 26 | 11 h | 750k | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| Medium AutoCannon Battery | t2 | 39.2% | 5.26M | 4.95M | 7.5 | 1.1× | 12 | 11 h | – | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| 'Augmented' Valkyrie | t2 | 39.2% | 12.48M | 11.85M | 89.3 | 1.1× | 6 | 13 h | – | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| Caldari Control Tower Small | t2 | 39.2% | 116M | 115M | 11.8 | 1.0× | 21 | 2 h | – | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| Standup Cap Battery I | t2 | 39.2% | 38.55M | 34.62M | 2.6 | 1.1× | 7 | 10 h | – | 0.00 | – | 39.2% | 39.2% | ok | Opportunity |
| 100MN Analog Booster Afterburner | t2 | 39.0% | 134M | 97.59M | 8.0 | 1.4× | 13 | 9 h | – | 0.00 | – | 39.1% | 39.1% | ok | Opportunity |
| Medium Signal Focusing Kit I | everything | 39.2% | 955k | 919k | 26.3 | 1.0× | 12 | 8 h | – | 0.00 | – | 39.0% | 39.0% | ok | Opportunity |
| Glorified Decayed Heavy Energy Neutralizer Mutaplasmid | everything | 45.1% | 4.88M | 5.56M | 1.4 | 0.9× | 15 | 2 h | – | 0.00 | – | 39.0% | 39.0% | ok | Opportunity |
| Standard S | t2 | 38.9% | 3.72k | 4.41k | 1,428.0 | 0.8× | 51 | 2 h | 4.00k | 0.00 | – | 38.9% | 38.9% | ok | Opportunity |
| Rocket Launcher II | t2 | 38.8% | 323k | 306k | 2,284.0 | 1.1× | 58 | 5 h | 315k | 0.02 | – | 38.9% | 38.9% | ok | Opportunity |
| 10000MN Y-S8 Compact Afterburner | t2 | 38.8% | 71.70M | 73.55M | 2.3 | 1.0× | 16 | 3 h | – | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Ametat I | t2 | 38.8% | 24.92M | 15.20M | 6.8 | 1.6× | 12 | 4 h | – | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Conflagration M | t2 | 38.8% | 134k | 137k | 1,880.1 | 1.0× | 37 | 1 h | 300k | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Aurora L | t2 | 38.8% | 374k | 328k | 1,178.3 | 1.1× | 33 | 3 h | 385k | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Nova Rage Heavy Assault Missile | t2 | 38.8% | 90.95 | 75.23 | 1,705,845.7 | 1.2× | 23 | 1 h | 95.00 | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Mobile Micro Jump Unit | t2 | 38.8% | 3.41M | 3.62M | 29.2 | 0.9× | 19 | 3 h | – | 0.00 | – | 38.8% | 38.8% | ok | Opportunity |
| Amarr Control Tower Small | t2 | 38.7% | 115M | 111M | 9.9 | 1.0× | 14 | 3 h | – | 0.00 | – | 38.7% | 38.7% | ok | Opportunity |
| 425mm 'Popper' Railgun | t2 | 38.7% | 9.26M | 6.03M | 1.3 | 1.5× | 10 | 5 d | – | 0.00 | – | 38.7% | 38.7% | ok | Opportunity |
| Amarr Control Tower Medium | t2 | 38.6% | 246M | 246M | 1.4 | 1.0× | 19 | 6 h | – | 0.00 | – | 38.6% | 38.6% | ok | Opportunity |
| Medium Explosive Shield Reinforcer I | everything | 40.1% | 194k | 140k | 223.3 | 1.4× | 34 | 9 h | 84.20M | 0.00 | – | 38.6% | 38.6% | ok | Opportunity |
| Cargo Scanner II | t2 | 38.6% | 621k | 643k | 335.9 | 1.0× | 65 | 2 h | 900k | 0.00 | – | 38.6% | 38.6% | ok | Opportunity |
| Light Ion Blaster I | t2 | 43.7% | 33.00k | 34.59k | 249.8 | 1.0× | 11 | 4 h | 30.00k | 33.49 | 30.00k | 38.6% | 38.6% | ok | Opportunity |
| Capital I-a Enduring Armor Repairer | t2 | 38.5% | 117M | 88.77M | 16.7 | 1.3× | 13 | 2 h | – | 0.00 | – | 38.5% | 38.5% | ok | Opportunity |
| Nova Javelin XL Torpedo | t2 | 38.5% | 9.96k | 9.91k | 7,512.0 | 1.0× | 17 | 2 d | – | 0.00 | – | 38.5% | 38.5% | ok | Opportunity |
| Medium Energy Locus Coordinator I | everything | 38.5% | 429k | 390k | 54.4 | 1.1× | 6 | 9 h | 83.10M | 0.00 | – | 38.5% | 38.5% | ok | Opportunity |
| Glorified Decayed 50MN Microwarpdrive Mutaplasmid | everything | 38.4% | 16.66M | 13.92M | 1.1 | 1.2× | 14 | 6 d | – | 0.00 | – | 38.4% | 38.4% | ok | Opportunity |
| Glorified Gravid Heat Sink Mutaplasmid | everything | 33.5% | 41.36M | 38.72M | 4.3 | 1.1× | 22 | 8 h | – | 0.00 | – | 38.4% | 38.4% | ok | Opportunity |
| 'Augmented' Vespa | t2 | 38.4% | 14.17M | 13.69M | 191.1 | 1.0× | 28 | 6 d | 15.96M | 0.00 | – | 38.4% | 38.4% | ok | Opportunity |
| Neurolink Enhancer Reservoir | t2 | 38.3% | 88.63M | 92.25M | 10.8 | 1.0× | 7 | 0 h | – | 0.00 | – | 38.3% | 38.3% | ok | Opportunity |
| Uranium Charge XL | t2 | 38.3% | 2.42k | – | 0.0 | – | 14 | 2 d | – | – | – | 38.3% | 38.3% | ok | Opportunity |
| Quad Mega Pulse Laser II | t2 | 38.3% | 278M | 205M | 14.0 | 1.4× | 7 | 12 h | – | 0.00 | – | 38.3% | 38.3% | ok | Opportunity |
| Dual Heavy Pulse Laser I | t2 | 38.2% | 594k | 292k | 13.0 | 2.0× | 3 | 11 h | 575k | 0.08 | – | 38.2% | 38.2% | ok | Opportunity |
| Signal-25 'Needlejack' Filament | everything | 39.1% | 6.99M | 6.85M | 128.4 | 1.0× | 50 | 7 h | 10.90M | 0.00 | – | 38.2% | 38.2% | ok | Opportunity |
| Caldari Control Tower | t2 | 38.1% | 488M | 478M | 2.3 | 1.0× | 15 | 1 d | – | 0.00 | – | 38.1% | 38.1% | ok | Opportunity |
| Glorified Decayed Stasis Webifier Mutaplasmid | everything | 33.5% | 4.00M | 3.92M | 5.0 | 1.0× | 10 | 7 h | – | 0.00 | – | 38.1% | 38.1% | ok | Opportunity |
| 400mm Steel Plates II | t2 | 38.0% | 855k | 853k | 157.7 | 1.0× | 23 | 1 h | 1.50M | 0.00 | – | 38.0% | 38.0% | ok | Opportunity |
| Barrage S | t2 | 38.0% | 48.09 | 47.63 | 1,621,306.2 | 1.0× | 16 | 4 h | 55.00 | 0.00 | – | 38.0% | 38.0% | ok | Opportunity |
| Iron Charge M | t2 | 38.0% | 24.89 | 25.91 | 353,646.6 | 1.0× | 26 | 1 h | 26.44 | 0.00 | 26.44 | 38.0% | 38.0% | ok | Opportunity |
| Major Threat Detection Array 2 | t2 | 38.0% | 300M | 313M | 0.7 | 1.0× | 7 | 3 d | – | 0.00 | – | 38.0% | 38.0% | ok | Opportunity |
| Standup Templar II | t2 | 38.0% | 21.11M | 13.10M | 22.6 | 1.6× | 13 | 3 h | – | 0.00 | – | 38.0% | 38.0% | ok | Opportunity |
| Scourge Precision XL Cruise Missile | t2 | 38.0% | 5.43k | 5.60k | 1,935.0 | 1.0× | 22 | 1 d | – | 0.00 | – | 38.0% | 38.0% | ok | Opportunity |
| Iron Charge S | t2 | 37.9% | 6.94 | 5.69 | 1,379,181.3 | 1.2× | 15 | 0 h | 5.98 | 0.79 | 9.00 | 37.9% | 28.7% | ok | Opportunity |
| Capital Core Defense Field Purger I | everything | 47.4% | 44.99M | 55.76M | 0.1 | 0.8× | 7 | 16 h | – | 0.00 | – | 37.9% | 37.9% | ok | Opportunity |
| Gas Cloud Harvester II | t2 | 37.8% | 4.95M | 4.96M | 225.2 | 1.0× | 35 | 3 h | 6.00M | 0.00 | – | 37.8% | 37.8% | ok | Opportunity |
| Nova Auto-Targeting Light Missile I | t2 | 37.7% | 13.22 | 12.27 | 202,719.0 | 1.1× | 27 | 18 h | 12.00 | 0.34 | 16.00 | 37.7% | 31.9% | ok | Opportunity |
| Scout Scoped Dual 1000mm Railgun | t2 | 37.7% | 80.00M | 94.97M | 0.1 | 0.8× | 5 | 7 d | – | 0.00 | – | 37.7% | 37.7% | ok | Opportunity |
| Ship Scanner II | t2 | 37.7% | 667k | 653k | 82.3 | 1.0× | 63 | 2 h | 1.30M | 0.00 | – | 37.7% | 37.7% | ok | Opportunity |
| Synth Exile Booster | everything | 37.8% | 2.03M | 2.04M | 344.9 | 1.0× | 5 | 10 h | – | 0.00 | – | 37.6% | 37.6% | ok | Opportunity |
| 'Augmented' Hammerhead | t2 | 37.6% | 11.88M | 11.62M | 152.5 | 1.0× | 20 | 0 h | 20.00M | 0.00 | – | 37.6% | 37.6% | ok | Opportunity |
| Armor Command Burst I | t2 | 37.5% | 616k | 555k | 86.4 | 1.1× | 19 | 4 h | 900k | 0.00 | – | 37.5% | 37.5% | ok | Opportunity |
| Multifrequency XL | t2 | 37.5% | 2.00M | 1.58M | 50.5 | 1.3× | 8 | 7 h | – | 0.00 | – | 37.5% | 37.5% | ok | Opportunity |
| Rare Moon Mining Crystal Type C II | t2 | 37.5% | 1.79M | 1.03M | 2.0 | 1.7× | 4 | 3 d | – | 0.00 | – | 37.5% | 37.5% | ok | Opportunity |
| Heavy Shield Maintenance Bot II | t2 | 37.3% | 2.37M | 2.17M | 77.6 | 1.1× | 16 | 4 h | 2.10M | 0.06 | – | 37.3% | 37.3% | ok | Opportunity |
| Personal Hangar Array | t2 | 37.3% | 16.94M | 16.67M | 2.0 | 1.0× | 16 | 20 h | – | 0.00 | – | 37.3% | 37.3% | ok | Opportunity |
| Standup ECM Jammer Burst Projector | t2 | 37.3% | 142M | 149M | 1.2 | 1.0× | 9 | 7 h | – | 0.00 | – | 37.3% | 37.3% | ok | Opportunity |
| Mjolnir Auto-Targeting Heavy Missile I | t2 | 37.3% | 110.90 | 98.08 | 905,084.4 | 1.1× | 9 | 3 h | 98.50 | 0.03 | – | 37.3% | 37.3% | ok | Opportunity |
| Prototype 'Pluto' Ice Harvesting Drone | t2 | 37.2% | 300M | 302M | 2.2 | 1.0× | 7 | 2 d | – | 0.00 | – | 37.2% | 37.2% | ok | Opportunity |
| Gleam S | t2 | 37.2% | 51.16k | 53.98k | 1,477.5 | 0.9× | 22 | 0 h | 69.00k | 0.00 | – | 37.2% | 37.2% | ok | Opportunity |
| Depleted Uranium M | t2 | 39.3% | 70.00 | 62.60 | 311,691.1 | 1.1× | 7 | 6 d | 54.00 | 2.28 | 67.44 | 37.2% | 37.2% | ok | Opportunity |
| Capital Processor Overclocking Unit I | everything | 37.2% | 7.90M | 8.41M | 0.9 | 0.9× | 7 | 2 d | – | 0.00 | – | 37.2% | 37.2% | ok | Opportunity |
| Standup Cap Battery II | t2 | 37.1% | 140M | 105M | 1.2 | 1.3× | 8 | 3 h | – | 0.00 | – | 37.1% | 37.1% | ok | Opportunity |
| Phase Inversion Battery | t2 | 37.1% | 5.99M | 5.26M | 8.1 | 1.1× | 10 | 12 h | 6.00M | 0.00 | – | 37.1% | 37.1% | ok | Opportunity |
| Small Warhead Rigor Catalyst I | everything | 38.5% | 304k | 305k | 47.3 | 1.0× | 19 | 8 h | 325k | 0.00 | – | 37.1% | 37.1% | ok | Opportunity |
| 'Augmented' Berserker | t2 | 37.1% | 20.97M | 20.51M | 32.2 | 1.0× | 7 | 7 h | 35.99M | 0.00 | – | 37.1% | 37.1% | ok | Opportunity |
| Mjolnir XL Torpedo | t2 | 37.0% | 5.70k | 5.28k | 8,609.3 | 1.1× | 19 | 3 h | – | 0.00 | – | 37.0% | 37.0% | ok | Opportunity |
| Mjolnir Precision XL Cruise Missile | t2 | 37.0% | 5.20k | 3.63k | 5,870.1 | 1.4× | 10 | 11 h | – | 0.00 | – | 37.0% | 37.0% | ok | Opportunity |
| Inferno Rocket | t2 | 43.3% | 9.99 | 8.16 | 615,289.0 | 1.2× | 15 | 1 d | 8.00 | 6.20 | 8.90 | 36.9% | 36.9% | ok | Opportunity |
| Avalanche | t2 | 36.8% | 1.98B | 1.45B | 5.9 | 1.4× | 11 | 6 h | – | 0.00 | – | 36.8% | 36.8% | ok | Opportunity |
| Mid-grade Savior Beta | everything | 40.5% | 156M | 144M | 1.3 | 1.1× | 7 | 9 h | – | 0.00 | – | 36.8% | 36.8% | ok | Opportunity |
| Small Core Defense Charge Economizer I | everything | 36.7% | 33.35k | 20.94k | 37.5 | 1.6× | 5 | 1 d | 13.10k | 0.19 | 900k | 36.7% | 36.7% | ok | Opportunity |
| Nanofiber Internal Structure II | t2 | 36.7% | 237k | 240k | 3,833.6 | 1.0× | 129 | 2 h | 255k | 0.00 | – | 36.7% | 36.7% | ok | Opportunity |
| Warp Disruptor I | t2 | 36.7% | 114k | 71.06k | 398.7 | 1.6× | 10 | 1 h | 160k | 0.00 | – | 36.7% | 36.7% | ok | Opportunity |
| 500MN Microwarpdrive II | t2 | 36.7% | 7.95M | 8.81M | 119.3 | 0.9× | 31 | 21 h | 8.00M | 0.00 | – | 36.7% | 36.7% | ok | Opportunity |
| Scourge XL Cruise Missile | t2 | 36.7% | 4.42k | 4.16k | 4,200.8 | 1.1× | 14 | 11 h | – | 0.00 | – | 36.7% | 36.7% | ok | Opportunity |
| Mid-grade Savior Alpha | everything | 36.7% | 131M | 127M | 1.3 | 1.0× | 11 | 9 h | – | 0.00 | – | 36.7% | 36.7% | ok | Opportunity |
| Scan Rangefinding Array II | t2 | 36.6% | 828k | 842k | 212.0 | 1.0× | 44 | 4 h | 1.30M | 0.00 | – | 36.6% | 36.6% | ok | Opportunity |
| Capital Launcher Hardpoint | t2 | 36.6% | 13.96M | 11.18M | 51.9 | 1.2× | 6 | 3 h | 12.40M | 0.25 | – | 36.6% | 29.2% | ok | Opportunity |
| 'Augmented' Wasp | t2 | 36.6% | 21.88M | 21.48M | 52.3 | 1.0× | 19 | 10 h | – | 0.00 | – | 36.6% | 36.6% | ok | Opportunity |
| Standup Ametat I | t2 | 36.5% | 34.28M | 24.09M | 2.8 | 1.4× | 15 | 10 h | – | 0.00 | – | 36.5% | 36.5% | ok | Opportunity |
| Abyssal Asteroid Mining Crystal Type A II | t2 | 36.5% | 956k | 883k | 24.4 | 1.1× | 27 | 9 h | – | 0.00 | – | 36.5% | 36.5% | ok | Opportunity |
| Medium Thermal Shield Reinforcer I | everything | 42.3% | 187k | 225k | 297.8 | 0.8× | 38 | 3 h | 101M | 0.00 | – | 36.5% | 36.5% | ok | Opportunity |
| Medium Remote Shield Booster II | t2 | 36.1% | 641k | 660k | 196.8 | 1.0× | 50 | 0 h | 650k | 0.00 | – | 36.1% | 36.1% | ok | Opportunity |
| Light Armor Maintenance Bot II | t2 | 35.9% | 452k | 457k | 178.1 | 1.0× | 46 | 2 h | – | 0.00 | – | 35.9% | 35.9% | ok | Opportunity |
| Multispectrum Coating I | t2 | 35.9% | 24.94k | 23.49k | 235.6 | 1.1× | 13 | 8 h | 39.99k | 0.00 | – | 35.9% | 35.9% | ok | Opportunity |
| 'Bailey' 1600mm Steel Plates | t2 | 35.9% | 73.76M | 66.28M | 6.8 | 1.1× | 18 | 2 d | – | 0.00 | – | 35.9% | 35.9% | ok | Opportunity |
| 'Barbican' 800mm Steel Plates | t2 | 35.8% | 33.06M | 30.30M | 3.0 | 1.1× | 14 | 2 d | – | 0.00 | – | 35.8% | 35.8% | ok | Opportunity |
| Gallente Phenomena Generator | t2 | 35.8% | 187M | 180M | 0.5 | 1.0× | 16 | 1 h | – | 0.00 | – | 35.8% | 35.8% | ok | Opportunity |
| Ogre I | t2 | 35.7% | 148k | 115k | 5,350.9 | 1.3× | 10 | 1 h | 120k | 0.18 | – | 35.7% | 35.7% | ok | Opportunity |
| Nova Rage XL Torpedo | t2 | 35.7% | 9.50k | 10.53k | 13,749.2 | 0.9× | 9 | 7 h | – | 0.00 | – | 35.7% | 35.7% | ok | Opportunity |
| Radar-FTL Interlink Communicator | t2 | 35.7% | 119M | 101M | 36.9 | 1.2× | 7 | 1 h | – | 0.00 | – | 35.7% | 35.7% | ok | Opportunity |
| S-R Trigger Neurolink Conduit | t2 | 35.6% | 20.08M | 19.25M | 100.1 | 1.0× | 23 | 2 h | – | 0.00 | – | 35.6% | 35.6% | ok | Opportunity |
| Large Secure Container | t2 | 35.6% | 85.54k | 94.70k | 24.6 | 0.9× | 14 | 3 h | 102k | 0.00 | – | 35.6% | 35.6% | ok | Opportunity |
| Scourge Rocket | t2 | 41.5% | 8.99 | 7.58 | 987,022.8 | 1.2× | 11 | 3 h | 8.10 | 7.86 | 8.10 | 35.6% | 35.6% | ok | Opportunity |
| Layered Coating II | t2 | 35.6% | 177k | 153k | 38.7 | 1.2× | 17 | 3 h | – | 0.00 | – | 35.6% | 35.6% | ok | Opportunity |
| Mjolnir Javelin XL Torpedo | t2 | 35.5% | 9.33k | 7.91k | 6,791.8 | 1.2× | 20 | 1 d | – | 0.00 | – | 35.5% | 35.5% | ok | Opportunity |
| Rocket Launcher I | t2 | 35.5% | 10.00k | 10.50k | 623.7 | 1.0× | 10 | 4 h | 15.00k | 0.00 | 15.00k | 35.5% | 35.5% | ok | Opportunity |
| Heavy Faint Epsilon Scoped Warp Scrambler | t2 | 35.5% | 64.78M | 58.87M | 0.7 | 1.1× | 13 | 10 h | – | 0.00 | – | 35.5% | 35.5% | ok | Opportunity |
| Heavy 'Moat' Energy Neutralizer | t2 | 35.5% | 118M | 109M | 4.5 | 1.1× | 13 | 0 h | – | 0.00 | – | 35.5% | 35.5% | ok | Opportunity |
| Mid-grade Nirvana Omega | everything | 35.2% | 415M | 416M | 18.8 | 1.0× | 17 | 14 h | – | 0.00 | – | 35.5% | 35.5% | ok | Opportunity |
| Energy Neutralizing Battery | t2 | 35.4% | 4.43M | 4.05M | 10.0 | 1.1× | 13 | 4 d | – | 0.00 | – | 35.4% | 35.4% | ok | Opportunity |
| Armor Energizing Charge | t2 | 35.3% | 562.30 | 533.80 | 326,629.5 | 1.1× | 36 | 1 h | – | 0.00 | – | 35.3% | 35.3% | ok | Opportunity |
| Scourge Auto-Targeting Cruise Missile I | t2 | 35.3% | 253.01 | 215.34 | 1,192,075.0 | 1.2× | 12 | 19 h | 238.60 | 0.08 | – | 35.3% | 35.3% | ok | Opportunity |
| Medium Shield Maintenance Bot II | t2 | 35.3% | 1.80M | 1.39M | 63.5 | 1.3× | 21 | 2 h | – | 0.00 | – | 35.3% | 35.3% | ok | Opportunity |
| Small Processor Overclocking Unit I | everything | 38.8% | 66.96k | 67.65k | 1,157.0 | 1.0× | 31 | 4 h | 90.00k | 0.00 | – | 35.3% | 35.3% | ok | Opportunity |
| Standup Composite Reactor I | t2 | 35.1% | 169M | 165M | 2.1 | 1.0× | 11 | 6 h | – | 0.00 | – | 35.1% | 35.1% | ok | Opportunity |
| Quake S | t2 | 35.1% | 68.74 | 73.35 | 500,003.1 | 0.9× | 19 | 2 h | 70.00 | 0.00 | – | 35.1% | 35.1% | ok | Opportunity |
| Warp Disruption Battery | t2 | 35.1% | 5.84M | 5.77M | 9.7 | 1.0× | 35 | 7 h | 5.50M | 0.10 | – | 35.1% | 35.1% | ok | Opportunity |
| Large Thermal Shield Reinforcer I | everything | 35.1% | 895k | 679k | 39.0 | 1.3× | 7 | 4 d | – | 0.00 | – | 35.1% | 35.1% | ok | Opportunity |
| Capital Infectious Scoped Energy Neutralizer | t2 | 35.1% | 49.68M | 60.56M | 30.0 | 0.8× | 69 | 1 h | – | 0.00 | – | 35.1% | 35.1% | ok | Opportunity |
| Glorified Gravid Small Remote Armor Repairer Mutaplasmid | everything | 36.3% | 16.59M | 7.76M | 2.1 | 2.1× | 18 | 6 h | – | 0.00 | – | 34.8% | 34.8% | ok | Opportunity |
| Abyssal Asteroid Mining Crystal Type B II | t2 | 34.8% | 1.21M | 1.15M | 71.7 | 1.1× | 29 | 5 h | – | 0.00 | – | 34.8% | 34.8% | ok | Opportunity |
| Nova XL Cruise Missile | t2 | 34.8% | 6.34k | 5.83k | 2,094.6 | 1.1× | 15 | 4 h | – | 0.00 | – | 34.8% | 34.8% | ok | Opportunity |
| Glorified Gravid Large Remote Armor Repairer Mutaplasmid | everything | 36.6% | 88.99M | 83.87M | 1.5 | 1.1× | 11 | 1 d | – | 0.00 | – | 34.8% | 34.8% | ok | Opportunity |
| Standup Invention Lab I | t2 | 34.3% | 182M | 175M | 2.7 | 1.0× | 12 | 4 h | – | 0.00 | – | 34.6% | 34.6% | ok | Opportunity |
| Low-grade Hydra Delta | everything | 35.2% | 162M | 157M | 1.5 | 1.0× | 9 | 9 h | – | 0.00 | – | 34.6% | 34.6% | ok | Opportunity |
| EMP S | t2 | 34.5% | 29.85 | 29.12 | 1,821,853.7 | 1.0× | 23 | 3 h | 18.90 | 0.00 | – | 34.6% | 34.6% | ok | Opportunity |
| Small Remote Shield Booster I | t2 | 34.6% | 16.03k | 13.49k | 56.4 | 1.2× | 18 | 2 d | 35.01k | 0.00 | – | 34.6% | 34.6% | ok | Opportunity |
| Standup Hybrid Reactor I | t2 | 34.6% | 167M | 151M | 2.4 | 1.1× | 6 | 5 h | – | 0.00 | – | 34.6% | 34.6% | ok | Opportunity |
| Scorch M | t2 | 34.5% | 124k | 126k | 1,514.9 | 1.0× | 22 | 1 h | 160k | 0.00 | – | 34.5% | 34.5% | ok | Opportunity |
| Scourge Fury Light Missile | t2 | 34.4% | 84.99 | 70.40 | 4,139,739.6 | 1.2× | 15 | 2 h | 80.00 | 0.09 | – | 34.4% | 34.4% | ok | Opportunity |
| Capital Core Temperature Regulator | t2 | 34.3% | 205M | 204M | 23.7 | 1.0× | 36 | 5 d | – | 0.00 | – | 34.3% | 34.3% | ok | Opportunity |
| Dual Light Beam Laser I | t2 | 34.3% | 24.97k | 19.78k | 83.2 | 1.3× | 21 | 6 h | 26.00k | 0.00 | – | 34.3% | 34.3% | ok | Opportunity |
| Medium Plasma Smartbomb II | t2 | 34.2% | 848k | 886k | 17.3 | 1.0× | 10 | 5 d | – | 0.00 | – | 34.2% | 34.2% | ok | Opportunity |
| Mjolnir Fury XL Cruise Missile | t2 | 34.1% | 4.96k | 4.49k | 2,647.6 | 1.1× | 7 | 8 h | – | 0.00 | – | 34.1% | 34.1% | ok | Opportunity |
| Structure Hangar Array | t2 | 34.1% | 55.99M | 56.79M | 0.5 | 1.0× | 6 | 6 h | – | 0.00 | – | 34.1% | 34.1% | ok | Opportunity |
| Inferno Fury XL Cruise Missile | t2 | 34.1% | 9.70k | 9.13k | 1,525.5 | 1.1× | 3 | 1 d | – | 0.00 | – | 34.1% | 34.1% | ok | Opportunity |
| Multispectrum Energized Membrane II | t2 | 34.1% | 700k | 721k | 2,639.2 | 1.0× | 75 | 0 h | 700k | 0.00 | – | 34.1% | 34.1% | ok | Opportunity |
| 5MN Microwarpdrive II | t2 | 34.0% | 2.88M | 2.65M | 503.6 | 1.1× | 11 | 1 h | 3.00M | 0.00 | – | 34.0% | 34.0% | ok | Opportunity |
| Expedition Strength Charge | t2 | 34.0% | 476.97 | 462.68 | 13,323.4 | 1.0× | 7 | 23 h | 480.00 | 0.00 | – | 34.0% | 34.0% | ok | Opportunity |
| Dual 650mm Repeating Cannon II | t2 | 33.9% | 4.73M | 4.46M | 75.3 | 1.1× | 4 | 10 h | – | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| 'Regressive' Large Proton Smartbomb | t2 | 33.9% | 64.37M | 60.47M | 5.8 | 1.1× | 20 | 1 d | – | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| 'Radical' Damage Control | t2 | 33.9% | 80.57M | 72.54M | 8.6 | 1.1× | 25 | 2 h | – | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| Glorified Decayed 500MN Microwarpdrive Mutaplasmid | everything | 39.2% | 12.70M | 12.60M | 0.9 | 1.0× | 17 | 13 h | – | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| Small Energy Metastasis Adjuster I | everything | 33.9% | 69.92k | 85.56k | 9.8 | 0.8× | 16 | 6 h | 99.50k | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| Scourge Javelin Rocket | t2 | 33.9% | 49.07 | 49.05 | 656,300.5 | 1.0× | 16 | 21 h | 55.00 | 0.00 | – | 33.9% | 33.9% | ok | Opportunity |
| Small Liquid Cooled Electronics I | everything | 39.3% | 65.34k | 14.09k | 50.8 | 4.6× | 32 | 11 h | 72.00k | 0.00 | – | 33.8% | 33.8% | ok | Opportunity |
| Evasive Maneuvers Charge | t2 | 33.7% | 520.85 | 524.55 | 298,518.3 | 1.0× | 33 | 3 h | 600.00 | 0.00 | – | 33.7% | 33.7% | ok | Opportunity |
| Standup Reactor Control Unit I | t2 | 33.7% | 11.59M | 10.57M | 0.3 | 1.1× | 12 | 3 d | – | 0.00 | – | 33.7% | 33.7% | ok | Opportunity |
| Quake XL | t2 | 33.7% | 2.29k | 2.18k | 2,206.8 | 1.0× | 8 | 7 h | 2.55k | 0.00 | 2.55k | 33.7% | 33.7% | ok | Opportunity |
| Standup Capacitor Power Relay II | t2 | 33.6% | 98.27M | 88.97M | 1.6 | 1.1× | 6 | 8 h | – | 0.00 | – | 33.6% | 33.6% | ok | Opportunity |
| 'Noose' Cruise Missile Launcher | t2 | 33.6% | 4.35M | 3.35M | 5.8 | 1.3× | 23 | 2 h | – | 0.00 | – | 33.6% | 33.6% | ok | Opportunity |
| Capital Radar Sensor Cluster | t2 | 33.6% | 595k | 534k | 98.7 | 1.1× | 22 | 1 h | 850k | 0.00 | 850k | 33.6% | 33.6% | ok | Opportunity |
| Expedition Pinpointing Charge | t2 | 33.5% | 473.26 | 457.89 | 8,453.3 | 1.0× | 12 | 23 h | 500.00 | 0.00 | – | 33.5% | 33.5% | ok | Opportunity |
| Heavy Hull Maintenance Bot II | t2 | 33.5% | 2.21M | 2.04M | 44.7 | 1.1× | 7 | 3 h | 2.64M | 0.00 | – | 33.5% | 33.5% | ok | Opportunity |
| Standup Equite I | t2 | 33.4% | 8.94M | 9.06M | 8.4 | 1.0× | 17 | 11 h | – | 0.00 | – | 33.4% | 33.4% | ok | Opportunity |
| Equite II | t2 | 33.4% | 11.36M | 11.25M | 55.0 | 1.0× | 35 | 1 h | – | 0.00 | – | 33.4% | 33.4% | ok | Opportunity |
| Small Command Processor I | everything | 35.4% | 212k | 206k | 155.8 | 1.0× | 15 | 5 h | 225k | 0.00 | – | 33.4% | 33.4% | ok | Opportunity |
| 'Kindred' Gyrostabilizer | t2 | 33.4% | 17.84M | 16.97M | 9.4 | 1.1× | 26 | 2 h | – | 0.00 | – | 33.4% | 33.4% | ok | Opportunity |
| Plutonium Charge XL | t2 | 33.3% | 2.42k | – | 0.0 | – | 14 | 4 d | – | – | – | 33.3% | 33.3% | ok | Opportunity |
| Minmatar Control Tower | t2 | 33.3% | 450M | 469M | 1.3 | 1.0× | 9 | 3 d | – | 0.00 | – | 33.3% | 33.3% | ok | Opportunity |
| Small Emission Scope Sharpener I | everything | 33.3% | 79.64k | 71.66k | 305.4 | 1.1× | 39 | 1 h | 190k | 0.00 | – | 33.3% | 33.3% | ok | Opportunity |
| 'Excavator' Mining Drone | t2 | 33.3% | 189M | 179M | 13.1 | 1.1× | 14 | 4 h | 180M | 0.46 | – | 33.3% | 30.0% | ok | Opportunity |
| Capital Thermal Armor Reinforcer I | everything | 34.2% | 61.00M | 59.03M | 0.7 | 1.0× | 4 | 15 h | – | 0.00 | – | 33.3% | 33.3% | ok | Opportunity |
| Structure Reprocessing Plant | t2 | 33.2% | 79.97M | 79.82M | 1.3 | 1.0× | 9 | 15 h | – | 0.00 | – | 33.2% | 33.2% | ok | Opportunity |
| 200mm AutoCannon II | t2 | 33.2% | 523k | 477k | 1,413.6 | 1.1× | 49 | 2 h | 600k | 0.00 | – | 33.2% | 33.2% | ok | Opportunity |
| Mobile Cynosural Beacon | t2 | 33.2% | 32.29M | 31.47M | 123.1 | 1.0× | 27 | 4 h | 69.65M | 0.00 | – | 33.2% | 33.2% | ok | Opportunity |
| True Sansha Dual Giga Beam Laser | t2 | 33.1% | 644M | – | 0.0 | – | 7 | 5 d | – | – | – | 33.1% | 33.1% | ok | Opportunity |
| Standup Biochemical Reactor I | t2 | 33.0% | 163M | 161M | 1.4 | 1.0× | 12 | 3 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Capital Command Processor I | everything | 33.2% | 26.11M | 25.80M | 2.8 | 1.0× | 17 | 5 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Salvager II | t2 | 33.0% | 973k | 973k | 401.5 | 1.0× | 39 | 0 h | 1.00M | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Scourge Fury XL Cruise Missile | t2 | 33.0% | 5.00k | 4.76k | 6,033.4 | 1.1× | 23 | 8 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Hermes Compact Fighter Support Unit | t2 | 33.0% | 114M | 104M | 1.5 | 1.1× | 6 | 17 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Dread Guristas Standup Variable Spectrum ECM | t2 | 33.0% | 325M | 321M | 0.8 | 1.0× | 13 | 6 d | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Inferno XL Cruise Missile | t2 | 33.0% | 9.97k | 9.42k | 1,638.2 | 1.1× | 14 | 8 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Medium 'Integrative' Hull Repair Unit | t2 | 33.0% | 13.34M | 8.48M | 0.8 | 1.6× | 9 | 11 h | – | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| 100MN Afterburner II | t2 | 33.0% | 2.74M | 3.76M | 350.5 | 0.7× | 100 | 1 h | 6.00M | 0.00 | – | 33.0% | 33.0% | ok | Opportunity |
| Tachyon Beam Laser II | t2 | 32.9% | 5.90M | 5.92M | 372.8 | 1.0× | 30 | 2 h | 6.50M | 0.00 | – | 32.9% | 32.9% | ok | Opportunity |
| Capital Plasma Thruster | t2 | 32.9% | 518k | 425k | 70.8 | 1.2× | 12 | 8 h | – | 0.00 | – | 32.9% | 32.9% | ok | Opportunity |
| Metenox Moon Drill | t2 | 32.8% | 796M | 732M | 15.2 | 1.1× | 10 | 4 h | – | 0.00 | – | 32.8% | 32.8% | ok | Opportunity |
| Javelin XL | t2 | 32.8% | 1.87k | 1.87k | 6,093.1 | 1.0× | 14 | 3 d | – | 0.00 | – | 32.8% | 32.8% | ok | Opportunity |
| Scourge Auto-Targeting Heavy Missile I | t2 | 32.8% | 71.58 | 72.79 | 2,775,004.3 | 1.0× | 33 | 9 h | 62.23 | 0.00 | – | 32.8% | 32.8% | ok | Opportunity |
| Cap Recharger II | t2 | 32.8% | 486k | 513k | 2,108.6 | 0.9× | 89 | 0 h | 500k | 0.00 | – | 32.7% | 32.7% | ok | Opportunity |
| Standup Hyasyoda Research Lab | t2 | 32.7% | 215M | 195M | 1.6 | 1.1× | 8 | 24 h | – | 0.00 | – | 32.7% | 32.7% | ok | Opportunity |
| Void S | t2 | 32.7% | 31.89 | 31.30 | 5,034,855.8 | 1.0× | 43 | 3 h | 34.55 | 0.00 | – | 32.7% | 32.7% | ok | Opportunity |
| Mjolnir Javelin Heavy Assault Missile | t2 | 32.5% | 82.80 | 82.78 | 751,735.5 | 1.0× | 25 | 19 h | 85.00 | 0.00 | – | 32.6% | 32.6% | ok | Opportunity |
| Large Graviton Smartbomb I | t2 | 32.6% | 844k | 557k | 54.9 | 1.5× | 7 | 11 h | 894k | 0.00 | – | 32.6% | 32.6% | ok | Opportunity |
| Heavy Fleeting Compact Warp Disruptor | t2 | 32.5% | 65.44M | 57.97M | 0.7 | 1.1× | 19 | 12 h | – | 0.00 | – | 32.5% | 32.5% | ok | Opportunity |
| Small Projectile Burst Aerator I | everything | 32.5% | 84.76k | 79.51k | 141.4 | 1.1× | 24 | 2 d | 293k | 0.00 | – | 32.5% | 32.5% | ok | Opportunity |
| Prototype 'Pluto' Mining Drone | t2 | 32.5% | 274M | 294M | 1.0 | 0.9× | 11 | 5 h | – | 0.00 | – | 32.5% | 32.5% | ok | Opportunity |
| Javelin L | t2 | 32.3% | 286.90 | 317.64 | 584,032.7 | 0.9× | 45 | 2 h | 399.00 | 0.00 | – | 32.3% | 32.3% | ok | Opportunity |
| Glorified Decayed Capital Armor Repairer Mutaplasmid | everything | 32.3% | 39.90M | 33.06M | 0.6 | 1.2× | 9 | 6 d | – | 0.00 | – | 32.3% | 32.3% | ok | Opportunity |
| Large Proton Smartbomb II | t2 | 32.3% | 1.99M | 1.64M | 216.2 | 1.2× | 24 | 1 h | – | 0.00 | – | 32.3% | 32.3% | ok | Opportunity |
| Standup Manufacturing Plant I | t2 | 31.6% | 187M | 180M | 6.5 | 1.0× | 8 | 1 d | – | 0.00 | – | 32.2% | 32.2% | ok | Opportunity |
| Large Audit Log Secure Container | t2 | 32.2% | 866k | 850k | 5.1 | 1.0× | 11 | 9 h | 894k | 0.00 | 895k | 32.2% | 32.2% | ok | Opportunity |
| 200mm AutoCannon I | t2 | 32.2% | 26.94k | 22.44k | 215.0 | 1.2× | 35 | 8 h | 38.99k | 0.00 | – | 32.2% | 32.2% | ok | Opportunity |
| 200mm Steel Plates II | t2 | 32.1% | 550k | 439k | 165.5 | 1.3× | 9 | 4 h | 102M | 0.00 | – | 32.1% | 32.1% | ok | Opportunity |
| Capital Quantum Microprocessor | t2 | 32.1% | 725k | 724k | 166.6 | 1.0× | 8 | 2 h | – | 0.00 | – | 32.1% | 32.1% | ok | Opportunity |
| Capital Ultratidal Entropic Mounting | t2 | 32.1% | 43.91M | 44.46M | 3.3 | 1.0× | 13 | 11 h | – | 0.00 | – | 32.1% | 32.1% | ok | Opportunity |
| 'Hauberk' Large Armor Repairer I | t2 | 32.1% | 29.99M | 27.14M | 1.7 | 1.1× | 20 | 2 h | – | 0.00 | – | 32.1% | 32.1% | ok | Opportunity |
| 50000MN Y-T8 Compact Microwarpdrive | t2 | 32.1% | 109M | 95.11M | 3.7 | 1.2× | 12 | 10 h | 299M | 0.00 | – | 32.1% | 32.1% | ok | Opportunity |
| Heavy Faint Scoped Warp Disruptor | t2 | 32.0% | 59.80M | 60.12M | 0.6 | 1.0× | 19 | 4 d | – | 0.00 | – | 32.0% | 32.0% | ok | Opportunity |
| Spike L | t2 | 31.9% | 284.68 | 279.66 | 363,876.9 | 1.0× | 24 | 7 h | 290.00 | 0.00 | – | 31.9% | 31.9% | ok | Opportunity |
| Mjolnir Rage Heavy Assault Missile | t2 | 31.7% | 81.75 | 83.90 | 2,327,038.7 | 1.0× | 57 | 3 h | 165.00 | 0.00 | – | 31.8% | 31.8% | ok | Opportunity |
| Large Asteroid Ore Compressor I | t2 | 31.7% | 19.46M | 17.89M | 33.1 | 1.1× | 31 | 2 h | 19.50M | 0.00 | – | 31.7% | 31.7% | ok | Opportunity |
| Cenobite II | t2 | 31.6% | 31.28M | 37.17M | 30.5 | 0.8× | 33 | 2 h | 30.00M | 0.13 | – | 31.6% | 31.6% | ok | Opportunity |
| Heavy Capacitor Booster I | t2 | 31.6% | 195k | 153k | 25.3 | 1.3× | 7 | 1 h | 210k | 0.00 | 210k | 31.6% | 31.6% | ok | Opportunity |
| Ice Mining Laser I | t2 | 31.6% | 996k | 793k | 143.1 | 1.3× | 22 | 9 h | 750k | 0.59 | – | 31.6% | 10.8% | ok | Opportunity |
| XL Torpedo Launcher II | t2 | 31.6% | 212M | 202M | 25.5 | 1.0× | 13 | 1 h | – | 0.00 | – | 31.6% | 31.6% | ok | Opportunity |
| Mjolnir Heavy Missile | t2 | 31.6% | 100.94 | 131.67 | 2,752,899.7 | 0.8× | 77 | 0 h | 105.00 | 0.00 | 149.00 | 31.6% | 31.6% | ok | Opportunity |
| Inferno Javelin Heavy Assault Missile | t2 | 31.5% | 81.16 | 81.33 | 419,299.3 | 1.0× | 23 | 6 h | 85.00 | 0.00 | – | 31.5% | 31.5% | ok | Opportunity |
| Nova Precision Cruise Missile | t2 | 31.4% | 653.83 | 615.67 | 141,966.5 | 1.1× | 17 | 9 h | 775.00 | 0.00 | – | 31.4% | 31.4% | ok | Opportunity |
| Capital Magnetometric Sensor Cluster | t2 | 31.4% | 553k | 555k | 86.2 | 1.0× | 8 | 3 d | – | 0.00 | – | 31.4% | 31.4% | ok | Opportunity |
| 10MN Afterburner I | t2 | 50.5% | 143k | 53.24k | 365.3 | 2.7× | 8 | 6 h | 75.00k | 6.86 | 100k | 31.4% | 31.4% | ok | Opportunity |
| Sensor Booster II | t2 | 31.4% | 935k | 964k | 1,722.0 | 1.0× | 75 | 0 h | 1.08M | 0.00 | – | 31.4% | 31.4% | ok | Opportunity |
| Mercenary Den | t2 | 31.4% | 20.63M | 22.64M | 23.9 | 0.9× | 37 | 0 h | – | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Nova Rage Rocket | t2 | 31.3% | 46.48 | 54.65 | 824,455.4 | 0.9× | 41 | 8 h | 85.00 | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Capital Energy Nosferatu I | t2 | 31.3% | 50.67M | 65.50M | 0.9 | 0.8× | 19 | 12 h | – | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Glorified Exigent Sentry Drone Precision Mutaplasmid | everything | 31.6% | 35.52M | 37.81M | 0.3 | 0.9× | 14 | 7 d | – | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Glorified Exigent Light Drone Durability Mutaplasmid | everything | 31.5% | 22.00M | 2.04M | 0.0 | 10.8× | 5 | 3 h | – | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Scan Rangefinding Array I | t2 | 31.3% | 90.96k | 93.39k | 1,171.0 | 1.0× | 26 | 12 h | 94.30k | 0.00 | – | 31.3% | 31.3% | ok | Opportunity |
| Warp Disruption Field Generator II | t2 | 31.2% | 9.60M | 11.09M | 63.7 | 0.9× | 38 | 1 h | – | 0.00 | – | 31.2% | 31.2% | ok | Opportunity |
| 250mm 'Flintlock' Railgun | t2 | 31.2% | 4.25M | 2.03M | 2.7 | 2.1× | 12 | 9 h | – | 0.00 | – | 31.2% | 31.2% | ok | Opportunity |
| Radio XL | t2 | 37.4% | 1.71M | 1.61M | 20.2 | 1.1× | 9 | 1 d | 1.55M | 10.61 | 1.55M | 31.2% | 31.2% | ok | Opportunity |
| 1600mm Steel Plates II | t2 | 31.1% | 3.19M | 3.33M | 1,268.2 | 1.0× | 46 | 2 h | 3.54M | 0.00 | – | 31.1% | 31.1% | ok | Opportunity |
| 'Joust' Heavy Pulse Laser I | t2 | 31.1% | 21.48M | 17.52M | 0.9 | 1.2× | 11 | 5 d | – | 0.00 | – | 31.1% | 31.1% | ok | Opportunity |
| Reactive Armor Hardener | t2 | 31.1% | 2.03M | 2.12M | 1,588.5 | 1.0× | 56 | 1 h | 2.22M | 0.00 | – | 31.1% | 31.1% | ok | Opportunity |
| Interdiction Maneuvers Charge | t2 | 31.0% | 499.03 | 472.27 | 206,233.5 | 1.1× | 30 | 2 d | – | 0.00 | – | 31.0% | 31.0% | ok | Opportunity |
| CONCORD XL Torpedo Launcher | t2 | 31.0% | 446M | 375M | 0.6 | 1.2× | 8 | 5 h | – | 0.00 | – | 31.0% | 31.0% | ok | Opportunity |
| Standup Guided Bomb Launcher II | t2 | 31.0% | 369M | 340M | 1.0 | 1.1× | 10 | 3 h | – | 0.00 | – | 31.0% | 31.0% | ok | Opportunity |
| Einherji II | t2 | 31.1% | 12.91M | 11.76M | 117.1 | 1.1× | 55 | 0 h | 16.50M | 0.00 | – | 31.0% | 31.0% | ok | Opportunity |
| CONCORD Capital Remote Shield Booster | t2 | 31.0% | 314M | 267M | 5.0 | 1.2× | 20 | 6 h | – | 0.00 | – | 31.0% | 31.0% | ok | Opportunity |
| Kinetic Energized Membrane II | t2 | 30.9% | 624k | 594k | 36.7 | 1.0× | 12 | 7 h | – | 0.00 | – | 30.9% | 30.9% | ok | Opportunity |
| Information Command Burst II | t2 | 31.0% | 1.99M | 2.03M | 241.5 | 1.0× | 29 | 0 h | 2.10M | 0.00 | – | 30.9% | 30.9% | ok | Opportunity |
| Astrahus | t2 | 30.9% | 1.01B | 1.06B | 10.1 | 1.0× | 27 | 0 h | 1.23B | 0.00 | – | 30.9% | 30.9% | ok | Opportunity |
| Inferno Auto-Targeting Heavy Missile I | t2 | 30.9% | 80.93 | 82.65 | 692,503.7 | 1.0× | 21 | 4 h | 120.00 | 0.00 | – | 30.9% | 30.9% | ok | Opportunity |
| CONCORD 25000mm Steel Plates | t2 | 30.8% | 369M | 373M | 23.1 | 1.0× | 52 | 1 h | – | 0.00 | – | 30.8% | 30.8% | ok | Opportunity |
| Exceptional Moon Mining Crystal Type C I | t2 | 30.8% | 963k | 900k | 2.2 | 1.1× | 5 | 1 d | – | 0.00 | – | 30.8% | 30.8% | ok | Opportunity |
| Layered Coating I | t2 | 30.8% | 15.27k | 16.63k | 9.6 | 0.9× | 10 | 2 d | 21.00k | 0.00 | 21.00k | 30.8% | 30.8% | ok | Opportunity |
| Standup Market Hub I | t2 | 30.8% | 1.10B | 1.04B | 0.7 | 1.1× | 6 | 3 h | – | 0.00 | – | 30.8% | 30.8% | ok | Opportunity |
| Gravimetric-FTL Interlink Communicator | t2 | 30.8% | 107M | 100M | 47.7 | 1.1× | 18 | 3 h | – | 0.00 | – | 30.8% | 30.8% | ok | Opportunity |
| Epithal | t2 | 30.5% | 2.96M | 2.65M | 99.4 | 1.1× | 27 | 2 h | 2.80M | 0.48 | – | 30.8% | 27.1% | ok | Opportunity |
| Mjolnir Cruise Missile | t2 | 30.8% | 396.52 | 291.60 | 1,130,656.0 | 1.4× | 10 | 1 h | 272.40 | 0.16 | 400.00 | 30.7% | 30.7% | ok | Opportunity |
| Reinforced Metallofullerene Alloys | t2 | 30.6% | 1.46M | 1.23M | 11.6 | 1.2× | 14 | 11 h | – | 0.00 | – | 30.6% | 30.6% | ok | Opportunity |
| Capital Scalar Capacitor Unit | t2 | 30.6% | 1.71M | 1.42M | 167.4 | 1.2× | 8 | 3 h | – | 0.00 | – | 30.6% | 30.6% | ok | Opportunity |
| Gamma XL | t2 | 30.6% | 1.64M | 1.43M | 1.4 | 1.1× | 8 | 7 h | – | 0.00 | – | 30.6% | 30.6% | ok | Opportunity |
| White Noise Generation Battery | t2 | 30.6% | 5.38M | 6.05M | 13.7 | 0.9× | 26 | 2 d | 4.50M | 0.07 | – | 30.6% | 30.6% | ok | Opportunity |
| Ship Maintenance Array | t2 | 30.5% | 24.48M | 29.34M | 10.6 | 0.8× | 38 | 4 h | – | 0.00 | – | 30.5% | 30.5% | ok | Opportunity |
| Structure Docking Bay | t2 | 30.5% | 53.80M | 53.38M | 0.6 | 1.0× | 10 | 1 d | – | 0.00 | – | 30.5% | 30.5% | ok | Opportunity |
| Mining Laser Efficiency Charge | t2 | 30.4% | 451.10 | 505.19 | 637,754.2 | 0.9× | 43 | 1 h | 710.00 | 0.00 | – | 30.4% | 30.4% | ok | Opportunity |
| Standup Templar I | t2 | 30.5% | 11.57M | 10.46M | 71.2 | 1.1× | 31 | 0 h | – | 0.00 | – | 30.4% | 30.4% | ok | Opportunity |
| Capital Photon Microprocessor | t2 | 30.4% | 713k | 530k | 159.2 | 1.3× | 4 | 1 d | – | 0.00 | – | 30.4% | 30.4% | ok | Opportunity |
| Fortizar | t2 | 30.4% | 10.09B | 9.77B | 2.5 | 1.0× | 21 | 5 h | – | 0.00 | – | 30.4% | 30.4% | ok | Opportunity |
| Glorified Decayed Small Energy Nosferatu Mutaplasmid | everything | 30.4% | 1.15M | 1.07M | 1.0 | 1.1× | 8 | 15 h | – | 0.00 | – | 30.4% | 30.4% | ok | Opportunity |
| U-C Trigger Neurolink Conduit | t2 | 30.3% | 19.09M | 18.16M | 152.9 | 1.1× | 14 | 14 h | – | 0.00 | – | 30.3% | 30.3% | ok | Opportunity |
| Dromi II | t2 | 30.3% | 29.85M | 32.84M | 64.0 | 0.9× | 22 | 6 h | – | 0.00 | – | 30.3% | 30.3% | ok | Opportunity |
| Capacitor Power Relay II | t2 | 30.3% | 441k | 437k | 1,657.9 | 1.0× | 36 | 1 h | 438k | 0.00 | – | 30.3% | 30.3% | ok | Opportunity |
| Occult S | t2 | 30.4% | 1.12k | 1.13k | 1,184,021.7 | 1.0× | 36 | 0 h | 1.39k | 0.00 | – | 30.3% | 30.3% | ok | Opportunity |
| Small Focused Beam Laser I | t2 | 30.2% | 39.00k | 30.05k | 94.4 | 1.3× | 30 | 9 h | 56.38k | 0.00 | 150k | 30.2% | 30.2% | ok | Opportunity |
| Stasis Webifier I | t2 | 30.1% | 67.29k | 62.79k | 490.7 | 1.1× | 24 | 1 h | 49.80k | 0.03 | – | 30.2% | 30.2% | ok | Opportunity |
| 250mm Light Artillery Cannon I | t2 | 42.8% | 45.00k | 31.10k | 50.9 | 1.4× | 22 | 6 h | 22.50k | 1.00 | 36.27k | 30.2% | 30.2% | ok | Opportunity |
| Mega Beam Laser II | t2 | 30.2% | 5.63M | 5.69M | 364.9 | 1.0× | 37 | 1 h | – | 0.00 | – | 30.2% | 30.2% | ok | Opportunity |
| Omnidirectional Tracking Link II | t2 | 30.0% | 756k | 761k | 237.1 | 1.0× | 20 | 8 h | 850k | 0.00 | – | 30.1% | 30.1% | ok | Opportunity |
| Amarr Shuttle | t2 | 30.0% | 15.44k | 15.13k | 1,083.5 | 1.0× | 19 | 0 h | 14.00k | 0.35 | 60.00k | 30.0% | 27.6% | ok | Opportunity |
| Standup Dromi I | t2 | 29.9% | 26.88M | 22.61M | 5.8 | 1.2× | 14 | 10 h | – | 0.00 | – | 29.9% | 29.9% | ok | Opportunity |
| Dual 1000mm Railgun II | t2 | 29.9% | 232M | 199M | 6.5 | 1.2× | 13 | 3 h | – | 0.00 | – | 29.9% | 29.9% | ok | Opportunity |
| Fullerene Intercalated Sheets | t2 | 29.9% | 12.18M | 12.46M | 83.7 | 1.0× | 10 | 2 d | – | 0.00 | – | 29.9% | 29.9% | ok | Opportunity |
| Small Core Defense Capacitor Safeguard I | everything | 30.4% | 20.38k | 20.01k | 50.8 | 1.0× | 15 | 20 h | 20.00k | 0.20 | 900k | 29.9% | 29.9% | ok | Opportunity |
| Dromi I | t2 | 29.9% | 18.84M | 17.20M | 98.6 | 1.1× | 30 | 0 h | 13.99M | 0.03 | – | 29.9% | 29.9% | ok | Opportunity |
| 125mm Gatling AutoCannon II | t2 | 29.9% | 317k | 311k | 1,018.5 | 1.0× | 14 | 0 h | 399k | 0.00 | – | 29.9% | 29.9% | ok | Opportunity |
| Hammerhead SD-600 | t2 | 29.8% | 47.23k | 23.01k | 15.0 | 2.1× | 12 | 11 h | – | 0.00 | – | 29.8% | 29.8% | ok | Opportunity |
| Cyclops II | t2 | 29.8% | 24.68M | 21.48M | 46.4 | 1.1× | 22 | 2 d | 31.46M | 0.00 | – | 29.8% | 29.8% | ok | Opportunity |
| Dual Light Pulse Laser II | t2 | 29.6% | 443k | 439k | 217.4 | 1.0× | 20 | 5 h | 32.10M | 0.00 | – | 29.6% | 29.6% | ok | Opportunity |
| Capital Electrolytic Capacitor Unit | t2 | 29.6% | 1.70M | 1.63M | 74.1 | 1.0× | 16 | 12 h | – | 0.00 | – | 29.6% | 29.6% | ok | Opportunity |
| 'Halberd' Mega Pulse Laser I | t2 | 29.5% | 103M | 36.84M | 0.7 | 2.8× | 4 | 5 h | – | 0.00 | – | 29.5% | 29.5% | ok | Opportunity |
| Medium Hybrid Locus Coordinator I | everything | 30.9% | 1.47M | 1.50M | 32.5 | 1.0× | 21 | 3 h | – | 0.00 | – | 29.5% | 29.5% | ok | Opportunity |
| Medium Railgun Battery | t2 | 29.5% | 4.45M | 4.11M | 1.3 | 1.1× | 13 | 2 d | – | 0.00 | – | 29.5% | 29.5% | ok | Opportunity |
| Data Analyzer II | t2 | 29.5% | 864k | 894k | 404.4 | 1.0× | 84 | 0 h | 900k | 0.00 | – | 29.4% | 29.4% | ok | Opportunity |
| Nomad | t2 | 29.4% | 7.07B | 6.84B | 2.3 | 1.0× | 18 | 9 h | – | 0.00 | – | 29.4% | 29.4% | ok | Opportunity |
| Iron Charge XL | t2 | 29.4% | 596.62 | 553.53 | 840.0 | 1.1× | 7 | 2 d | – | 0.00 | – | 29.4% | 29.4% | ok | Opportunity |
| Malleus II | t2 | 29.3% | 28.68M | 22.46M | 27.0 | 1.3× | 13 | 16 h | – | 0.00 | – | 29.3% | 29.3% | ok | Opportunity |
| Large Standard Container | t2 | 29.3% | 36.18k | 30.85k | 161.0 | 1.2× | 13 | 1 d | 36.45k | 0.00 | 195k | 29.3% | 29.3% | ok | Opportunity |
| Capital Shield Extender II | t2 | 29.2% | 148M | 140M | 31.6 | 1.1× | 23 | 12 h | – | 0.00 | – | 29.3% | 29.3% | ok | Opportunity |
| Small Shield Extender II | t2 | 29.2% | 215k | 215k | 784.5 | 1.0× | 15 | 4 h | 220k | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Templar II | t2 | 29.3% | 13.34M | 13.39M | 261.7 | 1.0× | 54 | 0 h | 13.99M | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Large Particle Dispersion Projector I | everything | 29.2% | 1,000k | 1.22M | 23.4 | 0.8× | 9 | 11 h | – | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Capital Low Friction Nozzle Joints I | everything | 29.6% | 32.15M | 32.17M | 1.4 | 1.0× | 9 | 2 d | – | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Capital Flex Armor Hardener II | t2 | 29.2% | 84.34M | 88.43M | 10.1 | 1.0× | 20 | 1 h | – | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Zero-Point Mass Entangler | t2 | 29.2% | 11.80M | 7.82M | 98.5 | 1.5× | 10 | 2 h | – | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| Standup Research Lab I | t2 | 29.2% | 167M | 171M | 2.0 | 1.0× | 16 | 20 h | – | 0.00 | – | 29.2% | 29.2% | ok | Opportunity |
| 280mm Howitzer Artillery II | t2 | 29.1% | 643k | 655k | 574.3 | 1.0× | 49 | 6 h | 800k | 0.00 | – | 29.1% | 29.1% | ok | Opportunity |
| Remote Sensor Booster II | t2 | 29.1% | 1.08M | 1.05M | 120.9 | 1.0× | 14 | 5 h | 1.50M | 0.00 | – | 29.1% | 29.1% | ok | Opportunity |
| Standup Layered Armor Plating I | t2 | 29.1% | 64.83M | 64.14M | 8.1 | 1.0× | 17 | 1 h | – | 0.00 | – | 29.1% | 29.1% | ok | Opportunity |
| Small Ionic Field Projector I | everything | 26.5% | 249k | 226k | 187.2 | 1.1× | 7 | 1 h | 250k | 0.00 | – | 29.1% | 29.1% | ok | Opportunity |
| Large Tracking Diagnostic Subroutines I | everything | 29.1% | 997k | – | 0.0 | – | 6 | 2 d | – | – | – | 29.1% | 29.1% | ok | Opportunity |
| Gleam M | t2 | 29.0% | 138k | 145k | 1,376.5 | 1.0× | 35 | 0 h | 210k | 0.00 | – | 29.0% | 29.0% | ok | Opportunity |
| Anshar | t2 | 29.0% | 7.41B | 6.64B | 3.1 | 1.1× | 13 | 6 h | – | 0.00 | – | 29.0% | 29.0% | ok | Opportunity |
| Shield Boost Amplifier II | t2 | 29.0% | 980k | 963k | 139.4 | 1.0× | 37 | 0 h | 2.00M | 0.00 | – | 29.0% | 29.0% | ok | Opportunity |
| Capital Deflection Shield Emitter | t2 | 28.9% | 787k | 744k | 44.2 | 1.1× | 12 | 11 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Standup Heavy Energy Neutralizer II | t2 | 28.9% | 202M | 197M | 3.5 | 1.0× | 11 | 3 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Conflagration XL | t2 | 29.0% | 1.64M | 1.60M | 343.3 | 1.0× | 17 | 0 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Heavy Electron Blaster II | t2 | 28.9% | 1.59M | 1.32M | 225.7 | 1.2× | 17 | 3 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Dread Guristas Capital Shield Extender | t2 | 28.9% | 435M | 341M | 0.4 | 1.3× | 14 | 3 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Capital Azeotropic Restrained Shield Extender | t2 | 28.9% | 49.42M | 50.92M | 10.0 | 1.0× | 18 | 7 h | – | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Bifrost | t2 | 28.9% | 49.28M | 46.19M | 60.1 | 1.1× | 59 | 1 h | 46.00M | 0.02 | – | 28.9% | 28.9% | ok | Opportunity |
| Small Cap Battery II | t2 | 28.9% | 584k | 593k | 295.6 | 1.0× | 79 | 4 h | 1.20M | 0.00 | – | 28.9% | 28.9% | ok | Opportunity |
| Core Probe Launcher I | t2 | 28.9% | 17.91k | 17.55k | 2,111.4 | 1.0× | 51 | 0 h | 18.00k | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Large Hull Repairer I | t2 | 28.8% | 370k | 123k | 16.8 | 3.0× | 10 | 1 d | 500k | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Optimal Range Script | t2 | 28.8% | 12.98k | 12.73k | 2,989.8 | 1.0× | 30 | 3 h | 19.55k | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Buzzard | t2 | 28.8% | 19.42M | 18.29M | 187.9 | 1.1× | 29 | 5 h | 21.90M | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Large Industrial Core II | t2 | 28.8% | 63.73M | 56.17M | 25.8 | 1.1× | 11 | 2 h | – | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Mobile Cynosural Inhibitor | t2 | 28.8% | 54.34M | 52.89M | 27.2 | 1.0× | 9 | 3 h | – | 0.00 | – | 28.8% | 28.8% | ok | Opportunity |
| Small Warhead Flare Catalyst I | everything | 28.8% | 262k | 253k | 37.3 | 1.0× | 5 | 7 h | 255k | 0.21 | – | 28.8% | 28.8% | ok | Opportunity |
| 50000MN Quad LiF Restrained Microwarpdrive | t2 | 28.7% | 97.02M | 107M | 4.9 | 0.9× | 23 | 6 h | – | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| Gas Cloud Scoop II | t2 | 28.7% | 4.23M | 4.57M | 432.7 | 0.9× | 54 | 10 h | 4.80M | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| Kinetic Shield Amplifier II | t2 | 28.7% | 631k | 652k | 115.7 | 1.0× | 49 | 1 h | 743k | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| Capital I-ax Enduring Remote Armor Repairer | t2 | 28.7% | 61.39M | 62.04M | 13.1 | 1.0× | 17 | 7 h | – | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| Null S | t2 | 28.7% | 29.96 | 31.61 | 1,769,869.8 | 0.9× | 59 | 22 h | 11.90k | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| EM Shield Amplifier II | t2 | 28.7% | 635k | 700k | 785.4 | 0.9× | 91 | 1 h | 674k | 0.00 | – | 28.7% | 28.7% | ok | Opportunity |
| Large Remote Shield Booster II | t2 | 28.6% | 1.05M | 1.30M | 177.1 | 0.8× | 59 | 3 h | 1.30M | 0.00 | – | 28.6% | 28.6% | ok | Opportunity |
| Bestower | t2 | 28.6% | 2.86M | 2.72M | 19.6 | 1.1× | 25 | 0 h | 9.33M | 0.00 | 35.49M | 28.6% | 28.6% | ok | Opportunity |
| Quake M | t2 | 28.5% | 225.00 | 198.68 | 445,911.0 | 1.1× | 18 | 4 h | 200.00 | 0.21 | – | 28.5% | 28.5% | ok | Opportunity |
| Experimental Jump Drive Economizer | t2 | 28.5% | 14.95M | 10.96M | 22.3 | 1.4× | 27 | 2 h | – | 0.00 | – | 28.5% | 28.5% | ok | Opportunity |
| Rhea | t2 | 28.4% | 6.99B | 6.69B | 6.8 | 1.0× | 23 | 1 d | – | 0.00 | – | 28.4% | 28.4% | ok | Opportunity |
| Glorified Exigent Sentry Drone Projection Mutaplasmid | everything | 37.8% | 49.00M | 79.15M | 0.2 | 0.6× | 8 | 3 d | – | 0.00 | – | 28.4% | 28.4% | ok | Opportunity |
| Standup Focused Warp Disruptor I | t2 | 28.4% | 31.99M | 26.40M | 11.1 | 1.2× | 7 | 3 d | – | 0.00 | – | 28.4% | 28.4% | ok | Opportunity |
| Standup Tyrfing I | t2 | 28.3% | 30.07M | 23.91M | 0.7 | 1.3× | 5 | 10 h | – | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| Shield Extension Charge | t2 | 28.2% | 479.64 | 405.54 | 318,036.3 | 1.2× | 16 | 1 d | 400.00 | 0.10 | – | 28.3% | 28.3% | ok | Opportunity |
| Sentient Fighter Support Unit | t2 | 28.3% | 2.14B | 1.83B | 0.5 | 1.2× | 5 | 1 d | – | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| 25000mm Crystalline Carbonide Restrained Plates | t2 | 28.3% | 63.97M | 63.11M | 29.1 | 1.0× | 50 | 2 h | 70.00M | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| 10MN Afterburner II | t2 | 28.3% | 2.02M | 1.87M | 1,050.9 | 1.1× | 38 | 0 h | 1.88M | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| 50000MN Cold-Gas Enduring Microwarpdrive | t2 | 28.3% | 93.92M | 103M | 7.8 | 0.9× | 24 | 0 h | – | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| Small Capacitor Booster II | t2 | 28.3% | 610k | 630k | 563.7 | 1.0× | 75 | 1 h | 700k | 0.00 | – | 28.3% | 28.3% | ok | Opportunity |
| 'Beatnik' Small Remote Armor Repairer | t2 | 28.2% | 62.98M | 56.13M | 0.8 | 1.1× | 13 | 1 d | – | 0.00 | – | 28.2% | 28.2% | ok | Opportunity |
| Gatling Pulse Laser I | t2 | 28.1% | 5.91k | 3.33k | 53.0 | 1.8× | 26 | 4 d | 11.99k | 0.00 | 12.00k | 28.1% | 28.1% | ok | Opportunity |
| Sensor Dampening Battery | t2 | 28.1% | 5.25M | 5.07M | 8.8 | 1.0× | 13 | 21 h | 6.00M | 0.00 | 6.50M | 28.1% | 28.1% | ok | Opportunity |
| 'Augmented' Ice Harvesting Drone | t2 | 28.1% | 38.01M | 38.14M | 10.3 | 1.0× | 26 | 2 h | – | 0.00 | – | 28.1% | 28.1% | ok | Opportunity |
| Medium Core Defense Capacitor Safeguard I | everything | 29.5% | 122k | 43.88k | 139.8 | 2.8× | 12 | 14 h | 250k | 0.00 | – | 28.0% | 28.0% | ok | Opportunity |
| Polarized Mega Pulse Laser | t2 | 28.0% | 8.84M | 9.19M | 117.2 | 1.0× | 41 | 9 h | – | 0.00 | – | 28.0% | 28.0% | ok | Opportunity |
| 1MN Afterburner II | t2 | 28.0% | 1.68M | 1.64M | 793.6 | 1.0× | 27 | 4 h | 1.90M | 0.00 | – | 28.0% | 28.0% | ok | Opportunity |
| 'Meditation' Medium Armor Repairer I | t2 | 28.0% | 36.34M | 34.03M | 5.4 | 1.1× | 13 | 9 h | – | 0.00 | – | 28.0% | 28.0% | ok | Opportunity |
| Keres | t2 | 28.0% | 18.86M | 16.05M | 23.6 | 1.2× | 13 | 1 h | 17.20M | 0.13 | – | 28.0% | 28.0% | ok | Opportunity |
| Rapid Repair Charge | t2 | 27.9% | 500.60 | 491.12 | 206,504.9 | 1.0× | 27 | 11 h | – | 0.00 | – | 27.9% | 27.9% | ok | Opportunity |
| Targeting Range Script | t2 | 34.6% | 14.23k | 14.79k | 2,709.6 | 1.0× | 45 | 1 d | 12.80k | 2.44 | 12.80k | 27.9% | 27.9% | ok | Opportunity |
| Standup XL Energy Neutralizer II | t2 | 27.9% | 229M | 215M | 2.3 | 1.1× | 4 | 14 h | – | 0.00 | – | 27.9% | 27.9% | ok | Opportunity |
| Simple Asteroid Mining Crystal Type B II | t2 | 27.8% | 476k | 483k | 3,768.0 | 1.0× | 44 | 12 h | 518k | 0.00 | – | 27.9% | 27.9% | ok | Opportunity |
| Missile Guidance Enhancer II | t2 | 27.9% | 677k | 691k | 575.1 | 1.0× | 72 | 5 h | 800k | 0.00 | – | 27.9% | 27.9% | ok | Opportunity |
| 50000MN Microwarpdrive II | t2 | 27.8% | 247M | 216M | 2.8 | 1.1× | 9 | 7 h | – | 0.00 | – | 27.8% | 27.8% | ok | Opportunity |
| ECCM Script | t2 | 27.7% | 12.77k | 13.06k | 1,602.4 | 1.0× | 12 | 2 d | 12.95k | 0.00 | – | 27.7% | 27.7% | ok | Opportunity |
| Large Hydraulic Bay Thrusters I | everything | 31.3% | 7.16M | 6.00M | 44.5 | 1.2× | 17 | 2 h | 6.00M | 0.13 | – | 27.7% | 27.7% | ok | Opportunity |
| Focused Warp Scrambling Script | t2 | 27.7% | 149k | 105k | 278.1 | 1.4× | 17 | 11 h | – | 0.00 | – | 27.7% | 27.7% | ok | Opportunity |
| Combat Scanner Probe I | t2 | 27.7% | 57.34k | 49.11k | 10,440.2 | 1.2× | 44 | 18 h | 68.45k | 0.00 | – | 27.7% | 27.7% | ok | Opportunity |
| Light Ion Blaster II | t2 | 27.7% | 518k | 532k | 587.5 | 1.0× | 41 | 1 d | 555k | 0.00 | – | 27.7% | 27.7% | ok | Opportunity |
| Active Shielding Charge | t2 | 27.6% | 474.80 | 463.70 | 181,683.7 | 1.0× | 10 | 6 d | 490.00 | 0.00 | – | 27.6% | 27.6% | ok | Opportunity |
| Baryon Exotic Plasma S | t2 | 27.6% | 557.52 | 428.13 | 297,693.6 | 1.3× | 27 | 1 h | 10.10k | 0.00 | – | 27.6% | 27.6% | ok | Opportunity |
| Electronic Superiority Charge | t2 | 27.6% | 499.00 | 547.92 | 92,899.4 | 0.9× | 10 | 1 d | – | 0.00 | – | 27.6% | 27.6% | ok | Opportunity |
| Gram II | t2 | 27.6% | 11.40M | 12.85M | 85.0 | 0.9× | 53 | 0 h | 17.65M | 0.00 | – | 27.6% | 27.6% | ok | Opportunity |
| Explosive Coating I | t2 | 27.5% | 14.52k | 7.56k | 15.7 | 1.9× | 10 | 23 h | 20.00k | 0.00 | 20.00k | 27.5% | 27.5% | ok | Opportunity |
| Medium Drone Durability Enhancer I | everything | 27.9% | 1.47M | 1.43M | 50.4 | 1.0× | 8 | 11 h | 1.84M | 0.00 | – | 27.5% | 27.5% | ok | Opportunity |
| Light Hull Maintenance Bot II | t2 | 27.5% | 398k | 347k | 55.0 | 1.1× | 5 | 3 h | 406k | 0.00 | 490k | 27.5% | 27.5% | ok | Opportunity |
| Low-grade Rapture Delta | everything | 27.3% | 144M | 127M | 4.3 | 1.1× | 19 | 5 d | – | 0.00 | – | 27.4% | 27.4% | ok | Opportunity |
| Large Shield Extender II | t2 | 27.4% | 846k | 840k | 3,969.9 | 1.0× | 79 | 7 h | 1.00M | 0.00 | – | 27.4% | 27.4% | ok | Opportunity |
| 'Wetu' Mobile Depot | t2 | 27.3% | 2.23M | 2.23M | 57.7 | 1.0× | 45 | 10 h | – | 0.00 | – | 27.4% | 27.4% | ok | Opportunity |
| CONCORD Dual Giga Beam Laser | t2 | 27.4% | 500M | 488M | 3.6 | 1.0× | 7 | 8 h | – | 0.00 | – | 27.4% | 27.4% | ok | Opportunity |
| Missile Precision Script | t2 | 32.1% | 13.66k | 14.36k | 2,637.0 | 1.0× | 36 | 3 h | 12.41k | 1.33 | 12.70k | 27.4% | 27.4% | ok | Opportunity |
| Magnetometric-FTL Interlink Communicator | t2 | 27.3% | 101M | 101M | 40.1 | 1.0× | 14 | 1 h | – | 0.00 | – | 27.3% | 27.3% | ok | Opportunity |
| Capital Nuclear Reactor Unit | t2 | 27.2% | 1.47M | 1.48M | 43.0 | 1.0× | 10 | 12 h | – | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Warp Disruption Field Generator I | t2 | 27.2% | 8.65M | 5.99M | 18.9 | 1.4× | 22 | 3 h | – | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Relic Analyzer II | t2 | 27.2% | 889k | 904k | 388.0 | 1.0× | 30 | 0 h | 1.50M | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Ladar-FTL Interlink Communicator | t2 | 27.2% | 104M | 107M | 40.5 | 1.0× | 11 | 3 h | – | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Endurance | t2 | 27.1% | 15.64M | 15.34M | 58.9 | 1.0× | 46 | 3 h | 16.00M | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Improved Cloaking Device II | t2 | 27.1% | 3.32M | 3.28M | 979.2 | 1.0× | 43 | 3 h | 3.50M | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Integrated Sensor Array | t2 | 27.0% | 52.97M | 52.47M | 31.7 | 1.0× | 21 | 13 h | – | 0.00 | – | 27.2% | 27.2% | ok | Opportunity |
| Warp Scrambling Battery | t2 | 27.1% | 5.17M | 5.31M | 8.5 | 1.0× | 24 | 2 d | 5.00M | 0.12 | – | 27.1% | 27.1% | ok | Opportunity |
| Inferno Fury Cruise Missile | t2 | 27.1% | 614.92 | 645.82 | 770,524.6 | 1.0× | 47 | 0 h | 617.00 | 0.00 | – | 27.1% | 27.1% | ok | Opportunity |
| Glorified Gravid Small Energy Nosferatu Mutaplasmid | everything | 25.6% | 9.70M | 8.55M | 0.9 | 1.1× | 7 | 1 d | – | 0.00 | – | 27.1% | 27.1% | ok | Opportunity |
| Ark | t2 | 27.1% | 6.98B | 6.08B | 5.9 | 1.1× | 12 | 1 h | – | 0.00 | – | 27.1% | 27.1% | ok | Opportunity |
| Missile Guidance Computer II | t2 | 27.0% | 874k | 1.05M | 1,346.0 | 0.8× | 111 | 0 h | 1.20M | 0.00 | – | 27.0% | 27.0% | ok | Opportunity |
| Small Capacitor Control Circuit I | everything | 27.8% | 195k | 194k | 674.9 | 1.0× | 19 | 3 h | 500k | 0.00 | – | 27.0% | 27.0% | ok | Opportunity |
| Iridium Charge S | t2 | 27.0% | 11.05 | 9.71 | 430,764.8 | 1.1× | 21 | 4 h | 9.15 | 0.26 | 11.84 | 27.0% | 26.7% | ok | Opportunity |
| Large Hybrid Discharge Elutriation I | everything | 27.0% | 2.60M | 2.61M | 0.2 | 1.0× | 8 | 1 d | – | 0.00 | – | 26.9% | 26.9% | ok | Opportunity |
| Standup Dragonfly I | t2 | 27.3% | 10.98M | 8.97M | 34.0 | 1.2× | 11 | 0 h | – | 0.00 | – | 26.9% | 26.9% | ok | Opportunity |
| Hail M | t2 | 26.9% | 148.80 | 148.98 | 2,805,259.5 | 1.0× | 22 | 1 h | 170.00 | 0.00 | – | 26.9% | 26.9% | ok | Opportunity |
| Large Armor Repairer I | t2 | 26.9% | 215k | 192k | 68.8 | 1.1× | 3 | 11 h | 220k | 0.00 | 300k | 26.9% | 26.9% | ok | Opportunity |
| Scourge Javelin Heavy Assault Missile | t2 | 26.9% | 75.61 | 74.21 | 1,851,142.7 | 1.0× | 19 | 18 h | 80.00 | 0.00 | – | 26.9% | 26.9% | ok | Opportunity |
| Missile Range Disruption Script | t2 | 26.8% | 12.59k | 14.53k | 1,148.6 | 0.9× | 28 | 3 h | 30.36k | 0.00 | 30.36k | 26.8% | 26.8% | ok | Opportunity |
| Nova Heavy Missile | t2 | 26.7% | 55.39 | 60.97 | 1,006,466.6 | 0.9× | 48 | 3 h | 53.41 | 0.00 | 55.44 | 26.7% | 26.7% | ok | Opportunity |
| EM Energized Membrane I | t2 | 26.7% | 198k | 92.27k | 2.5 | 2.1× | 7 | 2 d | 250k | 0.00 | 250k | 26.7% | 26.7% | ok | Opportunity |
| Armor Reinforcement Charge | t2 | 26.7% | 491.91 | 566.41 | 204,066.1 | 0.9× | 18 | 1 h | 530.00 | 0.00 | – | 26.7% | 26.7% | ok | Opportunity |
| Armor EM Resistance Script | t2 | 26.7% | 15.00k | 12.33k | 190.7 | 1.2× | 6 | 10 h | – | 0.00 | – | 26.7% | 26.7% | ok | Opportunity |
| Scan Pinpointing Array I | t2 | 26.7% | 84.89k | 84.94k | 318.9 | 1.0× | 26 | 12 h | 91.00k | 0.00 | 400k | 26.7% | 26.7% | ok | Opportunity |
| 'Guillotine' Thermal Reaper | t2 | 26.6% | 689M | 500M | 0.0 | 1.4× | 3 | 4 d | – | 0.00 | – | 26.6% | 26.6% | ok | Opportunity |
| Nova Fury XL Cruise Missile | t2 | 26.6% | 5.96k | 5.40k | 2,408.4 | 1.1× | 11 | 1 d | – | 0.00 | – | 26.6% | 26.6% | ok | Opportunity |
| Structure Medical Center | t2 | 26.6% | 54.00M | 44.74M | 0.6 | 1.2× | 7 | 1 d | – | 0.00 | – | 26.6% | 26.6% | ok | Opportunity |
| Wasp I | t2 | 26.6% | 115k | 93.29k | 2,217.1 | 1.2× | 37 | 1 h | 160k | 0.00 | 190k | 26.6% | 26.6% | ok | Opportunity |
| Programmable Purification Membrane | t2 | 26.6% | 96.08M | 97.91M | 1.5 | 1.0× | 16 | 4 h | – | 0.00 | – | 26.6% | 26.6% | ok | Opportunity |
| Stasis Webifier II | t2 | 26.6% | 868k | 827k | 1,672.3 | 1.0× | 22 | 0 h | 825k | 0.01 | – | 26.6% | 26.6% | ok | Opportunity |
| Stiletto | t2 | 26.6% | 18.40M | 20.65M | 70.9 | 0.9× | 62 | 1 h | – | 0.00 | – | 26.6% | 26.6% | ok | Opportunity |
| Small Hyperspatial Velocity Optimizer I | everything | 38.2% | 266k | 254k | 1,065.4 | 1.0× | 26 | 2 h | 281k | 0.00 | – | 26.5% | 26.5% | ok | Opportunity |
| Auto-Integrity Preservation Seal | t2 | 26.5% | 52.99k | 56.04k | 166,252.0 | 0.9× | 38 | 1 h | – | 0.00 | – | 26.5% | 26.5% | ok | Opportunity |
| Standup L-Set Basic Small Ship Manufacturing Efficiency I | everything | 26.9% | 4.68B | 2.37B | 0.0 | 2.0× | 3 | 11 h | – | 0.00 | – | 26.5% | 26.5% | ok | Opportunity |
| Optimal Range Disruption Script | t2 | 26.5% | 12.53k | 13.07k | 2,471.0 | 1.0× | 31 | 3 h | 99.98k | 0.00 | – | 26.5% | 26.5% | ok | Opportunity |
| Daredevil | t2 | 26.5% | 99.52M | 97.18M | 37.6 | 1.0× | 19 | 1 h | – | 0.00 | – | 26.5% | 26.5% | ok | Opportunity |
| Phased Plasma M | t2 | 26.6% | 85.64 | 84.19 | 600,722.3 | 1.0× | 32 | 4 h | 85.44 | 4.67 | 85.44 | 26.4% | 26.4% | ok | Opportunity |
| Medium Cargohold Optimization I | everything | 26.7% | 347k | 341k | 514.7 | 1.0× | 16 | 4 h | 350k | 0.00 | – | 26.4% | 26.4% | ok | Opportunity |
| Rapid Torpedo Launcher II | t2 | 26.4% | 204M | 201M | 44.0 | 1.0× | 10 | 1 h | 190M | 0.07 | – | 26.4% | 26.4% | ok | Opportunity |
| Entosis Link II | t2 | 26.1% | 158M | 164M | 8.3 | 1.0× | 21 | 2 d | – | 0.00 | – | 26.4% | 26.4% | ok | Opportunity |
| Capital ACM Compact Armor Repairer | t2 | 26.4% | 105M | 99.87M | 2.0 | 1.0× | 10 | 5 d | – | 0.00 | – | 26.4% | 26.4% | ok | Opportunity |
| Heavy Warp Scrambler II | t2 | 26.2% | 117M | 112M | 5.4 | 1.1× | 16 | 2 h | 120M | 0.00 | – | 26.3% | 26.3% | ok | Opportunity |
| Fernite Carbide Composite Armor Plate | t2 | 26.3% | 6.82k | 5.69k | 215,387.6 | 1.2× | 24 | 0 h | – | 0.00 | – | 26.3% | 26.3% | ok | Opportunity |
| Large Remote Shield Booster I | t2 | 26.3% | 89.96k | 75.09k | 15.5 | 1.2× | 3 | 2 d | 100k | 0.00 | 100k | 26.3% | 26.3% | ok | Opportunity |
| Small Cap Battery I | t2 | 26.3% | 27.46k | 32.41k | 333.6 | 0.8× | 47 | 1 h | 37.50k | 0.00 | – | 26.3% | 26.3% | ok | Opportunity |
| Neutron Blaster Cannon II | t2 | 26.0% | 4.84M | 5.05M | 742.8 | 1.0× | 50 | 0 h | 6.00M | 0.00 | – | 26.3% | 26.3% | ok | Opportunity |
| Capital Remote Capacitor Transmitter II | t2 | 26.2% | 74.73M | 71.91M | 2.3 | 1.0× | 7 | 6 h | – | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Medium Energy Collision Accelerator I | everything | 26.1% | 550k | 547k | 34.3 | 1.0× | 9 | 6 h | – | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Common Moon Mining Crystal Type A II | t2 | 26.2% | 692k | 436k | 115.1 | 1.6× | 31 | 1 h | – | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Cap Recharger I | t2 | 26.2% | 49.19k | 44.40k | 420.4 | 1.1× | 13 | 6 h | 56.11k | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Low-grade Savior Beta | everything | 26.4% | 93.58M | 82.56M | 0.4 | 1.1× | 13 | 6 h | – | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Medium Kinetic Shield Reinforcer I | everything | 26.4% | 159k | 180k | 112.9 | 0.9× | 22 | 0 h | 600k | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| Iridium Charge XL | t2 | 26.2% | 1.15k | 1.04k | 1,620.5 | 1.1× | 11 | 2 d | – | 0.00 | – | 26.2% | 26.2% | ok | Opportunity |
| CONCORD Capital Shield Extender | t2 | 26.1% | 347M | 343M | 19.9 | 1.0× | 42 | 3 h | – | 0.00 | – | 26.1% | 26.1% | ok | Opportunity |
| Small Railgun Battery | t2 | 26.1% | 1.95M | 2.47M | 3.0 | 0.8× | 6 | 4 d | 2.50M | 0.00 | – | 26.1% | 26.1% | ok | Opportunity |
| Large Signal Disruption Amplifier I | everything | 26.1% | 1.30M | 1.32M | 0.0 | 1.0× | 10 | 1 d | – | 0.00 | – | 26.0% | 26.0% | ok | Opportunity |
| Cap Booster 400 | t2 | 26.0% | 6.46k | 6.08k | 25,359.1 | 1.1× | 47 | 1 d | 6.20k | 0.20 | 7.70k | 26.0% | 26.0% | ok | Opportunity |
| Tremor XL | t2 | 26.0% | 1.28k | 1.14k | 2,369.8 | 1.1× | 13 | 1 d | – | 0.00 | – | 26.0% | 26.0% | ok | Opportunity |
| 'Sarissa' Thermal Disruptive Lance | t2 | 26.0% | 159M | 156M | 0.2 | 1.0× | 10 | 6 d | – | 0.00 | – | 26.0% | 26.0% | ok | Opportunity |
| 'Steel Yari' Kinetic Disruptive Lance | t2 | 25.9% | 159M | 143M | 0.2 | 1.1× | 9 | 4 d | – | 0.00 | – | 25.9% | 25.9% | ok | Opportunity |
| Defender Launcher I | t2 | 25.9% | 6.45M | 5.05M | 132.2 | 1.3× | 9 | 1 h | – | 0.00 | – | 25.9% | 25.9% | ok | Opportunity |
| Inferno Auto-Targeting Light Missile I | t2 | 25.9% | 17.81 | 15.86 | 493,733.3 | 1.1× | 29 | 0 h | 15.00 | 0.00 | 21.00 | 25.9% | 25.9% | ok | Opportunity |
| Capital Graviton Reactor Unit | t2 | 25.8% | 1.48M | 1.38M | 238.6 | 1.1× | 10 | 3 h | – | 0.00 | – | 25.8% | 25.8% | ok | Opportunity |
| Standup Capital Shipyard I | t2 | 25.8% | 648M | 612M | 0.8 | 1.1× | 12 | 4 h | – | 0.00 | – | 25.8% | 25.8% | ok | Opportunity |
| Shield Harmonizing Charge | t2 | 25.7% | 461.78 | 445.83 | 303,165.8 | 1.0× | 36 | 18 h | 710.00 | 0.00 | – | 25.7% | 25.7% | ok | Opportunity |
| Mystic S | t2 | 25.7% | 1.05k | 1.05k | 736,395.2 | 1.0× | 14 | 7 h | 5.00k | 0.00 | – | 25.7% | 25.7% | ok | Opportunity |
| Polarized Heavy Pulse Laser | t2 | 25.7% | 2.80M | 2.60M | 41.7 | 1.1× | 22 | 1 d | – | 0.00 | – | 25.7% | 25.7% | ok | Opportunity |
| Radio S | t2 | 25.7% | 3.75k | 4.48k | 509.0 | 0.8× | 46 | 2 h | 5.00k | 0.00 | 5.00k | 25.7% | 25.7% | ok | Opportunity |
| 'Delineative' Warp Scrambler | t2 | 25.6% | 22.19M | 21.53M | 7.0 | 1.0× | 23 | 2 h | – | 0.00 | – | 25.6% | 25.6% | ok | Opportunity |
| Obelisk | t2 | 25.6% | 1.61B | 1.55B | 8.7 | 1.0× | 12 | 2 d | 1.61B | 0.12 | – | 25.6% | 25.6% | ok | Opportunity |
| Warden I | t2 | 25.5% | 258k | 227k | 620.8 | 1.1× | 22 | 2 h | 300k | 0.00 | – | 25.5% | 25.5% | ok | Opportunity |
| Inferno XL Torpedo | t2 | 25.5% | 8.90k | 7.55k | 3,428.7 | 1.2× | 9 | 2 d | – | 0.00 | – | 25.5% | 25.5% | ok | Opportunity |
| Nova XL Torpedo | t2 | 25.5% | 5.50k | 4.57k | 3,997.4 | 1.2× | 8 | 22 h | – | 0.00 | – | 25.5% | 25.5% | ok | Opportunity |
| Athanor | t2 | 25.1% | 708M | 725M | 12.2 | 1.0× | 30 | 1 d | 1.11B | 0.00 | – | 25.4% | 25.4% | ok | Opportunity |
| Small Focused Pulse Laser I | t2 | 25.4% | 33.88k | 41.42k | 326.4 | 0.8× | 30 | 0 h | 51.96k | 0.00 | – | 25.4% | 25.4% | ok | Opportunity |
| Glorified Decayed 10000MN Afterburner Mutaplasmid | everything | 25.5% | 34.07M | 3.00M | 0.2 | 11.3× | 10 | 2 h | – | 0.00 | – | 25.4% | 25.4% | ok | Opportunity |
| Nova Auto-Targeting Cruise Missile I | t2 | 25.4% | 178.56 | 178.13 | 1,598,851.3 | 1.0× | 30 | 1 h | 250.00 | 0.00 | – | 25.4% | 25.4% | ok | Opportunity |
| 425mm AutoCannon I | t2 | 25.3% | 250k | 184k | 70.9 | 1.4× | 7 | 1 d | 300k | 0.00 | – | 25.3% | 25.3% | ok | Opportunity |
| Magnetometric ECM II | t2 | 25.3% | 1.07M | 1.14M | 500.6 | 0.9× | 53 | 4 h | – | 0.00 | – | 25.3% | 25.3% | ok | Opportunity |
| Iridium Charge M | t2 | 25.3% | 42.40 | 29.68 | 385,684.8 | 1.4× | 4 | 8 h | 29.50 | 0.22 | 42.44 | 25.3% | 25.3% | ok | Opportunity |
| Capital Remote Armor Repairer II | t2 | 25.2% | 150M | 132M | 5.1 | 1.1× | 12 | 1 h | – | 0.00 | – | 25.2% | 25.2% | ok | Opportunity |
| Capital Remote Repair Augmentor I | everything | 25.3% | 74.59M | 73.40M | 4.4 | 1.0× | 11 | 3 h | – | 0.00 | – | 25.2% | 25.2% | ok | Opportunity |
| Drone Link Augmentor II | t2 | 25.2% | 900k | 904k | 490.1 | 1.0× | 90 | 0 h | 906k | 0.00 | – | 25.2% | 25.2% | ok | Opportunity |
| Standup Anticapital Missile Launcher I | t2 | 25.1% | 50.84M | 43.83M | 3.7 | 1.2× | 14 | 0 h | – | 0.00 | – | 25.1% | 25.1% | ok | Opportunity |
| R.Db - Boundless Creations | t2 | 25.1% | 1.38k | 508.13 | 879.4 | 2.7× | 15 | 17 h | – | 0.00 | – | 25.1% | 25.1% | ok | Opportunity |
| Large Particle Dispersion Augmentor I | everything | 25.1% | 1,000k | 1.00M | 2.5 | 1.0× | 6 | 5 d | – | 0.00 | – | 25.1% | 25.1% | ok | Opportunity |
| SCARAB Breacher Pod S | t2 | 25.1% | 102k | 62.03k | 5,613.4 | 1.7× | 14 | 0 h | – | 0.00 | – | 25.0% | 25.0% | ok | Opportunity |
| Standup Point Defense Battery II | t2 | 25.0% | 372M | 359M | 1.9 | 1.0× | 12 | 3 h | – | 0.00 | – | 25.0% | 25.0% | ok | Opportunity |
| Khanid Navy Rocket Launcher | t2 | 95.1% | 3.90B | – | 0.0 | – | 1 | 55 d | – | – | – | 95.1% | 95.1% | thin, stale | Noise (rule 2) |
| Miasmos Quafe Ultramarine Edition | t2 | 95.1% | 149B | – | 0.0 | – | 1 | 21 d | – | – | – | 95.1% | 95.1% | thin, stale | Noise (rule 2) |
| Domination Signature Radius Suppressor | t2 | 95.1% | 2.40B | 2.32B | 0.1 | 1.0× | 1 | 18 d | – | 0.00 | – | 95.1% | 95.1% | thin, stale | Noise (rule 2) |
| Khanid Navy Stasis Webifier | t2 | 95.1% | 300M | 298M | 0.1 | 1.0× | 1 | 33 d | – | 0.00 | – | 95.1% | 95.1% | thin, stale | Noise (rule 2) |
| Imperial Navy Medium EMP Smartbomb | t2 | 95.1% | 498M | 90.63M | 0.1 | 5.5× | 2 | 3 d | – | 0.00 | – | 95.1% | 95.1% | thin | Noise (rule 2) |
| Xarasier Medium Ancillary Armor Repairer | t2 | 95.1% | 423M | 396M | 0.8 | 1.1× | 9 | 27 d | – | 0.00 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Tahron's Custom Heat Sink | t2 | 95.1% | 200M | – | 0.0 | – | 2 | 22 d | – | – | – | 95.1% | 95.1% | thin, stale | Noise (rule 2) |
| Ammatar Navy Heat Sink | t2 | 95.1% | 150M | 112M | 1.6 | 1.3× | 9 | 44 d | – | 0.00 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Khanid Navy Ballistic Control System | t2 | 95.1% | 300M | 188M | 0.2 | 1.6× | 2 | 5 d | – | 0.00 | – | 95.1% | 95.1% | thin | Noise (rule 2) |
| Republic Fleet Rocket Launcher | t2 | 95.1% | 22.19M | 21.47M | 4.2 | 1.0× | 8 | 11 d | – | 0.00 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Federation Navy Medium Plasma Smartbomb | t2 | 95.1% | 200M | 127M | 0.5 | 1.6× | 2 | 2 h | – | 0.00 | – | 95.1% | 95.1% | thin | Noise (rule 2) |
| Caldari Navy Ballistic Control System | t2 | 95.1% | 140M | 135M | 232.9 | 1.0× | 17 | 10 d | 140M | 0.00 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Civilian Expanded Cargohold | t2 | 95.1% | 1.00M | 289k | 1.4 | 3.5× | 2 | 2 d | – | 0.00 | – | 95.1% | 95.1% | thin | Noise (rule 2) |
| Ammatar Navy Medium Capacitor Booster | t2 | 95.1% | 79.90M | 40.33M | 0.2 | 2.0× | 4 | 13 d | – | 0.00 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Imperial Navy Medium Energy Neutralizer | t2 | 95.1% | 210M | 111M | 0.4 | 1.9× | 1 | 3 h | – | 0.00 | – | 95.1% | 95.1% | thin | Noise (rule 2) |
| Republic Fleet Warp Scrambler | t2 | 95.1% | 112M | 106M | 12.4 | 1.1× | 14 | 21 d | 110M | 0.08 | – | 95.1% | 95.1% | stale | Noise (rule 2) |
| Kaatara's Custom Magnetic Field Stabilizer | t2 | 95.0% | 65.00M | 64.70M | 0.0 | 1.0× | 3 | 68 d | – | 0.00 | – | 95.0% | 95.0% | stale | Noise (rule 2) |
| Caldari Navy Rapid Heavy Missile Launcher | t2 | 95.0% | 66.20M | 66.12M | 27.8 | 1.0× | 15 | 18 d | – | 0.00 | – | 95.0% | 95.0% | stale | Noise (rule 2) |
| Federation Navy 200mm Railgun | t2 | 94.9% | 79.99M | 88.26M | 0.4 | 0.9× | 4 | 8 d | – | 0.00 | – | 94.9% | 94.9% | stale | Noise (rule 2) |
| Ammatar Navy Heavy Capacitor Booster | t2 | 94.8% | 39.95M | 30.42M | 1.0 | 1.3× | 5 | 48 d | – | 0.00 | – | 94.8% | 94.8% | stale | Noise (rule 2) |
| N-1 Neon Type Rocket Bay | t2 | 94.8% | 29.89M | 8.53M | 1.1 | 3.5× | 3 | 8 d | – | 0.00 | – | 94.8% | 94.8% | stale | Noise (rule 2) |
| Mutadaptive Construction Component | everything | 94.5% | 5.00B | – | 0.0 | – | 1 | 18 d | – | – | – | 94.5% | 94.5% | thin, stale | Noise (rule 2) |
| Xarasier Capital Ancillary Armor Repairer | t2 | 94.5% | 8.69B | – | 0.0 | – | 2 | 30 d | – | – | – | 94.5% | 94.5% | thin, stale | Noise (rule 2) |
| 250mm Light 'Jolt' Artillery I | t2 | 94.5% | 16.80M | 16.82M | 0.2 | 1.0× | 4 | 9 d | – | 0.00 | – | 94.5% | 94.5% | stale | Noise (rule 2) |
| Civilian Explosive Shield Hardener | t2 | 94.3% | 180k | 46.69k | 2.7 | 3.9× | 1 | 23 d | 200k | 0.00 | 200k | 94.3% | 94.3% | thin, stale | Noise (rule 2) |
| Shadow Small Railgun Battery | t2 | 94.3% | 192M | 38.00M | 0.3 | 5.0× | 3 | 13 d | – | 0.00 | – | 94.3% | 94.3% | stale | Noise (rule 2) |
| Republic Fleet Kinetic Coating | t2 | 94.1% | 1.00M | 460k | 1.0 | 2.2× | 3 | 11 d | – | 0.00 | – | 94.1% | 94.1% | stale | Noise (rule 2) |
| Federation Navy Thermal Coating | t2 | 94.1% | 1.00M | 437k | 5.2 | 2.3× | 2 | 12 d | – | 0.00 | – | 94.1% | 94.1% | thin, stale | Noise (rule 2) |
| SlamBolt Condenser Pack M | t2 | 93.8% | 30.00k | 24.95k | 2,814.4 | 1.2× | 10 | 18 d | – | 0.00 | – | 93.8% | 93.8% | stale | Noise (rule 2) |
| Capital Projectile Locus Coordinator I | everything | 93.6% | 300M | – | 0.0 | – | 2 | 21 d | – | – | – | 93.6% | 93.6% | thin, stale | Noise (rule 2) |
| GalvaSurge Condenser Pack S | t2 | 93.6% | 12.80k | 12.31k | 4,395.8 | 1.0× | 16 | 28 d | – | 0.00 | – | 93.6% | 93.6% | stale | Noise (rule 2) |
| Glorified Unstable Medium Armor Repairer Mutaplasmid | everything | 93.5% | 950M | 653M | 0.6 | 1.5× | 2 | 12 h | – | 0.00 | – | 93.5% | 93.5% | thin | Noise (rule 2) |
| 'Gauntlet' Small Focused Beam Laser I | t2 | 93.5% | 14.20M | 14.28M | 0.0 | 1.0× | 6 | 8 d | – | 0.00 | – | 93.5% | 93.5% | stale | Noise (rule 2) |
| Capital Particle Dispersion Augmentor I | everything | 93.5% | 220M | – | 0.0 | – | 1 | 71 d | – | – | – | 93.5% | 93.5% | thin, stale | Noise (rule 2) |
| Federation Navy 350mm Railgun | t2 | 93.5% | 98.36M | 37.40M | 0.3 | 2.6× | 1 | 14 d | – | 0.00 | – | 93.5% | 93.5% | thin, stale | Noise (rule 2) |
| SlamBolt Condenser Pack L | t2 | 93.3% | 32.10k | 31.90k | 1,392.6 | 1.0× | 2 | 3 d | – | 0.00 | – | 93.3% | 93.3% | thin | Noise (rule 2) |
| BlastShot Condenser Pack M | t2 | 93.2% | 19.80k | 17.29k | 40,588.0 | 1.1× | 12 | 30 d | – | 0.00 | – | 93.2% | 93.2% | stale | Noise (rule 2) |
| GalvaSurge Condenser Pack L | t2 | 93.1% | 29.00k | 29.05k | 7,260.4 | 1.0× | 11 | 10 d | – | 0.00 | – | 93.1% | 93.1% | stale | Noise (rule 2) |
| Shadow Warp Scrambling Battery | t2 | 92.5% | 145M | 39.32M | 0.9 | 3.7× | 2 | 8 d | – | 0.00 | – | 92.5% | 92.5% | thin, stale | Noise (rule 2) |
| Glorified Unstable 500MN Microwarpdrive Mutaplasmid | everything | 91.8% | 1.44B | 1.20B | 1.2 | 1.2× | 3 | 12 d | – | 0.00 | – | 92.4% | 92.4% | stale | Noise (rule 2) |
| Stellar Transmuter Datacore | everything | 92.3% | 100M | – | 0.0 | – | 1 | 41 d | – | – | – | 92.3% | 92.3% | thin, stale | Noise (rule 2) |
| Glorified Unstable Capital Energy Neutralizer Mutaplasmid | everything | 92.0% | 36.63B | – | 0.0 | – | 2 | 13 d | – | – | – | 92.0% | 92.0% | thin, stale | Noise (rule 2) |
| Affirmative. Modified Entosis Link | t2 | 92.0% | 969M | – | 0.0 | – | 5 | 14 d | – | – | – | 92.0% | 92.0% | stale | Noise (rule 2) |
| Glorified Unstable Medium Energy Nosferatu Mutaplasmid | everything | 91.6% | 226M | 230M | 0.6 | 1.0× | 20 | 8 d | – | 0.00 | – | 92.0% | 92.0% | stale | Noise (rule 2) |
| Caldari Navy 350mm Railgun | t2 | 91.9% | 50.00M | 55.33M | 0.6 | 0.9× | 2 | 2 d | – | 0.00 | – | 91.9% | 91.9% | thin | Noise (rule 2) |
| Medium 'Canyon' Shield Extender | t2 | 91.9% | 16.50M | 14.13M | 11.1 | 1.2× | 9 | 30 d | – | 0.00 | – | 91.9% | 91.9% | stale | Noise (rule 2) |
| Glorified Unstable Medium Armor Plate Mutaplasmid | everything | 91.8% | 400M | 375M | 1.2 | 1.1× | 6 | 14 d | – | 0.00 | – | 91.8% | 91.8% | stale | Noise (rule 2) |
| Dark Blood Medium Beam Laser Battery | t2 | 91.8% | 98.00M | – | 0.0 | – | 4 | 10 d | – | – | – | 91.8% | 91.8% | stale | Noise (rule 2) |
| Glorified Unstable 10MN Afterburner Mutaplasmid | everything | 91.2% | 1.00B | 824M | 1.8 | 1.2× | 1 | 6 h | – | 0.00 | – | 91.7% | 91.7% | thin | Noise (rule 2) |
| Dark Blood Small Pulse Laser Battery | t2 | 91.6% | 44.60M | 29.78M | 0.4 | 1.5× | 4 | 11 d | – | 0.00 | – | 91.6% | 91.6% | stale | Noise (rule 2) |
| Noir. Modified Entosis Link | t2 | 91.4% | 800M | – | 0.0 | – | 2 | 26 d | – | – | – | 91.4% | 91.4% | thin, stale | Noise (rule 2) |
| Capital Engine Thermal Shielding I | everything | 91.1% | 100M | – | 0.0 | – | 1 | 12 d | – | – | – | 91.1% | 91.1% | thin, stale | Noise (rule 2) |
| Shadow Control Tower Small | t2 | 91.0% | 2.50B | – | 0.0 | – | 1 | 16 d | – | – | – | 91.0% | 91.0% | thin, stale | Noise (rule 2) |
| True Sansha Large Beam Laser Battery | t2 | 90.9% | 175M | – | 0.0 | – | 5 | 10 d | – | – | – | 90.9% | 90.9% | stale | Noise (rule 2) |
| Shadow Warp Disruption Battery | t2 | 90.7% | 87.50M | 78.61M | 0.7 | 1.1× | 4 | 20 d | – | 0.00 | – | 90.7% | 90.7% | stale | Noise (rule 2) |
| Glorified Unstable 10000MN Afterburner Mutaplasmid | everything | 90.7% | 8.50B | – | 0.0 | – | 1 | 30 d | – | – | – | 90.7% | 90.7% | thin, stale | Noise (rule 2) |
| Capital Rocket Fuel Cache Partition I | everything | 90.7% | 547M | 139M | 0.2 | 3.9× | 1 | 42 d | – | 0.00 | – | 90.7% | 90.7% | thin, stale | Noise (rule 2) |
| Nocxium Prospecting Array 1 | t2 | 90.6% | 750M | 71.00M | 0.1 | 10.6× | 1 | 14 d | – | 0.00 | – | 90.6% | 90.6% | thin, stale | Noise (rule 2) |
| Shadow Serpentis Heavy Warp Disruptor | t2 | 90.5% | 1.90B | 874M | 0.1 | 2.2× | 1 | 4 d | – | 0.00 | – | 90.5% | 90.5% | thin | Noise (rule 2) |
| Imperial Navy Kinetic Armor Hardener | t2 | 90.3% | 11.99M | 16.18M | 8.6 | 0.7× | 22 | 7 d | – | 0.00 | – | 90.3% | 90.3% | stale | Noise (rule 2) |
| True Sansha Small Beam Laser Battery | t2 | 90.1% | 44.49M | 5.02M | 0.1 | 8.9× | 6 | 10 d | – | 0.00 | – | 90.1% | 90.1% | stale | Noise (rule 2) |
| Angel Small AutoCannon Battery | t2 | 90.0% | 29.29M | – | 0.0 | – | 5 | 7 d | 30.00M | – | 30.00M | 90.0% | 90.0% | stale | Noise (rule 2) |
| Domination Large Artillery Battery | t2 | 89.7% | 153M | 181M | 0.6 | 0.8× | 4 | 7 d | – | 0.00 | – | 89.7% | 89.7% | stale | Noise (rule 2) |
| Angel Control Tower Medium | t2 | 89.7% | 4.00B | – | 0.0 | – | 2 | 9 d | – | – | – | 89.7% | 89.7% | thin, stale | Noise (rule 2) |
| Glorified Gravid 10000MN Afterburner Mutaplasmid | everything | 89.2% | 1.49B | – | 0.0 | – | 3 | 13 d | – | – | – | 89.2% | 89.2% | stale | Noise (rule 2) |
| Blood Small Pulse Laser Battery | t2 | 88.3% | 22.89M | – | 0.0 | – | 8 | 8 d | – | – | – | 88.3% | 88.3% | stale | Noise (rule 2) |
| Domination Control Tower Small | t2 | 88.2% | 1.49B | – | 0.0 | – | 3 | 10 d | – | – | – | 88.2% | 88.2% | stale | Noise (rule 2) |
| Capital Warp Core Optimizer I | everything | 88.2% | 350M | – | 0.0 | – | 1 | 71 d | – | – | – | 88.2% | 88.2% | thin, stale | Noise (rule 2) |
| Glorified Decayed Vorton Tuning System Mutaplasmid | everything | 86.6% | 129M | 113M | 0.4 | 1.1× | 4 | 13 d | – | 0.00 | – | 88.1% | 88.1% | stale | Noise (rule 2) |
| Federation Navy Siren | t2 | 88.0% | 180M | 120M | 0.3 | 1.5× | 1 | 18 d | – | 0.00 | – | 88.0% | 88.0% | thin, stale | Noise (rule 2) |
| Domination Medium Artillery Battery | t2 | 88.0% | 50.00M | 42.53M | 0.5 | 1.2× | 1 | 28 d | – | 0.00 | – | 88.0% | 88.0% | thin, stale | Noise (rule 2) |
| Capital Gravity Capacitor Upgrade I | everything | 87.8% | 45.00M | – | 0.0 | – | 1 | 33 d | – | – | – | 87.8% | 87.8% | thin, stale | Noise (rule 2) |
| Serpentis Sensor Dampening Battery | t2 | 87.4% | 49.75M | – | 0.0 | – | 4 | 35 d | – | – | – | 87.4% | 87.4% | stale | Noise (rule 2) |
| Nocxium Prospecting Array 2 | t2 | 86.8% | 750M | 29.02M | 0.0 | 25.8× | 1 | 14 d | – | 0.00 | – | 86.8% | 86.8% | thin, stale | Noise (rule 2) |
| Sansha Small Pulse Laser Battery | t2 | 86.7% | 18.50M | – | 0.0 | – | 6 | 14 d | – | – | – | 86.7% | 86.7% | stale | Noise (rule 2) |
| Pandemic SPHERE Modified Entosis Link | t2 | 86.5% | 348M | – | 0.0 | – | 4 | 8 d | – | – | – | 86.5% | 86.5% | stale | Noise (rule 2) |
| Capital Inverted Signal Field Projector I | everything | 86.4% | 49.57M | – | 0.0 | – | 1 | 54 d | – | – | – | 86.4% | 86.4% | thin, stale | Noise (rule 2) |
| Angel Control Tower Small | t2 | 85.9% | 1.10B | – | 0.0 | – | 2 | 46 d | – | – | – | 85.9% | 85.9% | thin, stale | Noise (rule 2) |
| Capital Algid Energy Administrations Unit I | everything | 85.8% | 80.01M | – | 0.0 | – | 1 | 63 d | – | – | – | 85.8% | 85.8% | thin, stale | Noise (rule 2) |
| Serpentis Medium Railgun Battery | t2 | 85.4% | 33.00M | 29.26M | 0.1 | 1.1× | 2 | 1 d | – | 0.00 | – | 85.4% | 85.4% | thin | Noise (rule 2) |
| Dread Guristas Torpedo Battery | t2 | 84.4% | 30.00M | – | 0.0 | – | 6 | 34 d | – | – | – | 84.4% | 84.4% | stale | Noise (rule 2) |
| Shadow Serpentis Triple Neutron Blaster Cannon | t2 | 84.4% | 1.98B | 682M | 0.4 | 2.9× | 1 | 3 d | – | 0.00 | – | 84.4% | 84.4% | thin | Noise (rule 2) |
| Glorified Unstable Capital Ancillary Armor Repairer Mutaplasmid | everything | 84.2% | 15.10B | – | 0.0 | – | 1 | 30 d | – | – | – | 84.2% | 84.2% | thin, stale | Noise (rule 2) |
| Glorified Unstable Small Ancillary Armor Repairer Mutaplasmid | everything | 84.1% | 420M | 348M | 0.4 | 1.2× | 6 | 14 d | – | 0.00 | – | 84.1% | 84.1% | stale | Noise (rule 2) |
| Supercapital Construction Facilities | t2 | 83.9% | 470M | – | 0.0 | – | 3 | 8 d | – | – | – | 83.9% | 83.9% | stale | Noise (rule 2) |
| 'Basic' Thermal Energized Membrane | t2 | 83.2% | 499k | 115k | 0.7 | 4.3× | 9 | 11 d | – | 0.00 | – | 83.2% | 83.2% | stale | Noise (rule 2) |
| Blood Medium Beam Laser Battery | t2 | 83.2% | 27.66M | 1.00M | 0.1 | 27.7× | 3 | 34 d | – | 0.00 | – | 83.2% | 83.2% | stale | Noise (rule 2) |
| Dark Blood Energy Neutralizing Battery | t2 | 82.8% | 23.46M | 22.01M | 0.4 | 1.1× | 9 | 8 d | – | 0.00 | – | 82.8% | 82.8% | stale | Noise (rule 2) |
| Domination Heavy Warp Scrambler | t2 | 82.8% | 751M | 604M | 0.8 | 1.2× | 11 | 31 d | – | 0.00 | – | 82.8% | 82.8% | stale | Noise (rule 2) |
| Spectre Fleet's Modified Entosis Link | t2 | 82.6% | 240M | – | 0.0 | – | 2 | 19 d | – | – | – | 82.6% | 82.6% | thin, stale | Noise (rule 2) |
| Capital Hybrid Ambit Extension I | everything | 82.5% | 195M | – | 0.0 | – | 2 | 15 d | – | – | – | 82.5% | 82.5% | thin, stale | Noise (rule 2) |
| Capital Hybrid Discharge Elutriation I | everything | 82.4% | 69.99M | – | 0.0 | – | 3 | 9 d | – | – | – | 82.4% | 82.4% | stale | Noise (rule 2) |
| Dark Blood Control Tower Small | t2 | 82.2% | 800M | 250M | 0.0 | 3.2× | 2 | 8 d | – | 0.00 | – | 82.2% | 82.2% | thin, stale | Noise (rule 2) |
| Capital Energy Ambit Extension I | everything | 81.5% | 45.00M | 26.00M | 0.1 | 1.7× | 1 | 80 d | – | 0.00 | – | 81.5% | 81.5% | thin, stale | Noise (rule 2) |
| Isogen Prospecting Array 1 | t2 | 81.5% | 250M | 23.80M | 0.1 | 10.5× | 1 | 14 d | – | 0.00 | – | 81.5% | 81.5% | thin, stale | Noise (rule 2) |
| True Sansha Control Tower | t2 | 80.6% | 2.99B | 2.88B | 0.1 | 1.0× | 2 | 16 d | – | 0.00 | – | 80.6% | 80.6% | thin, stale | Noise (rule 2) |
| Glorified Gravid 5MN Microwarpdrive Mutaplasmid | everything | 75.3% | 50.01M | 39.21M | 3.1 | 1.3× | 1 | 3 h | – | 0.00 | – | 80.5% | 80.5% | thin | Noise (rule 2) |
| Serpentis Large Blaster Battery | t2 | 80.1% | 34.95M | – | 0.0 | – | 4 | 12 d | 37.54M | – | 37.54M | 80.1% | 80.1% | stale | Noise (rule 2) |
| Blood Large Beam Laser Battery | t2 | 79.9% | 49.00M | – | 0.0 | – | 2 | 1 d | – | – | – | 79.9% | 79.9% | thin | Noise (rule 2) |
| Blood Energy Neutralizing Battery | t2 | 79.9% | 18.92M | 18.89M | 0.0 | 1.0× | 2 | 15 d | – | 0.00 | – | 79.9% | 79.9% | thin, stale | Noise (rule 2) |
| Serpentis Small Blaster Battery | t2 | 79.4% | 10.00M | – | 0.0 | – | 1 | 11 d | – | – | – | 79.4% | 79.4% | thin, stale | Noise (rule 2) |
| Small 'Settler' Shield Booster | t2 | 78.7% | 1.02M | 607k | 6.7 | 1.7× | 1 | 43 d | – | 0.00 | – | 78.7% | 78.7% | thin, stale | Noise (rule 2) |
| 'Gambler' Ladar ECM | t2 | 78.5% | 22.21M | 5.47M | 3.7 | 4.1× | 2 | 13 h | – | 0.00 | – | 78.5% | 78.5% | thin | Noise (rule 2) |
| Glorified Unstable Large Cap Battery Mutaplasmid | everything | 75.9% | 1.50B | 1.00B | 2.1 | 1.5× | 18 | 22 d | – | 0.00 | – | 78.1% | 78.1% | stale | Noise (rule 2) |
| Shadow Serpentis Dual 1000mm Railgun | t2 | 77.9% | 1,000M | 750M | 0.1 | 1.3× | 2 | 9 d | – | 0.00 | – | 77.9% | 77.9% | thin, stale | Noise (rule 2) |
| Glorified Gravid Capital Energy Nosferatu Mutaplasmid | everything | 77.8% | 620M | – | 0.0 | – | 1 | 33 d | – | – | – | 77.8% | 77.8% | thin, stale | Noise (rule 2) |
| True Sansha Capital Shield Extender | t2 | 77.6% | 500M | – | 0.0 | – | 7 | 25 d | – | – | – | 77.6% | 77.6% | stale | Noise (rule 2) |
| Scout Scoped Quad 3500mm Siege Artillery | t2 | 77.5% | 177M | 147M | 0.1 | 1.2× | 2 | 27 d | – | 0.00 | – | 77.5% | 77.5% | thin, stale | Noise (rule 2) |
| Capital Projectile Collision Accelerator I | everything | 77.4% | 36.99M | 15.86M | 0.6 | 2.3× | 2 | 17 h | – | 0.00 | – | 77.2% | 77.2% | thin | Noise (rule 2) |
| Serpentis Control Tower Medium | t2 | 77.2% | 1.19B | 1.19B | 0.1 | 1.0× | 1 | 24 d | – | 0.00 | – | 77.2% | 77.2% | thin, stale | Noise (rule 2) |
| Dread Guristas XL Torpedo Battery | t2 | 77.1% | 38.30M | 33.12M | 0.2 | 1.2× | 8 | 9 d | – | 0.00 | – | 77.1% | 77.1% | stale | Noise (rule 2) |
| Blood Large Pulse Laser Battery | t2 | 76.7% | 30.00M | – | 0.0 | – | 1 | 11 d | – | – | – | 76.7% | 76.7% | thin, stale | Noise (rule 2) |
| Sansha Large Pulse Laser Battery | t2 | 76.6% | 29.90M | – | 0.0 | – | 2 | 3 d | – | – | – | 76.6% | 76.6% | thin | Noise (rule 2) |
| Serpentis Small Railgun Battery | t2 | 76.6% | 8.50M | – | 0.0 | – | 1 | 11 d | – | – | – | 76.6% | 76.6% | thin, stale | Noise (rule 2) |
| Gallium Ample Quad 3500mm Siege Artillery | t2 | 76.6% | 165M | – | 0.0 | – | 2 | 27 d | – | – | – | 76.6% | 76.6% | thin, stale | Noise (rule 2) |
| Dark Blood Capital Remote Armor Repairer | t2 | 76.4% | 650M | – | 0.0 | – | 4 | 10 d | – | – | – | 76.4% | 76.4% | stale | Noise (rule 2) |
| Capital Polycarbon Engine Housing I | everything | 76.3% | 29.99M | – | 0.0 | – | 2 | 20 d | – | – | – | 76.3% | 76.3% | thin, stale | Noise (rule 2) |
| Synthetic Hull Conversion Reinforced Bulkheads | t2 | 76.0% | 87.79M | 79.44M | 0.5 | 1.1× | 2 | 88 d | – | 0.00 | – | 76.0% | 76.0% | thin, stale | Noise (rule 2) |
| Glorified Exigent Heavy Drone Projection Mutaplasmid | everything | 75.7% | 87.00M | 58.36M | 0.3 | 1.5× | 9 | 12 d | – | 0.00 | – | 75.7% | 75.7% | stale | Noise (rule 2) |
| Serpentis Warp Disruption Battery | t2 | 75.6% | 19.72M | 17.21M | 0.1 | 1.1× | 10 | 10 d | – | 0.00 | – | 75.6% | 75.6% | stale | Noise (rule 2) |
| Shadow Large Railgun Battery | t2 | 75.6% | 41.96M | – | 0.0 | – | 5 | 46 d | – | – | – | 75.6% | 75.6% | stale | Noise (rule 2) |
| Glorified Gravid Heavy Warp Scrambler Mutaplasmid | everything | 75.5% | 550M | – | 0.0 | – | 1 | 85 d | – | – | – | 75.5% | 75.5% | thin, stale | Noise (rule 2) |
| Glorified Gravid Capital Energy Neutralizer Mutaplasmid | everything | 74.9% | 790M | – | 0.0 | – | 2 | 27 d | – | – | – | 74.9% | 74.9% | thin, stale | Noise (rule 2) |
| Carbide Compact Dual 1000mm Railgun | t2 | 74.8% | 248M | – | 0.0 | – | 2 | 15 d | – | – | – | 74.8% | 74.8% | thin, stale | Noise (rule 2) |
| Tritanium Prospecting Array 2 | t2 | 74.8% | 305M | 75.50M | 0.0 | 4.0× | 4 | 11 d | – | 0.00 | – | 74.8% | 74.8% | stale | Noise (rule 2) |
| Glorified Gravid 50000MN Microwarpdrive Mutaplasmid | everything | 74.7% | 750M | – | 0.0 | – | 2 | 4 d | – | – | – | 74.7% | 74.7% | thin | Noise (rule 2) |
| Serpentis Control Tower Small | t2 | 74.7% | 500M | – | 0.0 | – | 3 | 10 d | – | – | – | 74.7% | 74.7% | stale | Noise (rule 2) |
| Isogen Prospecting Array 2 | t2 | 74.4% | 299M | 226M | 0.1 | 1.3× | 2 | 55 d | – | 0.00 | – | 74.4% | 74.4% | thin, stale | Noise (rule 2) |
| Serpentis Large Railgun Battery | t2 | 73.9% | 38.74M | – | 0.0 | – | 4 | 16 d | – | – | – | 73.9% | 73.9% | stale | Noise (rule 2) |
| Inquest 'Hedone' Entanglement Optimizer WS-803 | everything | 73.9% | 8.75B | – | 0.0 | – | 4 | 25 d | – | – | – | 73.9% | 73.9% | stale | Noise (rule 2) |
| Sisters Capital Emergency Hull Energizer | t2 | 73.7% | 326M | 317M | 0.1 | 1.0× | 8 | 12 d | – | 0.00 | – | 73.7% | 73.7% | stale | Noise (rule 2) |
| Power Monitoring Division 1 | t2 | 72.5% | 297M | 233M | 0.3 | 1.3× | 2 | 5 d | – | 0.00 | – | 72.5% | 72.5% | thin | Noise (rule 2) |
| Blood Small Beam Laser Battery | t2 | 71.7% | 9.50M | – | 0.0 | – | 3 | 8 d | – | – | – | 71.7% | 71.7% | stale | Noise (rule 2) |
| Capital Core Defense Charge Economizer I | everything | 71.4% | 9.99M | 0.01 | 0.0 | 999000000.0× | 3 | 28 d | – | 0.00 | – | 71.4% | 71.4% | stale | Noise (rule 2) |
| Sansha Control Tower | t2 | 71.0% | 1.77B | 1.77B | 0.0 | 1.0× | 3 | 14 d | – | 0.00 | – | 71.0% | 71.0% | stale | Noise (rule 2) |
| Capital Projectile Burst Aerator I | everything | 71.0% | 24.99M | 24.99M | 0.4 | 1.0× | 4 | 17 d | – | 0.00 | – | 71.0% | 71.0% | stale | Noise (rule 2) |
| True Sansha Capital Flex Shield Hardener | t2 | 70.7% | 255M | 178M | 0.2 | 1.4× | 7 | 21 d | – | 0.00 | – | 70.7% | 70.7% | stale | Noise (rule 2) |
| Megacyte Prospecting Array 2 | t2 | 70.3% | 250M | 124M | 0.1 | 2.0× | 2 | 12 d | – | 0.00 | – | 70.3% | 70.3% | thin, stale | Noise (rule 2) |
| Pyerite Prospecting Array 3 | t2 | 70.3% | 499M | 499M | 0.1 | 1.0× | 2 | 16 d | – | 0.00 | – | 70.3% | 70.3% | thin, stale | Noise (rule 2) |
| Capital Drone Scope Chip I | everything | 70.2% | 70.00M | – | 0.0 | – | 1 | 12 d | – | – | – | 70.2% | 70.2% | thin, stale | Noise (rule 2) |
| Guristas Spatial Destabilization Battery | t2 | 70.1% | 15.00M | – | 0.0 | – | 2 | 7 d | – | – | – | 70.1% | 70.1% | thin, stale | Noise (rule 2) |
| Capital Hull Repairer I | t2 | 69.9% | 140M | 140M | 0.0 | 1.0× | 3 | 24 d | – | 0.00 | – | 69.9% | 69.9% | stale | Noise (rule 2) |
| Guristas Phase Inversion Battery | t2 | 69.7% | 15.00M | – | 0.0 | – | 5 | 7 d | – | – | – | 69.7% | 69.7% | stale | Noise (rule 2) |
| Standup Co-Processor Array II | t2 | 69.4% | 140M | 80.85M | 1.1 | 1.7× | 2 | 5 d | – | 0.00 | – | 69.4% | 69.4% | thin | Noise (rule 2) |
| Standup Weapon Disruption Burst Projector | t2 | 69.0% | 425M | 196M | 0.1 | 2.2× | 1 | 17 d | – | 0.00 | – | 69.0% | 69.0% | thin, stale | Noise (rule 2) |
| Standup Equite II | t2 | 68.9% | 31.08M | 21.47M | 3.6 | 1.4× | 2 | 2 d | – | 0.00 | – | 68.9% | 68.9% | thin | Noise (rule 2) |
| Capital Drone Speed Augmentor I | everything | 68.9% | 69.00M | 48.89M | 0.3 | 1.4× | 1 | 11 d | – | 0.00 | – | 68.9% | 68.9% | thin, stale | Noise (rule 2) |
| Small Particle Dispersion Projector I | everything | 67.5% | 93.99k | 67.06k | 291.2 | 1.4× | 2 | 6 h | 48.10M | 0.00 | – | 67.8% | 67.8% | thin | Noise (rule 2) |
| Isogen Prospecting Array 3 | t2 | 67.5% | 449M | 448M | 0.1 | 1.0× | 2 | 6 d | – | 0.00 | – | 67.5% | 67.5% | thin | Noise (rule 2) |
| Genetic Lock Preserver | t2 | 67.3% | 10.00M | 4.89M | 57.1 | 2.0× | 1 | 1 d | – | 0.00 | – | 67.3% | 67.3% | thin | Noise (rule 2) |
| Guristas Control Tower | t2 | 67.0% | 1.50B | 1.00B | 0.1 | 1.5× | 4 | 9 d | – | 0.00 | – | 67.0% | 67.0% | stale | Noise (rule 2) |
| 'Prospector' EM Shield Amplifier | t2 | 66.6% | 15.00M | 7.40M | 4.4 | 2.0× | 2 | 16 h | – | 0.00 | – | 66.6% | 66.6% | thin | Noise (rule 2) |
| Large Compact Vorton Projector | t2 | 66.3% | 1.86B | – | 0.0 | – | 1 | 35 d | – | – | – | 66.3% | 66.3% | thin, stale | Noise (rule 2) |
| Glorified Gravid Capital Armor Repairer Mutaplasmid | everything | 66.3% | 1.55B | 1.30B | 0.2 | 1.2× | 1 | 5 d | – | 0.00 | – | 66.3% | 66.3% | thin | Noise (rule 2) |
| Carbine Compact Hexa 2500mm Repeating Cannon | t2 | 65.4% | 184M | 46.75M | 0.1 | 3.9× | 2 | 8 d | – | 0.00 | – | 65.4% | 65.4% | thin, stale | Noise (rule 2) |
| Workforce Mecha-Tooling 2 | t2 | 65.0% | 473M | 428M | 0.3 | 1.1× | 2 | 5 d | – | 0.00 | – | 65.0% | 65.0% | thin | Noise (rule 2) |
| Shadow Serpentis 10000MN Afterburner | t2 | 64.6% | 799M | 604M | 0.1 | 1.3× | 6 | 15 d | – | 0.00 | – | 64.6% | 64.6% | stale | Noise (rule 2) |
| Low-grade Mimesis Delta | everything | 64.3% | 68.99M | 68.79M | 0.3 | 1.0× | 3 | 12 d | – | 0.00 | – | 64.3% | 64.3% | stale | Noise (rule 2) |
| Capital Hull Repairer II | t2 | 64.2% | 299M | – | 0.0 | – | 2 | 52 d | – | – | – | 64.2% | 64.2% | thin, stale | Noise (rule 2) |
| Capital Energy Discharge Elutriation I | everything | 64.0% | 8.80M | – | 0.0 | – | 2 | 58 d | – | – | – | 64.0% | 64.0% | thin, stale | Noise (rule 2) |
| Zydrine Prospecting Array 3 | t2 | 63.9% | 397M | 397M | 0.1 | 1.0× | 2 | 16 d | – | 0.00 | – | 63.9% | 63.9% | thin, stale | Noise (rule 2) |
| Capital Knave Scoped Energy Nosferatu | t2 | 63.7% | 120M | 104M | 1.2 | 1.2× | 2 | 6 d | – | 0.00 | – | 63.7% | 63.7% | thin | Noise (rule 2) |
| Mid-grade Mimesis Alpha | everything | 47.2% | 84.09M | 52.27M | 0.6 | 1.6× | 2 | 2 d | – | 0.00 | – | 63.5% | 63.5% | thin | Noise (rule 2) |
| Capital Algid Hybrid Administrations Unit I | everything | 63.1% | 100M | – | 0.0 | – | 2 | 41 d | – | – | – | 63.1% | 63.1% | thin, stale | Noise (rule 2) |
| Anode Scoped Ion Siege Blaster | t2 | 62.7% | 145M | – | 0.0 | – | 3 | 10 d | – | – | – | 62.7% | 62.7% | stale | Noise (rule 2) |
| Standup Missile Guidance Enhancer II | t2 | 62.5% | 250M | 85.08M | 0.9 | 2.9× | 1 | 1 h | – | 0.00 | – | 62.5% | 62.5% | thin | Noise (rule 2) |
| Prototype Precise Quad 3500mm Siege Artillery | t2 | 60.5% | 89.88M | 21.32M | 0.1 | 4.2× | 4 | 8 d | – | 0.00 | – | 60.5% | 60.5% | stale | Noise (rule 2) |
| Capital Drone Control Range Augmentor I | everything | 60.3% | 49.98M | 49.99M | 0.1 | 1.0× | 2 | 8 d | – | 0.00 | – | 60.3% | 60.3% | thin, stale | Noise (rule 2) |
| Small Compact Vorton Projector | t2 | 60.2% | 185M | 116M | 0.1 | 1.6× | 2 | 12 d | – | 0.00 | – | 60.2% | 60.2% | thin, stale | Noise (rule 2) |
| Capital Core Defense Capacitor Safeguard I | everything | 58.6% | 5.82M | 4.53M | 0.8 | 1.3× | 3 | 57 d | – | 0.00 | – | 59.2% | 59.2% | stale | Noise (rule 2) |
| Republic Fleet Einherji | t2 | 59.1% | 65.00M | 27.82M | 0.7 | 2.3× | 1 | 16 d | – | 0.00 | – | 59.1% | 59.1% | thin, stale | Noise (rule 2) |
| Glorified Gravid Siege Module Mutaplasmid | everything | 58.4% | 3.20B | – | 0.0 | – | 1 | 76 d | – | – | – | 58.4% | 58.4% | thin, stale | Noise (rule 2) |
| Erratic Ore Mining Crystal Type C II | t2 | 58.1% | 2.50M | 2.74M | 0.6 | 0.9× | 1 | 2 d | 2.50M | 0.00 | 2.50M | 58.1% | 58.1% | thin | Noise (rule 2) |
| Standup Weapon Disruptor II | t2 | 57.2% | 118M | 94.08M | 0.3 | 1.3× | 3 | 11 d | – | 0.00 | – | 57.2% | 57.2% | stale | Noise (rule 2) |
| Standup Weapon Disruptor I | t2 | 57.0% | 56.00M | 51.10M | 0.3 | 1.1× | 6 | 9 d | – | 0.00 | – | 57.0% | 57.0% | stale | Noise (rule 2) |
| Glorified Gravid 1MN Afterburner Mutaplasmid | everything | 53.2% | 10.96M | 9.88M | 1.3 | 1.1× | 16 | 14 d | – | 0.00 | – | 56.9% | 56.9% | stale | Noise (rule 2) |
| Veles Light Entropic Disintegrator | t2 | 56.7% | 36.96M | 38.13M | 60.5 | 1.0× | 42 | 8 d | – | 0.00 | – | 56.7% | 56.7% | stale | Noise (rule 2) |
| Carbide Compact Quad 3500mm Siege Artillery | t2 | 56.2% | 100M | – | 0.0 | – | 1 | 6 d | – | – | – | 56.2% | 56.2% | thin | Noise (rule 2) |
| Capital Powergrid Subroutine Maximizer I | everything | 56.1% | 69.24M | – | 0.0 | – | 3 | 59 d | – | – | – | 56.1% | 56.1% | stale | Noise (rule 2) |
| Capital Projectile Ambit Extension I | everything | 56.2% | 11.52M | – | 0.0 | – | 2 | 17 h | – | – | – | 55.9% | 55.9% | thin | Noise (rule 2) |
| Modal Enduring Quad Mega Pulse Laser | t2 | 55.8% | 150M | – | 0.0 | – | 1 | 15 d | – | – | – | 55.8% | 55.8% | thin, stale | Noise (rule 2) |
| Ubiquitous Moon Mining Crystal Type C II | t2 | 54.8% | 2.00M | 1.29M | 7.3 | 1.6× | 2 | 3 d | – | 0.00 | – | 54.8% | 54.8% | thin | Noise (rule 2) |
| TE-2100 Ample Rapid Torpedo Launcher | t2 | 54.7% | 122M | 113M | 0.5 | 1.1× | 3 | 15 d | – | 0.00 | – | 54.7% | 54.7% | stale | Noise (rule 2) |
| Glorified Gravid Small Energy Neutralizer Mutaplasmid | everything | 53.9% | 12.00M | 7.40M | 0.8 | 1.6× | 5 | 21 d | – | 0.00 | – | 53.9% | 53.9% | stale | Noise (rule 2) |
| Low-grade Mimesis Gamma | everything | 53.7% | 48.99M | 48.71M | 0.4 | 1.0× | 2 | 12 d | – | 0.00 | – | 53.7% | 53.7% | thin, stale | Noise (rule 2) |
| Medium Remote Hull Repairer I | t2 | 52.7% | 175k | 154k | 8.2 | 1.1× | 9 | 12 d | – | 0.00 | – | 52.7% | 52.7% | stale | Noise (rule 2) |
| Tritanium Prospecting Array 1 | t2 | 52.6% | 80.00M | 63.40M | 0.2 | 1.3× | 1 | 58 d | – | 0.00 | – | 52.6% | 52.6% | thin, stale | Noise (rule 2) |
| Pyerite Prospecting Array 1 | t2 | 52.0% | 78.90M | 97.00M | 0.4 | 0.8× | 1 | 15 d | – | 0.00 | – | 52.0% | 52.0% | thin, stale | Noise (rule 2) |
| Structure Advertisement Nexus | t2 | 51.9% | 147M | 47.68M | 0.4 | 3.1× | 2 | 4 d | – | 0.00 | – | 51.9% | 51.9% | thin | Noise (rule 2) |
| Exploration Detector 2 | t2 | 51.3% | 199M | 199M | 0.1 | 1.0× | 2 | 31 d | – | 0.00 | – | 51.3% | 51.3% | thin, stale | Noise (rule 2) |
| Standup Ballistic Control System II | t2 | 50.9% | 148M | 97.11M | 5.8 | 1.5× | 2 | 6 h | – | 0.00 | – | 50.9% | 50.9% | thin | Noise (rule 2) |
| High-grade Mimesis Alpha | everything | 50.4% | 120M | 118M | 1.9 | 1.0× | 5 | 26 d | – | 0.00 | – | 50.6% | 50.6% | stale | Noise (rule 2) |
| Capital Ionic Field Projector I | everything | 49.8% | 50.00M | 33.44M | 0.5 | 1.5× | 1 | 17 d | – | 0.00 | – | 49.8% | 49.8% | thin, stale | Noise (rule 2) |
| Ultraviolet XL | t2 | 49.7% | 967k | 806k | 7.3 | 1.2× | 4 | 10 d | – | 0.00 | – | 49.7% | 49.7% | stale | Noise (rule 2) |
| Compact Carbine Quad 800mm Repeating Cannon | t2 | 49.3% | 150M | – | 0.0 | – | 2 | 29 d | – | – | – | 49.3% | 49.3% | thin, stale | Noise (rule 2) |
| Modulated Compact Dual Giga Pulse Laser | t2 | 49.1% | 168M | – | 0.0 | – | 3 | 17 d | – | – | – | 49.1% | 49.1% | stale | Noise (rule 2) |
| 5MN Digital Booster Microwarpdrive | t2 | 48.9% | 104M | 103M | 1.0 | 1.0× | 8 | 10 d | – | 0.00 | – | 48.9% | 48.9% | stale | Noise (rule 2) |
| Domination 50000MN Microwarpdrive | t2 | 48.7% | 1.49B | 807M | 0.8 | 1.8× | 6 | 78 d | – | 0.00 | – | 48.7% | 48.7% | stale | Noise (rule 2) |
| Modulated Compact Dual Giga Beam Laser | t2 | 48.6% | 100M | 115M | 0.1 | 0.9× | 1 | 24 d | – | 0.00 | – | 48.6% | 48.6% | thin, stale | Noise (rule 2) |
| Large Scoped Vorton Projector | t2 | 48.6% | 1.15B | 1.06B | 0.2 | 1.1× | 1 | 13 d | – | 0.00 | – | 48.6% | 48.6% | thin, stale | Noise (rule 2) |
| Limited Precise Ion Siege Blaster | t2 | 48.3% | 99.31M | 89.00M | 0.1 | 1.1× | 2 | 21 d | – | 0.00 | – | 48.3% | 48.3% | thin, stale | Noise (rule 2) |
| Explosion Dampening Array | t2 | 48.2% | 8.18M | 7.07M | 11.9 | 1.2× | 3 | 8 d | – | 0.00 | – | 48.2% | 48.2% | stale | Noise (rule 2) |
| Genetic Mutation Inhibitor | t2 | 47.3% | 5.40M | 4.62M | 112.4 | 1.2× | 3 | 18 d | – | 0.00 | – | 47.3% | 47.3% | stale | Noise (rule 2) |
| Dark Blood Dual Giga Pulse Laser | t2 | 47.3% | 474M | 420M | 0.2 | 1.1× | 2 | 6 d | – | 0.00 | – | 47.3% | 47.3% | thin | Noise (rule 2) |
| Sotiyo | t2 | 47.0% | 26.30B | 23.97B | 0.4 | 1.1× | 2 | 6 d | – | 0.00 | – | 47.0% | 47.0% | thin | Noise (rule 2) |
| Large Railgun Battery | t2 | 49.1% | 16.89M | 15.27M | 0.9 | 1.1× | 4 | 16 d | 15.91M | 1.15 | 15.91M | 46.3% | 46.3% | stale | Noise (rule 2) |
| Capital Thermal Shield Reinforcer I | everything | 46.1% | 5.50M | 5.49M | 2.1 | 1.0× | 3 | 19 d | – | 0.00 | – | 46.1% | 46.1% | stale | Noise (rule 2) |
| Medium Armor Maintenance Bot I | t2 | 45.1% | 89.76k | 47.26k | 472.8 | 1.9× | 13 | 9 d | – | 0.00 | – | 45.2% | 45.2% | stale | Noise (rule 2) |
| Anode Scoped Quad Mega Pulse Laser | t2 | 45.0% | 119M | – | 0.0 | – | 2 | 54 d | – | – | – | 45.0% | 45.0% | thin, stale | Noise (rule 2) |
| Large Blaster Battery | t2 | 43.7% | 9.10M | 8.41M | 0.5 | 1.1× | 6 | 43 d | – | 0.00 | – | 43.7% | 43.7% | stale | Noise (rule 2) |
| Capital Inductive Compact Remote Capacitor Transmitter | t2 | 43.5% | 88.88M | 57.62M | 4.2 | 1.5× | 2 | 23 h | – | 0.00 | – | 43.5% | 43.5% | thin | Noise (rule 2) |
| Capital Implacable Compact Emergency Hull Energizer | t2 | 43.4% | 65.49M | 69.93M | 0.2 | 0.9× | 7 | 9 d | – | 0.00 | – | 43.4% | 43.4% | stale | Noise (rule 2) |
| Structure Repair Facility | t2 | 43.3% | 55.90M | 47.09M | 0.8 | 1.2× | 6 | 17 d | – | 0.00 | – | 43.3% | 43.3% | stale | Noise (rule 2) |
| Heavy Electron Blaster I | t2 | 42.8% | 200k | 60.64k | 30.6 | 3.3× | 1 | 2 d | 88.00k | 0.20 | – | 42.8% | 42.8% | thin | Noise (rule 2) |
| 'Seething' Small Plasma Smartbomb | t2 | 42.3% | 50.98M | – | 0.0 | – | 2 | 38 d | – | – | – | 42.3% | 42.3% | thin, stale | Noise (rule 2) |
| Scourge Javelin XL Torpedo | t2 | 42.2% | 8.10k | 7.29k | 3,991.2 | 1.1× | 9 | 8 d | – | 0.00 | – | 42.2% | 42.2% | stale | Noise (rule 2) |
| Expedition Reach Charge | t2 | 41.9% | 547.80 | 493.14 | 31,827.0 | 1.1× | 1 | 3 d | 500.00 | 0.01 | – | 41.9% | 41.9% | thin | Noise (rule 2) |
| Thorium Charge XL | t2 | 41.8% | 2.21k | 1.20k | 7,111.9 | 1.8× | 11 | 8 d | – | 0.00 | – | 41.8% | 41.8% | stale | Noise (rule 2) |
| Afocal Precise Quad Mega Pulse Laser | t2 | 41.3% | 110M | 109M | 0.3 | 1.0× | 2 | 4 d | – | 0.00 | – | 41.3% | 41.3% | thin | Noise (rule 2) |
| Heavy Stasis Grappler I | t2 | 41.3% | 2.25M | 1.78M | 7.6 | 1.3× | 5 | 7 d | – | 0.00 | – | 41.3% | 41.3% | stale | Noise (rule 2) |
| Gamma Stability Generator | t2 | 40.8% | 500M | – | 0.0 | – | 1 | 11 d | – | – | – | 40.8% | 40.8% | thin, stale | Noise (rule 2) |
| Plasma Stability Generator | t2 | 40.8% | 500M | – | 0.0 | – | 1 | 49 d | – | – | – | 40.8% | 40.8% | thin, stale | Noise (rule 2) |
| Acolyte EV-300 | t2 | 40.1% | 6.22k | 3.82k | 98.5 | 1.6× | 14 | 9 d | 3.00M | 0.00 | – | 40.1% | 40.1% | stale | Noise (rule 2) |
| Standup Missile Guidance Enhancer I | t2 | 39.8% | 12.86M | 8.58M | 3.3 | 1.5× | 2 | 1 h | – | 0.00 | – | 39.8% | 39.8% | thin | Noise (rule 2) |
| Dual 180mm AutoCannon I | t2 | 39.7% | 69.98k | 55.48k | 44.5 | 1.3× | 9 | 40 d | 78.66k | 0.00 | – | 39.7% | 39.7% | stale | Noise (rule 2) |
| Caldari Control Tower Medium | t2 | 39.4% | 250M | 240M | 1.2 | 1.0× | 8 | 19 d | – | 0.00 | – | 39.4% | 39.4% | stale | Noise (rule 2) |
| Capital Shield Booster II | t2 | 39.2% | 189M | 127M | 6.2 | 1.5× | 2 | 9 h | – | 0.00 | – | 39.2% | 39.2% | thin | Noise (rule 2) |
| Structure Storage Bay | t2 | 38.4% | 60.00M | 57.16M | 2.9 | 1.0× | 1 | 71 d | – | 0.00 | – | 38.4% | 38.4% | thin, stale | Noise (rule 2) |
| Capital Targeting System Subcontroller I | everything | 38.4% | 40.00M | 26.70M | 0.1 | 1.5× | 1 | 14 d | – | 0.00 | – | 38.4% | 38.4% | thin, stale | Noise (rule 2) |
| Vorton Tuning System II | t2 | 38.2% | 46.70M | 29.43M | 202.2 | 1.6× | 7 | 27 d | – | 0.00 | – | 38.2% | 38.2% | stale | Noise (rule 2) |
| Capital Fusion Reactor Unit | t2 | 38.1% | 1.81M | 1.23M | 81.4 | 1.5× | 4 | 49 d | – | 0.00 | – | 38.1% | 38.1% | stale | Noise (rule 2) |
| Superconducting Gravimetric Amplifier | t2 | 37.7% | 2.00M | 1.63M | 42.6 | 1.2× | 1 | 18 d | – | 0.00 | – | 37.7% | 37.7% | thin, stale | Noise (rule 2) |
| Structure Electromagnetic Sensor | t2 | 37.3% | 198M | 178M | 0.3 | 1.1× | 2 | 5 d | – | 0.00 | – | 37.3% | 37.3% | thin | Noise (rule 2) |
| Electric Stability Generator | t2 | 37.0% | 467M | 467M | 0.0 | 1.0× | 1 | 20 d | – | 0.00 | – | 37.0% | 37.0% | thin, stale | Noise (rule 2) |
| Imperial Navy Cenobite | t2 | 37.0% | 90.00M | – | 0.0 | – | 3 | 9 d | – | – | – | 37.0% | 37.0% | stale | Noise (rule 2) |
| Satyr II | t2 | 36.4% | 10.49M | 9.86M | 12.2 | 1.1× | 16 | 8 d | – | 0.00 | – | 36.4% | 36.4% | stale | Noise (rule 2) |
| Kinetic Coating I | t2 | 36.2% | 16.67k | 10.78k | 1.1 | 1.5× | 7 | 7 d | 21.00k | 0.00 | 21.00k | 36.2% | 36.2% | stale | Noise (rule 2) |
| Capital Gremlin Compact Energy Neutralizer | t2 | 35.9% | 55.16M | 52.63M | 10.1 | 1.0× | 5 | 25 d | – | 0.00 | – | 35.9% | 35.9% | stale | Noise (rule 2) |
| Standup Ballistic Control System I | t2 | 35.7% | 11.98M | 10.29M | 12.8 | 1.2× | 6 | 47 d | – | 0.00 | – | 35.7% | 35.7% | stale | Noise (rule 2) |
| Ice Mining Laser II | t2 | 35.5% | 1.86M | 1.55M | 197.6 | 1.2× | 21 | 31 d | 1.75M | 0.03 | – | 35.6% | 35.6% | stale | Noise (rule 2) |
| Capital Egress Port Maximizer I | everything | 35.1% | 45.00M | – | 0.0 | – | 2 | 18 d | – | – | – | 35.1% | 35.1% | thin, stale | Noise (rule 2) |
| Republic Fleet Dromi | t2 | 35.1% | 87.97M | 75.28M | 0.6 | 1.2× | 6 | 13 d | – | 0.00 | – | 35.1% | 35.1% | stale | Noise (rule 2) |
| Signal Amplifier I | t2 | 35.0% | 28.10k | 19.06k | 113.8 | 1.5× | 15 | 26 d | 29.98k | 0.00 | – | 35.0% | 35.0% | stale | Noise (rule 2) |
| Capital Plasma Pulse Generator | t2 | 34.7% | 544k | – | 0.0 | – | 4 | 33 d | – | – | – | 34.7% | 34.7% | stale | Noise (rule 2) |
| Ladar ECM I | t2 | 34.5% | 44.98k | 62.27k | 48.7 | 0.7× | 2 | 11 h | 50.00k | 0.00 | – | 34.5% | 34.5% | thin | Noise (rule 2) |
| Gallente Control Tower | t2 | 34.4% | 458M | 426M | 0.8 | 1.1× | 4 | 10 d | – | 0.00 | – | 34.4% | 34.4% | stale | Noise (rule 2) |
| Capital Pulse Shield Emitter | t2 | 34.3% | 980k | 897k | 82.5 | 1.1× | 3 | 26 d | – | 0.00 | – | 34.3% | 34.3% | stale | Noise (rule 2) |
| Shadow Serpentis 25000mm Steel Plates | t2 | 34.2% | 985M | 743M | 0.2 | 1.3× | 3 | 14 d | – | 0.00 | – | 34.2% | 34.2% | stale | Noise (rule 2) |
| Structure Acceleration Coils | t2 | 34.1% | 177M | 165M | 0.3 | 1.1× | 3 | 62 d | – | 0.00 | – | 34.1% | 34.1% | stale | Noise (rule 2) |
| Capital Salvage Tackle I | everything | 33.6% | 84.80M | 69.87M | 0.1 | 1.2× | 1 | 24 d | – | 0.00 | – | 33.6% | 33.6% | thin, stale | Noise (rule 2) |
| Quad 800mm Repeating Cannon I | t2 | 33.5% | 94.50M | 66.85M | 1.5 | 1.4× | 2 | 50 d | – | 0.00 | – | 33.5% | 33.5% | thin, stale | Noise (rule 2) |
| Inferno Javelin XL Torpedo | t2 | 33.4% | 12.00k | 12.64k | 2,986.5 | 0.9× | 6 | 15 d | – | 0.00 | – | 33.4% | 33.4% | stale | Noise (rule 2) |
| Tatara | t2 | 33.3% | 6.90B | 6.80B | 0.9 | 1.0× | 7 | 7 d | – | 0.00 | – | 33.3% | 33.3% | stale | Noise (rule 2) |
| Zydrine Prospecting Array 2 | t2 | 33.0% | 100M | 102M | 0.1 | 1.0× | 4 | 21 d | – | 0.00 | – | 33.0% | 33.0% | stale | Noise (rule 2) |
| Ion Field Projection Battery | t2 | 32.9% | 5.59M | 5.03M | 6.7 | 1.1× | 9 | 32 d | 4.75M | 0.45 | 12.00M | 32.9% | 21.9% | stale | Noise (rule 2) |
| Small Projectile Ambit Extension I | everything | 32.5% | 52.84k | 51.29k | 64.0 | 1.0× | 8 | 40 d | 52.50k | 0.02 | – | 32.5% | 32.5% | stale | Noise (rule 2) |
| True Sansha Control Tower Small | t2 | 32.3% | 2.00B | 1.47B | 0.3 | 1.4× | 1 | 16 d | – | 0.00 | – | 32.3% | 32.3% | thin, stale | Noise (rule 2) |
| Scout Scoped Quad 800mm Repeating Cannon | t2 | 31.7% | 99.22M | 44.86M | 0.2 | 2.2× | 2 | 2 d | – | 0.00 | – | 31.7% | 31.7% | thin | Noise (rule 2) |
| Mid-grade Savior Gamma | everything | 31.5% | 229M | 171M | 1.2 | 1.3× | 2 | 5 d | – | 0.00 | – | 31.6% | 31.6% | thin | Noise (rule 2) |
| Low-grade Mimesis Alpha | everything | 31.5% | 29.00M | 29.10M | 0.3 | 1.0× | 5 | 10 d | – | 0.00 | – | 31.5% | 31.5% | stale | Noise (rule 2) |
| Heavy Assault Missile Launcher I | t2 | 31.4% | 98.03k | 95.57k | 419.5 | 1.0× | 17 | 26 d | 97.00k | 0.24 | 100k | 31.4% | 31.4% | stale | Noise (rule 2) |
| Standup XL-Set Reprocessing Monitor I | everything | 30.6% | 7.00B | – | 0.0 | – | 1 | 30 d | – | – | – | 30.6% | 30.6% | thin, stale | Noise (rule 2) |
| Standup Focused Warp Disruptor II | t2 | 30.3% | 120M | 117M | 3.3 | 1.0× | 8 | 10 d | – | 0.00 | – | 30.3% | 30.3% | stale | Noise (rule 2) |
| 'Azmaru' Electromagnetic Disruptive Lance | t2 | 30.2% | 170M | 168M | 0.2 | 1.0× | 4 | 26 d | – | 0.00 | – | 30.2% | 30.2% | stale | Noise (rule 2) |
| Capital Sentry Damage Augmentor I | everything | 30.0% | 39.85M | – | 0.0 | – | 1 | 24 d | – | – | – | 30.0% | 30.0% | thin, stale | Noise (rule 2) |
| Standup M-Set Drone and Fighter Manufacturing Time Efficiency I | everything | 29.5% | 651M | – | 0.0 | – | 2 | 52 d | – | – | – | 29.5% | 29.5% | thin, stale | Noise (rule 2) |
| Standup Stasis Webification Burst Projector | t2 | 29.4% | 176M | 145M | 0.2 | 1.2× | 3 | 13 d | – | 0.00 | – | 29.4% | 29.4% | stale | Noise (rule 2) |
| Standup M-Set Ammunition Manufacturing Time Efficiency I | everything | 29.4% | 650M | – | 0.0 | – | 2 | 48 d | – | – | – | 29.4% | 29.4% | thin, stale | Noise (rule 2) |
| Inferno Precision XL Cruise Missile | t2 | 29.4% | 9.00k | 8.27k | 524.2 | 1.1× | 2 | 1 d | – | 0.00 | – | 29.4% | 29.4% | thin | Noise (rule 2) |
| Capital Kinetic Shield Reinforcer I | everything | 29.0% | 4.08M | 4.12M | 0.2 | 1.0× | 7 | 17 d | – | 0.00 | – | 29.0% | 29.0% | stale | Noise (rule 2) |
| Siren II | t2 | 28.9% | 28.60M | 28.33M | 49.6 | 1.0× | 7 | 10 d | – | 0.00 | – | 28.9% | 28.9% | stale | Noise (rule 2) |
| Angel Large Artillery Battery | t2 | 28.9% | 12.50M | 54.99M | 0.0 | 0.2× | 2 | 3 d | – | 0.00 | – | 28.9% | 28.9% | thin | Noise (rule 2) |
| Mobile Small Warp Disruptor I | t2 | 28.7% | 1.33M | 1.27M | 164.7 | 1.1× | 14 | 28 d | 1.14M | 0.01 | – | 28.7% | 28.7% | stale | Noise (rule 2) |
| Glorified Decayed Medium Shield Extender Mutaplasmid | everything | 25.8% | 2.50M | 1.91M | 2.2 | 1.3× | 1 | 20 d | – | 0.00 | – | 28.6% | 28.6% | thin, stale | Noise (rule 2) |
| Fulleroferrocene Power Conduits | t2 | 28.6% | 2.95M | 2.59M | 92.5 | 1.1× | 5 | 19 d | – | 0.00 | – | 28.6% | 28.6% | stale | Noise (rule 2) |
| Capital Higgs Anchor I | everything | 27.8% | 31.49M | 29.03M | 0.6 | 1.1× | 7 | 13 d | – | 0.00 | – | 27.8% | 27.8% | stale | Noise (rule 2) |
| Expired Sanctified Vidette Filament | everything | 27.7% | 10.00M | 75.02k | 0.5 | 133.3× | 2 | 14 d | – | 0.00 | – | 27.7% | 27.7% | thin, stale | Noise (rule 2) |
| Inferno Rage Rocket | t2 | 26.3% | 44.00 | 39.76 | 896,940.5 | 1.1× | 1 | 21 d | 45.00 | 0.00 | – | 26.6% | 26.6% | thin, stale | Noise (rule 2) |
| Capital Superconductor Rails | t2 | 26.5% | 1.10M | – | 0.0 | – | 3 | 73 d | – | – | – | 26.5% | 26.5% | stale | Noise (rule 2) |
| Capital Asymmetric Enduring Remote Shield Booster | t2 | 26.4% | 55.45M | 50.53M | 7.2 | 1.1× | 20 | 18 d | – | 0.00 | – | 26.4% | 26.4% | stale | Noise (rule 2) |
| Inferno Rage Heavy Assault Missile | t2 | 26.2% | 74.90 | 76.31 | 1,232,944.6 | 1.0× | 25 | 9 d | 80.00 | 0.00 | – | 26.2% | 26.2% | stale | Noise (rule 2) |
| Heavy Missile Launcher I | t2 | 65.5% | 200k | 84.68k | 425.4 | 2.4× | 3 | 8 d | 85.00k | 20.07 | 85.00k | 25.4% | 25.4% | stale | Noise (rule 2) |
| Signal Distortion Amplifier I | t2 | 47.7% | 63.43k | 60.89k | 47.2 | 1.0× | 9 | 3 d | 40.00k | 1.02 | 40.00k | 19.9% | 19.9% | ok | Noise (rule 1) |
| Inferno Cruise Missile | t2 | 25.5% | 296.00 | 203.03 | 907,163.9 | 1.5× | 13 | 2 h | 197.40 | 1.26 | 270.00 | 18.8% | 18.8% | ok | Noise (rule 1) |
| Caldari Shuttle | t2 | 28.8% | 15.10k | 13.38k | 1,408.2 | 1.1× | 42 | 0 h | 12.34k | 9.69 | 12.50k | 14.7% | 13.6% | ok | Noise (rule 1) |
| Nova Light Missile | t2 | 38.6% | 13.42 | 8.86 | 1,437,350.6 | 1.5× | 23 | 4 h | 8.44 | 1.20 | 9.40 | 14.4% | 5.2% | ok | Noise (rule 1) |
| Capital Remote Shield Booster I | t2 | 25.7% | 49.92M | 39.53M | 4.1 | 1.3× | 7 | 9 h | 42.00M | 1.72 | 42.00M | 12.6% | 12.6% | ok | Noise (rule 1) |
| Gallente Shuttle | t2 | 26.4% | 14.65k | 13.93k | 738.9 | 1.1× | 13 | 1 h | 12.00k | 3.47 | 12.00k | 11.3% | 11.3% | ok | Noise (rule 1) |
| Minmatar Shuttle | t2 | 31.1% | 15.70k | 15.00k | 637.3 | 1.0× | 12 | 11 h | 12.00k | 1.86 | 12.00k | 11.3% | 11.3% | ok | Noise (rule 1) |
| Mammoth | t2 | 40.7% | 3.50M | 1.93M | 22.8 | 1.8× | 6 | 6 h | 2.20M | 2.15 | 2.25M | 10.5% | 8.6% | ok | Noise (rule 1) |
| Light Missile Launcher I | t2 | 25.5% | 17.05k | 12.28k | 780.6 | 1.4× | 20 | 4 h | 13.00k | 6.51 | 13.00k | 3.8% | 3.8% | ok | Noise (rule 1) |
| Remote Sensor Booster I | t2 | 44.3% | 156k | 103k | 45.2 | 1.5× | 9 | 18 h | 75.00k | 1.22 | 75.00k | -10.4% | -10.4% | ok | Noise (rule 1) |
| Ice Harvester Upgrade I | t2 | 30.7% | 46.70k | 42.18k | 315.8 | 1.1× | 24 | 0 h | 18.00k | 10.42 | 25.00k | -25.2% | -71.9% | ok | Noise (rule 1) |
| Large Projectile Collision Accelerator I | everything | 28.6% | 1.89M | 1.72M | 7.0 | 1.1× | 18 | 24 h | – | 0.00 | – | 24.7% | 24.7% | ok | Price fell since the run |
| Improved Mindflood Booster | everything | 27.8% | 11.79M | 9.97M | 358.5 | 1.2× | 12 | 1 h | – | 0.00 | – | 24.7% | 24.7% | ok | Price fell since the run |
| Medium Polycarbon Engine Housing I | everything | 26.0% | 315k | 379k | 256.0 | 0.8× | 19 | 3 h | 101M | 0.00 | – | 24.5% | 24.5% | ok | Price fell since the run |
| Large Gravity Capacitor Upgrade I | everything | 27.6% | 929k | 496k | 9.3 | 1.9× | 5 | 8 h | – | 0.00 | – | 24.2% | 24.2% | ok | Price fell since the run |
| Small Transverse Bulkhead I | everything | 29.3% | 578k | 616k | 900.7 | 0.9× | 55 | 1 h | 1.28M | 0.00 | – | 23.0% | 23.0% | ok | Price fell since the run |
| Small Energy Burst Aerator I | everything | 28.0% | 99.96k | 101k | 88.5 | 1.0× | 16 | 21 h | 137k | 0.00 | – | 22.5% | 22.5% | ok | Price fell since the run |
| Light Shield Maintenance Bot I | t2 | 27.6% | 12.00k | 11.37k | 461.0 | 1.1× | 3 | 0 h | 100k | 0.00 | – | 22.5% | 22.5% | ok | Price fell since the run |
| Mid-grade Wedge Epsilon | everything | 25.6% | 398M | 405M | 0.8 | 1.0× | 14 | 9 h | – | 0.00 | – | 21.9% | 21.9% | ok | Price fell since the run |
| Small Cargohold Optimization I | everything | 34.9% | 68.00k | 87.04k | 1,513.7 | 0.8× | 34 | 0 h | 172k | 0.00 | – | 21.7% | 21.7% | ok | Price fell since the run |
| Medium Explosive Armor Reinforcer I | everything | 25.3% | 2.04M | 1.91M | 234.6 | 1.1× | 26 | 0 h | 87.90M | 0.00 | – | 20.8% | 20.8% | ok | Price fell since the run |
| Medium Remote Repair Augmentor I | everything | 25.2% | 2.76M | 2.53M | 59.2 | 1.1× | 19 | 4 h | – | 0.00 | – | 20.2% | 20.2% | ok | Price fell since the run |
| Mid-grade Rapture Alpha | everything | 33.2% | 140M | 148M | 3.4 | 0.9× | 23 | 3 h | – | 0.00 | – | 20.0% | 20.0% | ok | Price fell since the run |
| Capital EM Armor Reinforcer I | everything | 25.5% | 49.94M | 49.34M | 1.6 | 1.0× | 10 | 7 h | – | 0.00 | – | 19.5% | 19.5% | ok | Price fell since the run |
| Glorified Exigent Light Drone Firepower Mutaplasmid | everything | 25.4% | 89.99M | 77.16M | 0.5 | 1.2× | 4 | 2 d | – | 0.00 | – | 17.6% | 17.6% | ok | Price fell since the run |
| Glorified Gravid Medium Remote Armor Repairer Mutaplasmid | everything | 33.5% | 28.61M | 14.93M | 1.9 | 1.9× | 27 | 6 h | – | 0.00 | – | 13.5% | 13.5% | ok | Price fell since the run |
| Small Thermal Armor Reinforcer I | everything | 26.5% | 399k | 444k | 42.9 | 0.9× | 12 | 5 h | 88.10M | 0.00 | – | 12.6% | 12.6% | ok | Price fell since the run |
| Medium Trimark Armor Pump I | everything | 45.4% | 1.91M | 2.21M | 1,625.9 | 0.9× | 45 | 0 h | 3.00M | 0.00 | – | 5.7% | 5.7% | ok | Price fell since the run |
| Glorified Gravid Heavy Energy Neutralizer Mutaplasmid | everything | 45.3% | 42.87M | 44.73M | 2.2 | 1.0× | 7 | 8 h | – | 0.00 | – | 5.6% | 5.6% | ok | Price fell since the run |
| Republic Fleet Explosive Shield Amplifier | everything | 94.2% | – | 2.22M | 1.5 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| 'Abatis' 100mm Steel Plates | everything | 66.6% | – | 1.04M | 1.0 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| Serpentis Control Tower | everything | 68.9% | – | 2.00B | 0.0 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| Shadow Large Blaster Battery | everything | 77.5% | – | – | 0.0 | – | 0 | – | – | – | – | – | – | thin | No Jita sell order now |
| Dark Blood Large Beam Laser Battery | everything | 64.4% | – | 38.60M | 0.1 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| Serpentis Medium Blaster Battery | everything | 71.2% | – | – | 0.0 | – | 0 | – | – | – | – | – | – | thin | No Jita sell order now |
| Shadow Medium Blaster Battery | everything | 77.1% | – | 25.00M | 0.1 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| Shadow Medium Railgun Battery | everything | 84.3% | – | – | 0.0 | – | 0 | – | – | – | – | – | – | thin | No Jita sell order now |
| Shadow Small Blaster Battery | everything | 81.4% | – | – | 0.0 | – | 0 | – | – | – | – | – | – | thin | No Jita sell order now |
| Angel Small Artillery Battery | everything | 81.9% | – | 19.09M | 0.5 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |
| Capital Dynamic Fuel Valve I | everything | 67.9% | – | – | 0.0 | – | 0 | – | – | – | – | – | – | thin | No Jita sell order now |
| Workforce Mecha-Tooling 1 | everything | 36.1% | – | 154M | 0.3 | – | 0 | – | – | 0.00 | – | – | – | thin | No Jita sell order now |

## Detail: Simple Asteroid Mining Crystal Type B I (type 60279)

### What the analysis stored

| Run | Ran at (UTC) | Sale price | Cost per unit | Margin | Warnings |
|---|---|--:|--:|--:|---|
| everything | 2026-11-30 01:07 | 119,300 | 104,203 | 7.8% | none |
| t2 | 2026-12-04 01:19 | 6,868,000 | 92,598 | 93.8% | `PRICE_ABOVE_TRADED` |

The cost in the t2 run is 10 runs at ME 10, TE 20, giving 10 units. The materials are 1,114 Nocxium at 786.87, which is 876,568, and the
install cost is 49,412. Blueprint, hauling and the other cost lines are 0. That makes 925,979 for the batch, or 92,598 per unit.
Fees are 4.875% (broker 1.5%, sales tax 3.375%). The cost is not the problem: the margin went from 7.8% to 93.8% because the sale
price jumped 58-fold.

### The sell orders in The Forge (ESI, Last-Modified 2026-12-04 01:37:57 UTC)

| Where | Price | Units | Issued or last changed (UTC) | Age at the read |
|---|--:|--:|---|--:|
| **Jita 4-4** (Caldari Navy Assembly Plant) | 6,865,000 | 153 | 2026-12-04 01:35 | 3 minutes |
| **Jita 4-4** | 6,868,000 | 193 | 2026-11-17 10:42 | 16.6 days |
| **Jita 4-4** | 8,819,000 | 125 | 2026-11-14 01:01 | 20.0 days |
| Saisio VII - Moon 1 (0.7) | 140,500 | 409 | 2026-11-15 23:18 | 18.1 days |
| Friggi VII - Moon 12 (0.5) | 141,000 | 14 | 2026-09-08 05:29 | 86.8 days |
| Osmon II - Moon 1 (0.7) | 499,000 | 10 | 2026-11-15 18:52 | 18.3 days |

In the 2026-11-29 to 2026-12-02 snapshots, Jita's sell price was about 119k (see `market_price_day`). Cheaper Jita orders were
there then. They sold out on 3 Dec, leaving only the old high asks. The 6,865,000 order was listed 3 minutes before the read,
undercutting the 6,868,000 ask by 3,000.

### Regional trade history (ESI history, stored, last 30 days)

| Day | Units | Average | Lowest | Highest | Orders |
|---|--:|--:|--:|--:|--:|
| 2026-11-04 | 1,308 | 94,990 | 94,780 | 95,000 | 19 |
| 2026-11-05 | 686 | 95,000 | 95,000 | 95,000 | 13 |
| 2026-11-06 | 464 | 97,000 | 97,000 | 97,000 | 12 |
| 2026-11-07 | 1,770 | 99,970 | 97,000 | 99,970 | 22 |
| 2026-11-08 | 1,522 | 99,970 | 99,970 | 99,970 | 16 |
| 2026-11-09 | 1,014 | 93,000 | 93,000 | 93,000 | 17 |
| 2026-11-10 | 660 | 98,000 | 98,000 | 98,000 | 14 |
| 2026-11-11 | 1,442 | 100,100 | 100,100 | 100,100 | 22 |
| 2026-11-12 | 150 | 64,270 | 64,270 | 64,270 | 4 |
| 2026-11-13 | 660 | 98,000 | 98,000 | 98,000 | 12 |
| 2026-11-14 | 440 | 99,400 | 99,400 | 99,400 | 27 |
| 2026-11-15 | 265 | 199,600 | 199,600 | 199,600 | 25 |
| 2026-11-16 | 525 | 148,800 | 148,800 | 148,900 | 32 |
| 2026-11-17 | 592 | 99,900 | 99,900 | 99,900 | 21 |
| 2026-11-18 | 1,017 | 99,950 | 99,880 | 99,950 | 29 |
| 2026-11-19 | 619 | 67,320 | 67,320 | 78,380 | 22 |
| 2026-11-20 | 1,335 | 108,400 | 108,400 | 108,400 | 20 |
| 2026-11-21 | 765 | 108,400 | 108,400 | 108,400 | 30 |
| 2026-11-22 | 2,122 | 100,000 | 99,970 | 122,600 | 28 |
| 2026-11-23 | 599 | 100,000 | 85,010 | 122,600 | 17 |
| 2026-11-24 | 550 | 100,000 | 100,000 | 100,000 | 18 |
| 2026-11-25 | 2,276 | 119,900 | 119,900 | 120,000 | 33 |
| 2026-11-26 | 2,467 | 119,900 | 119,900 | 119,900 | 14 |
| 2026-11-27 | 49 | 101,620 | 85,320 | 119,700 | 8 |
| 2026-11-28 | 226 | 118,500 | 118,500 | 118,600 | 19 |
| 2026-11-29 | 1,244 | 118,300 | 118,200 | 118,500 | 29 |
| 2026-11-30 | 650 | 118,900 | 85,350 | 119,000 | 20 |
| 2026-12-01 | 443 | 119,000 | 119,000 | 119,000 | 22 |
| 2026-12-02 | 1,012 | 119,300 | 119,100 | 119,300 | 20 |
| 2026-12-03 | 294 | 80,190 | 80,190 | 80,190 | 13 |

The item traded 29 of the 30 days, 26,872 units (895.7 a day), at a volume-weighted average of 106,857. Its highest trade in the window
was 199,600, on 15 Nov. On 3 Dec, the day the Jita asks became the price, 294 units traded, all at 80,190. Those were sales into buy
orders, not purchases at 6.8M. Nobody has been seen paying the ask.

### The two rules, worked through

**The Jita price** (`PriceRule`, 5% share). The Jita sell side holds 153 + 193 + 125 = 471 units, and 5% of that is 23.55 units, all
from the cheapest order. So the price is **6,865,000**: one order's ask. Jita ÷ traded = 6,865,000 ÷ 106,857 = **64.2×**.

**Rule 1** (cap at one day of supply from outside Jita). One day is 895.7 units. Outside Jita, cheapest first:

| Order | Units | Running total | Reaches a day? |
|---|--:|--:|---|
| Saisio, 140,500 | 409 | 409 | no |
| Friggi, 141,000 | 14 | 423 | no |
| Osmon, 499,000 | 10 | 433 | no |

The region outside Jita holds 433 units, 0.48 days, so there is **no cap** and the sale price stays 6,865,000. With a quarter day
(223.9 units), the Saisio order alone completes it, and the cap is **140,500**.

**Rule 2** (thin or stale). Jita has 3 sell orders, so it is not thin (that takes fewer than 3). The only order that sets the price is
the 6,865,000 one, 3 minutes old, so it is not stale. **Nothing is flagged.** Without the 3-minute-old order, the item would have been
both thin (2 orders) and stale (16.6 days), and rule 2 would have caught it.

### Margin at each candidate price

Cost 92,598 per unit, fees 4.875%, no flat fee.

| Sale price | Where it comes from | After fees | Profit per unit | Margin |
|--:|---|--:|--:|--:|
| 6,865,000 | Jita now, used by both rules | 6,530,331 | 6,437,733 | 93.8% |
| 499,000 | Osmon's 10 units | 474,674 | 382,076 | 76.6% |
| 140,500 | quarter-day cap; Saisio's 409 units | 133,651 | 41,053 | 29.2% |
| 106,857 | regional trade average, 30 days | 101,648 | 9,050 | 8.5% |
| 80,190 | what it traded at on 3 Dec | 76,281 | −16,317 | −20.4% |

### Verdict

The table calls it an **Opportunity**, but it is noise. At any price that buyers have paid, the margin is between −20% and 9%. Each rule
missed it by a narrow margin: rule 1 because the region has half a day of stock outside Jita rather than a whole day, and rule 2
because one seller refreshed an ask three minutes before the read. Two signals catch it whatever the timing:
- The regional sellers outside Jita (140.5k) sit near the traded average (107k), while Jita sits 64× above it.
- On the day the asks became the price, everything that traded went at 80k.
