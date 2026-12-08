# Market analysis

Status: draft, interview in progress (requirements agreed 2026-11-27; Tech II blueprints that cannot be invented
2026-12-02).

**Market analysis** ranks items by how profitable they would be to build, so that the user can decide what to make. It
evaluates many items at once, where a [plan](manufacturing-invention.md#plans) or a [project](projects.md) costs work
the user has already chosen.

This replaces the sketch under [Profit ranking](manufacturing-invention.md#profit-ranking). The developer chose it as
the next feature on 2026-11-26, before project tracking.

## Scope

Decided with the developer on 2026-11-26, the limit and what is left out on 2026-11-27.

- **Which items.** The goal is three ways of choosing, switchable: **chosen groups**, **everything buildable**, and
  **the user's own blueprints**. **The first version has chosen groups only.**
- **Choosing groups.** Branches of **the game's market tree** (as in the game's market window, for example Ships ›
  Frigates). A branch includes everything below it. An item with no market group is not offered.
- **Kinds of item.** What is built directly from a blueprint, and **Tech II**, invented or from contracts (see [Tech II](#tech-ii)).
- **No limit on the number of items** in an analysis ([timed](#how-long-a-run-takes)).
- **Left out:** a recipe that **needs its own product**, such as the Silo
  ([#76](https://github.com/tvogel8570/EveAssist/issues/76)).
- **Saved.** The user keeps **named analyses**, each with its groups and settings, for example *Frigates* and
  *Ammunition*. The **last result** of each is kept with its date.

## How an item is costed

- **For 10 runs**, and for **1 run** of a capital ship or a structure. Material rounding and job splitting depend on the
  number of runs, so the cost of a unit does too.
- **Settings start from the user's [project defaults](projects.md#project-defaults)** (facility, builder and skills,
  hauling), and **each named analysis can change them**.
- **ME and TE are defaults by kind of item**, not the user's own blueprints:

  | Kind | ME | TE |
  |---|---|---|
  | Tech I | 10 | 20 |
  | Tech II (an invented copy's base) | 2 | 4 |
  | Capital ships, **including freighters, jump freighters and industrial capitals** | 8 | 8 |
  | Capital parts: capital construction components, **Tech II ones included** | 10 | 10 |

  Some Tech II ships (Black Ops, for example) are **built from capital parts and are not capital ships** (the
  developer, 2026-11-29). **The Orca is not a capital ship** either (the developer, 2026-11-29).

  Faction and storyline items use the Tech I values, unless their blueprint is priced from contracts (below).
- **Parts: a switch** per analysis between **buy**, **build** and **cheapest** (for each part, whichever costs less).
  **Cheapest is the default.** It compares **materials and job fees** only, **not hauling or time value**.
- **An item's cost includes hauling, not time value.** The breakdown shows hauling, so the user can see where leaving it
  out of the *cheapest* comparison matters.
- **Material price basis** (sell, buy or split) **starts from the project defaults** and is set **separately from the
  selling basis**.
- **A missing material price:** the item has **no margin** and **names the unpriced material**.
- Job install costs follow the same rules as projects ([Costing components](costing-detail.md)).

### Tech II

A Tech II item's blueprint is costed by **how its copy is had**, not by its tech level (the developer, 2026-12-02):

| The blueprint | Products (2026-12-02) | Cost per run |
|---|---|---|
| **Can be invented** from a Tech I blueprint | 1,048 | **Invented**: worked out as in [Invention](#invention) |
| **Polarized weapons**: cannot be invented, found in Sleeper Caches | 12 | **Always from contracts**: the contract price per run, marked rough. **Never unobtainable**: with no contract that day, the **last contract price** found is used |
| **Cannot be invented**, other: eight special ships | 8 | As a [Tech I blueprint no NPC sells](#the-ranking): the contract price per run, or **unobtainable** when no contract offers it |

**The Polarized weapons are always in the contract category** (the developer, 2026-12-02): their copies keep coming from
Sleeper Caches, so a day without an offer is a gap in the price, not a blueprint that cannot be had.

- **With no contract when the analysis is run, the last contract price is reused** (the developer, 2026-12-02). The
  result stays marked rough, and the breakdown says the price is an earlier one and **when it was found**.
- Only a Polarized blueprint that **has never had a contract price** since EveAssist began keeping them has no
  blueprint price. That item is shown **without a margin**, and named as having no blueprint price.
- Other blueprints priced from contracts do not reuse an earlier price: with no offer, they are unobtainable as before.

**Typed cost: replaced.** The earlier design had the user type a blueprint cost per run for each branch. Invention
replaces it (the developer, 2026-12-02). Until invention is built, invented Tech II is not ranked. A typed cost per item,
for a user who buys copies, is [later](#later).

**Tech II components are not Tech II here.** Advanced Components and Advanced Capital Components have no meta group in
the SDE, and NPCs sell nearly all their originals, so they are costed as Tech I and need nothing typed (they are
already ranked).
The facts are in [Tech II blueprints](#tech-ii-blueprints).

### Invention

Decided with the developer on 2026-12-02. **Built** 2026-12-03, invented parts 2026-12-04 (step 5 of
[Invention](../architecture/invention.md)). The breakdown of every item opens under its row (the developer chose layout
A of [the mockup](../mockups/analysis-breakdown.html)). The facts behind it are in
[What invention would need](#what-invention-would-need).

An invented Tech II item is costed as if the user **invents the copies**, from a Tech I copy they make themselves:

- **One run of an invented copy costs** *(datacores + decryptor + one run of a Tech I copy + the invention job's fee) /
  (chance of success × runs of the invented copy)*. That is the cost per run of a failed attempt spread over the
  successes, an expectation, not a guarantee.
  - The datacores, their quantities, the base chance and the copy's runs are the SDE's.
  - Datacores and decryptors are bought at the analysis's **material price basis**.
- **The Tech I copy is made by the user** with a copying job from the Tech I original. The original costs nothing when
  NPCs sell it, as today. Each attempt uses one run of the copy, so the cost per attempt is one run of copying.
- **A Tech I original no NPC sells** (29 inventable Tech II products on 2026-12-02: the Triglavian and EDENCOM lines,
  such as the Kikimora, Vedmak and Leshak, the Vorton and Entropic weapons, condenser packs and exotic plasma): one run
  of its **Tech I copy is priced from contracts**, by the rule for a [Tech I blueprint no NPC sells](#the-ranking), and
  with no offer the invented item is **unobtainable** (the developer, 2026-12-02). Those copies come from **loyalty
  point stores as ME 0 / TE 0 copies** (the developer), so a contract price stands in for what the store charges.
  Pricing an LP store offer is [later](#later).
- **Decryptors: the best for each item.** Each item is costed with **no decryptor** and with **each of the 8**
  (the SDE's *Generic Decryptor* group), and the one that gives the **lowest cost per unit** is used and named. A
  decryptor changes the chance, the copy's runs and its ME and TE, so the materials change too.
- **ME and TE of an invented copy:** 2 and 4, plus the decryptor's.
- **Skills at V** (the developer, 2026-12-02): invention's two science skills and its encryption skill, and copying's
  skills, until a character's skills can be applied ([#71](https://github.com/tvogel8570/EveAssist/issues/71)). The
  manufacturing skills are the analysis's builder's, as now. With all at V the margins are a best case.
- **One copy a job.** No manufacturing job is larger than one invented copy's runs: 10 runs of a ship from 1-run copies
  are 10 jobs, and materials are rounded up for each job, as in the game.
- **A research facility.** An analysis has a **second facility, for copying and invention**, apart from the one it
  builds in (the developer, 2026-12-02). A new analysis copies it from a new **default research facility** in the
  [project defaults](projects.md#project-defaults), as it copies the build facility. **Built** 2026-12-03 as a setting
  (step 4a of [Invention](../architecture/invention.md)); the costing uses it from step 4b.
- **Cost indices per activity, typed.** A facility gets a **copying** and an **invention** system cost index, typed like
  its manufacturing one (the developer, 2026-12-02; [Per activity](projects.md#system-cost-index-of-a-wormhole-system)
  said they would come with the work that needs them). **Typed now, from ESI later:** projects.md says a known-space
  system's index comes from ESI, which the code does not do for manufacturing either
  ([#103](https://github.com/tvogel8570/EveAssist/issues/103)). The fees are charged on **2% of the estimated item value**
  ([Costing components](costing-detail.md)).
- **Marked as an estimate** until the [readings](costing-detail.md#8-invention-and-copy-readings) confirmed the chance
  formula and the copying and invention fees. The developer removed the warning on 2026-12-06. The cost still rests on
  expected attempts, which the breakdown says.
- **Invented parts** join the [parts switch](#how-an-item-is-costed) like any other (the developer, 2026-12-02): built
  by invention when that is cheaper than buying, under *cheapest*. Each of the 12 Polarized weapons needs its Tech II
  counterpart, and 93 faction and 9 officer items need one too.
- **Invention time** has a **column of its own**: the expected copying and invention time for the item's runs. Build
  time stays the manufacturing jobs (the developer, 2026-12-02).
- **The breakdown** shows the decryptor chosen, the chance, the runs of a copy, the attempts expected for the item's
  runs, and the cost of the datacores, the decryptor, the Tech I copy and the two fees.

### Filtering a result

Decided with the developer on 2026-12-03 (option C of [the mockup](../mockups/analysis-filtering.html)). **Built** 2026-12-03.

- **A stored result can be filtered without running again**: by the item's **name** (contains, ui-conventions' search
  box), its **market groups** (a tree of the groups in the result, with counts, any number ticked), its **tech level**,
  **only invented** items, and **hiding items with no figure** (the ⛔ warnings). The developer asked for it after
  finding no ships in the first 200 rows of a run of every group: they rank 241st and below by margin.
- **A panel beside the list**, starting at the result, below the Groups and Costing and selling sections, which decide
  what is run. The filters only choose what is shown: no Save, no run, and the result is never out of date for them.
- **Kept with the analysis**, as the volume filters are.
- **Two layouts of the same filters, both kept** (the developer, 2026-12-03): the panel beside the list (option C) and
  chips above it (option B: a chip for each top group and each tech level, with their counts). A switch above the result
  chooses, kept in the browser; without script it is the panel. Only the layout in use is sent, and switching carries
  what is chosen across. The chips offer the top groups only.
- **Tech levels are those the SDE gives: I, II and III.** Faction, storyline and officer items are tech I here (only
  invention and tier three change the level), so the mockup's separate *Faction* choice is not offered; it would need
  the SDE's meta groups.
- **The panel's counts are of the whole result**, whatever is filtered, and what it hides is said as *not matching the
  filters beside the list*, before the volume filters count what they hide of the rest.

## What it would sell for

- The user **chooses the selling basis**, which sets the price the products fetch and **the fees to start from**
  (changed by the developer on 2026-11-29):

  | Basis | Revenue at | Sales tax | Broker fee | Flat fee |
  |---|---|---|---|---|
  | Sell order | Jita sell | 3.375% | 1.5% | 0 |
  | Sell to buy orders | Jita buy | 3.375% | 0 | 0 |
  | Contract | Jita split | 0 | 0 | 10,000 ISK |
  | None | Jita sell (confirmed 2026-11-29) | 0 | 0 | 0 |

- The market figures are **worked out from trading skills and standings** in a station:
  - **sales tax** = 7.5% × (1 − 0.11 × Accounting level);
  - **broker fee** = 3% − 0.3 × Broker Relations level − 0.03 × faction standing − 0.02 × corporation standing, in
    percentage points, with **unmodified** standings.
  The skills' figures are those of the SDE's skill descriptions and the broker's base. The standings' coefficients are
  **the community's**: CCP does not publish them, and they have **not been checked in game**.
- **For now both skills are taken at V and the standings at 0**, so standings have **no effect** (the developer,
  2026-11-29). They are filled in when a character is applied to an analysis, later.
- **All three can be changed**, and what stands is applied, whatever the basis. Choosing a basis fills them in again.
- **A flat fee is paid once for each item's batch** of runs (10, or 1), as one contract for it would be, and each unit
  carries its part.
- **A new analysis starts with the sell order** and its fees.
- Working the fees out from a character's skills and standings ([Fees](market-logistics.md#fees)) is later.

## The ranking

- Ranked **by margin %** first, with **daily sales volume shown** as a column and a **minimum-volume filter**. Daily volume is
  **averaged over 15 days**.
- **Minimum volume, two filters, both adjustable** (the defaults come from [measuring real data](#minimum-volume)): an
  item must have **traded on at least 10 of the 15 days** and **at least 10M ISK a day**.
- **Items without a margin** (a missing price, or a blueprint with no price) can be **included or excluded with a
  checkbox**, ticked at first (2026-11-29). When included they are listed last.
- **Sales history is kept** day by day for a rolling 60 days, and as a **summary of each month for 5 years**: units
  traded, days traded, the average price weighted by units, the highest and lowest price and the number of orders
  (2026-11-29). A summary was chosen over keeping the 1st of each month, which had no trade for 26% of item-months in 12
  months of Forge history for 462 Tech I items, and where the 1st had a trade, its price was more than 10% from the
  month's average 52% of the time.
- An item whose **sales history is not collected yet** is **shown and marked**, not hidden (2026-11-27).
- **ESI's daily average is not defined** in its specification, and is not always a plain average of the units traded: in
  saved history, **2.3%** of 85,832 item-days had an average that no set of trades between the day's low and high with
  at least one unit at each could give. What is worked out from it (the 15-day average, ISK traded a day, the monthly
  average and the price warning) is an **estimate**. A day's or month's **high and low can come from one unusual
  trade**.
- **A warning** on an item whose sell price is **1.3 times its traded average or more**.
- **Tech I items whose blueprint cannot be bought are hidden**, and **a switch shows them, marked**. A blueprint counts
  as one that cannot be bought only if **no NPC corporation sells it and no public contract offers it**
  (changed 2026-11-30, [checked](#checking-the-blueprint-rule); it was "has no market group"). The rule does not apply
  to Tech II that **can be invented**, whose blueprints are copies by nature, **nor to the Polarized weapons**, which are
  always [costed from contracts](#tech-ii). It **does apply to the other Tech II that cannot be invented**
  (2026-12-02, see [Tech II blueprints](#tech-ii-blueprints)).
- **A Tech I blueprint, or a Tech II one that cannot be invented, that no NPC sells and contracts do offer** is charged
  at its
  [contract price per run](market-logistics.md#contract-prices), and the result is **marked as rough**. The item is
  **costed at the ME and TE of the copies that were priced**, not at the default for its kind, because the copies offered
  are [nearly all ME 0](#checking-the-blueprint-rule). Faction and storyline items follow the same rule.
- **A blueprint NPCs sell has no cost counted**, and **the page says so**.
- **No further protection against odd prices** for now. The breakdown shows the prices used.
- **No cap by share of volume.** The earlier 10% share is dropped for now.
- **A part whose blueprint no NPC sells** follows the same rule as an item (2026-11-30): charged at the contract
  price per run when contracts offer it, and otherwise bought.
- **The price warning compares the price the selling basis uses** (sell, buy or split) with the traded average
  (2026-11-30).
- **The filters apply at once** and are saved with the analysis (2026-11-30).

### Columns

Margin % (on the selling price, as [projects](projects.md) define it), profit per unit, cost per unit, units traded a
day, ISK traded a day, days traded, build time, invention time ([Invention](#invention)) and warnings.
- **This changes** the earlier requirement, which ranked by profit per day capped at a share of the daily volume
  ([Demand check](market-logistics.md#market-features)).
- **Calculated on demand.** Market data is collected in the background, a ranking is worked out when the user asks, and
  it shows how old its data is.

## Our own price history

Asked by the developer on 2026-11-29. EveAssist builds its own history from the order book it loads every 30 minutes,
**beside** ESI's market history. **Collection is built** (2026-11-29); nothing reads or shows it yet. It cannot be filled
in for the time before collection starts.

- **What it is for, in order:** **1. volatility**, how much an item's price moves; **2. unusual prices**. **Sales volume
  is left out**: too much is missing to work it out from orders.
- **What is measured:** prices **offered and bid**, not trades. The suggested price to track is each load's **5% sell and
  buy price**, which resists joke orders.
- **Both timescales.** For each day, the number of loads and the **mean, standard deviation, median, high and low** of the
  prices of that day. Volatility from day to day comes from those days.
- **Items:** the **buildable products** the market sells **and the materials** they are built from, about 4,600 types.
- **Unusual** first means **against the item's own past**: today's price far from its median over recent days, measured
  in its usual variation. It needs some days of data before it can say anything. Odd single orders are not looked for.
- **Kept like ESI's history:** daily rows for a rolling **60 days**, and **monthly summaries for 5 years**.
- **The volatility figure** is the standard deviation of the daily median price over the last **15 days**, as a
  percentage of their mean, with the **average movement within a day** beside it.
- **The threshold for unusual** is decided from two weeks of collected data.
- **Both sides are kept**, and the one **matching the analysis's selling basis** is shown.
- **Shown** as a volatility column and an unusual-price warning in the results, and both in the breakdown.
- **A day with fewer than half of its 48 loads** (the app was down) is used and **marked**.

## From a row of the result

- **Open the breakdown**: materials, job costs, fees, the prices used and the warnings, so the user can check why the
  item ranks where it does.
- **Start a project** from the marked items (see [Marking items](#marking-items)), with **current prices** (fetched when it starts, the developer, 2026-12-06: the analysis keeps one unit price for each bought item, and
  a project needs both sides), and **the parts it bought** marked buy (see [Build or buy carried over](#build-or-buy-carried-over)). A
  project no longer needs a plan first; a plan is a second, optional way to keep the items.
- **Export CSV** of the whole ranking.

Starting a project from the result was not asked for at first. The developer asked for a way to choose items to build on
2026-12-04 (see [Marking items](#marking-items)).

## Marking items

Decided with the developer on 2026-12-04, from four options: a project per item, adding items to a plan, marking items in the
analysis, and one project from several items. **Marking comes first.** The order after it was changed on 2026-12-06: **marking, then a
project, then (optional) a plan.** The first decision put a plan between the marks and the project, which is one more step for a
user who knows what to build, and a plan costs at ME 10 / TE 20 and cannot carry what the analysis chose per item, so a project
made through it would not match the analysis that found the items. A plan stays as the way to keep a recipe, and a project still
starts from one as today. Before items go to a project or a plan, **plans and projects cost invention**
(the developer chose this over a warning or Tech I only): until then an invented item would be costed there as if its blueprint
were owned, and its cost would not match the analysis.

- **A star at the start of each row** marks the item, or takes the mark off, at once, without opening the row. A marked item's star
  is filled, and says when it was marked and at what margin.
- **A mark is kept by item and outlasts the runs** that replace the result, with **the margin the item had when it was marked**. A
  marked row whose margin, as the page shows it, has moved since says what it was ("was 93.8%"), so a later run shows whether a
  marked opportunity holds.
- **"Marked only"** lists the marked items, beside the other filters and kept with them. It is always offered, with a count.
- A mark is **the user's note on the result**, not an edit of what is run: it does not make the result out of date.
- Marks are what the user chose, so they are **in the account export** and deleted with the analysis and the account. Support may
  not read them, as the other analysis tables.
- **Next, decided 2026-12-06:** **one project from all the items marked at the moment the user chooses "Start a project"**, a
  multi-item project, with no plan first. The invention costing it needs is built.
  - **Quantity:** the item's `unitsMade` in the analysis (decided 2026-12-06), changeable in the dialog and on the project afterwards.
    **A quantity of 0 in the dialog leaves the item out** (the developer, 2026-12-08): the item keeps its mark and has no say in what
    the others buy or how their parts are built. The dialog dims its row and counts the items left on the button, which is off when
    every quantity is 0.
  - **What it carries from the analysis:** the parts it bought marked buy, **each built item's blueprint terms** (ME, TE and cost per run, as the analysis costed it, so
    that a capital ship, a Tech II item with no invention or a copy bought from contracts is not costed at ME 10 / TE 20 and no blueprint
    cost; a part built for several items takes the dearer), and current prices. **Its facility, builder and selling are the account's project
    defaults until a later step carries the analysis's**
    ([Build or buy carried over](#build-or-buy-carried-over)).
  - **What it keeps for comparison:** each item's **cost and profit (margin) as the analysis worked them out**, stored on the
    project's item as figures, so the project page can show them beside its own. **There is no link back** to the analysis: the
    project does not name it, so deleting or running the analysis again changes nothing in the project, and the export and
    account deletion gain no new relation.
  - **Marks stay** after the project starts (decided 2026-12-06), since a mark is the user's note on the result. Clearing them is
    the user's choice.
  - **Later and optional:** the same marked items added to a plan (new or existing), or a plan saved from a project, for the user
    who wants a recipe to reuse. Its rule for a part bought for one item and built for another is under [Build or buy carried over](#build-or-buy-carried-over).

### Build or buy carried over

Asked for by the developer on 2026-12-06, after comparing a project of 10 Arazu with the analysis that found it. The two cost
the invented copies the same to the cent. The project still cost 991,136 ISK a unit more, only because the analysis (parts:
*cheapest*) bought the Celestis hull, the Magnetometric Sensor Clusters and the R.A.M.- Starship Tech, which were cheaper on the
market than built, and the project built them, as it builds every part not marked buy.

- When items leave an analysis for a plan or a project, **each part the analysis bought for them is marked buy** there: every
  part under *buy*, and under *cheapest* each part whose market price was lower. Under *build*, nothing is marked.
- What the analysis built stays built, and the user can still change either in the plan or the project afterwards.
- The plan or project then costs with its own prices, so a part that has become cheaper to build since is not switched back on
  its own.
- **Several items (decided with the developer, 2026-12-06):** one part can have been bought for one item and built for another,
  while a project or a plan buys or builds a part for all its items. **A part is marked buy only when every item that uses it
  bought it**; otherwise it stays built. So the result is never cheaper than the analysis said.

## The page

Chosen by the developer on 2026-11-27 from [the first mockup](../mockups/market-analysis.html), and shown in
[the second](../mockups/market-analysis-page.html).

- **Settings in collapsible sections above the results**, as on a project.
- **The breakdown opens in a panel at the right.** A row that opens it **looks clickable**, with an **accent circle at
  its start**, as on a collapsible section.
- **Room for the panel:** on a window **1440 px wide or more, the page widens** and the panel sits beside the table.
  **Below that the panel lies over the table.**
- **All the agreed columns**, and **every column sorts**.
- **A breadcrumb leads back to the list of analyses.**

## Later

- Everything buildable, and the user's own blueprints with their real ME and TE (needs `industry` to read the blueprints
  that `inventory` holds, the same gap as [projects](projects.md) step 5).
  - **Tech II originals first** (the developer, 2026-12-03, who has several researched to ME 10 / TE 20). An item whose
    Tech II original the user owns is costed from it: **no invention** (no datacores, decryptor or failed attempts), the
    original's ME and TE, and no blueprint cost beyond any depreciation per run. Its margin can differ much from the
    invention-based one. [Invention](#invention) is built so that an owned blueprint is one more source of an item's
    blueprint cost beside NPCs, contracts and invention.
- Pricing a Tech I copy from a **loyalty point store** (LP and ISK), for the Triglavian and EDENCOM lines.
- A blueprint cost per run **typed for an item**, in place of invention, for a user who buys the copies (the
  developer, 2026-12-02).
- Tech III. It is left out of the first version.
- Fees from a character.
- Past results of an analysis, to see how margins change.

## Facts that shape the design

Measured on 2026-11-26. They will change.

- The SDE loaded in development has **4,054** published products with a published manufacturing blueprint.
- ESI's `market-order` limit is **12,000 tokens per 15 minutes** for each IP address, and a successful request costs 2.
  The Forge's **whole order book** was **420 pages**, so 840 tokens. Asking item by item for thousands of items would
  use the whole allowance or more.
- Sales history is one request per item. No rate limit was found for it in ESI's OpenAPI spec or in the developer
  documentation. About 730 requests at roughly 7 a second drew no refusal, and the answers carried only the **error
  limit** headers. A higher rate was not tried. Later (2026-11-29) a pass read **4,030 items in 2 m 52 s**, about 23 a
  second, with none failed.

## Minimum volume

Asked by the developer on 2026-11-26. Measured that day on real data: Tech I items with a market group, priced from a
snapshot of The Forge's sell orders, with sales over the 15 days to 2026-11-25. A day without a trade counts as zero.

**How it was measured, and its limits.** Margin was *(lowest Jita 4-4 sell price − materials at the lowest Jita 4-4 sell
price, ME 10, every part bought) / the sell price*, with **no job fees, sales fees, hauling or blueprint cost**. The app
prices differently (a volume-weighted share), so its figures will differ. One day's snapshot.

**1. A margin ranking needs a blueprint filter first.** Some blueprints are not sold on the market. Gnosis and Praxis
list **1 Tritanium** as materials, so they show a 100% margin. Of the 25 highest margins among all 1,630 priced items,
**23** had a blueprint with no market group (38 of the top 50). Some of these items trade heavily, so a volume minimum
does not remove them.

A blueprint's market group is only a rough sign of whether it can be bought:

- 219 of 1,718 Tech I products have a blueprint without one. How each of those blueprints is obtained was **not
  checked**, and some may be ordinary to get as copies.
- **It must not be applied to Tech II:** 872 of 940 Tech II products have a blueprint without a market group, because
  those blueprints are copies.

**2. Without a minimum, the top of the list is mostly unsellable.** Among those 1,441, in the **top 50** by margin:

| | Count of 50 |
|---|---|
| Traded on fewer than 10 of the 15 days | 38 |
| Sell price at least 1.3 times the traded average, or no sale at all | 32 |
| Under 1M ISK profit a day, even if every unit traded were theirs | 25 |

The median item of that top 50 sold **0.1 units a day**.

**3. What each minimum does** (a random 300 of the 1,441 for the share kept):

| Minimum | Share of all items kept | Of the top 100 by margin kept | Of the first 20 kept, under 1M ISK a day |
|---|---|---|---|
| None | 100% | 100 | 12 |
| Traded on ≥ 10 of 15 days | 72% | 32 | 1 |
| ≥ 10 units a day | 67% | 36 | 1 |
| ≥ 10M ISK traded a day | 67% | 40 | 0 |
| ≥ 50M ISK traded a day | 48% | 18 | 0 |
| ≥ 10 of 15 days **and** ≥ 10M ISK a day | 55% | 17 | 0 |

In that random sample the median item traded **54 units** and **48M ISK** a day; a quarter traded under 4 units or 4.7M ISK.

**Decided 2026-11-26:** the defaults in [The ranking](#the-ranking). Why they take this form:

- **ISK, not units.** A units minimum treats ammunition and ships alike: 10 units a day would drop a ship that sells 7.5 a
  day, about 4 billion ISK of trade a day.
- **Days traded** catches an item with one large sale in an otherwise dead market.
- **The warning** catches a margin that rests on a sell order nobody is paying.

## Checking the blueprint rule

Checked 2026-11-26 against the development database: public contracts of **The Forge only**, whose list ESI caps (see
[ESI](../architecture/esi.md)). Another day or region will differ.

Of the **219** Tech I products whose blueprint has no market group, contracts offered **113** blueprints (all as copies,
none as originals) and **106** not at all.

| Highest margins, from [the first measurement](#minimum-volume) | No market group | Hidden by the rule | Still shown |
|---|---|---|---|
| Top 25 | 23 | 20 | 3 |
| Top 50 | 38 | 27 | 11 |
| Top 100 | 56 | 35 | 21 |

**The rule alone does not do its job.** After the rule and both volume filters, **12 of the first 20** results by margin
have a blueprint found only on contracts, and **Gnosis is still first at 100%**. Its copies were offered at 700M ISK for
5 runs (140M a run), against a sell price of about 45M: the margin shown is wrong because **the blueprint's cost is not
counted**.

**Decided 2026-11-26:** such a blueprint is charged at its contract price per run.

**The copies on offer are poor ones.** Of the 113 blueprints, **109** were offered only at **ME 0**, 112 had a copy at
ME 0 / TE 0, and **1** had a copy at ME 10 / TE 20 or better. A contract price uses copies at least as good as the ME and
TE asked for, so asking at the [Tech I default](#how-an-item-is-costed) would find almost no price.

### Having a market group was not enough

Measured 2026-11-30 with the filters built, on the development database. The highest margins were still items whose
blueprint **has a market group and cannot be bought**, such as faction Bastion Modules and 'Dunk' Salvage Drone: 12
listed items showed a margin over 90%.

The SDE table `crpNPCCorporationTrades` lists what NPC corporations trade. Against live public sell orders in **ten
regions** (an NPC order lasts 365 days):

| Blueprints with a market group, of published level one products | With an NPC sell order |
|---|---|
| Listed in the table (a sample of 60) | 60 |
| Not listed (all 37) | 0 |

With "no NPC sells it" as the rule, **1** listed item showed a margin over 90%, and it used a contract price. The
developer decided on the new rule that day. The figures above this heading are from the **earlier rule**.

## Tech II blueprints

Checked 2026-12-02 against the development SDE and that day's public contracts of The Forge. Published products whose
item is in the Tech II or Structure Tech II meta group, made from a published blueprint.

**Most can be invented.** Of **1,068** such products, **1,048** have a blueprint that an invention job makes from a Tech
I blueprint (`industryActivityProducts`, activity 8). 1,065 have a market group.

**Twenty cannot.** None of their blueprints is sold by an NPC corporation:

| Blueprints | In contracts | Offered as |
|---|---|---|
| The 12 Polarized weapons | 23 to 84 contracts each | Copies only, 1 to 10 runs, all ME 0 / TE 0 |
| Monitor, Enforcer, Pacifier, Marshal | 5 to 112 contracts each | Copies only, 1 run, ME 0 / TE 0 |
| Chameleon, Whiptail, Hydra, Tiamat | None | |

All **594** blueprints offered were copies at ME 0 / TE 0. EVE's help center says Sleeper Caches "are the only locations
where blueprints for polarized weapons may be found" (article *Sleeper Cache*, read by the developer on 2026-12-02). The
dev blog it links to (2014-11-11) does not say whether they drop as copies or with what runs. **The SDE does not mark
them**: they are in the ordinary weapon groups, with meta level 9, so they are known by
their ids. **Not checked:** where
the eight ships' blueprints come from, and whether another day's contracts offer the four that had none.

**Tech II components.** The 47 Advanced Components (Amarr, Caldari, Gallente, Minmatar, Upwell) and 43 Advanced Capital
Components have **no meta group**, so the analysis counts them as level one. NPCs sell their blueprints, except those of
the **3 Triglavian** capital components, which follow the Tech I rule for blueprints no NPC sells. A stored run of every
branch held **122** construction and capital construction components.

### What invention would need

Looked into on 2026-12-02, before [Invention](#invention) was decided. The facts it rests on.

The cost of one run of an invented copy is *(datacores + decryptor + the Tech I copy + the invention and copying job
fees) / (chance of success × runs of the invented copy)*.

| Needed | Source | Seen |
|---|---|---|
| The Tech I blueprint and its datacores | SDE, `industryActivityProducts` and `industryActivityMaterials`, activity 8 | Incursus → Ishkur: 2 + 2 datacores |
| Base chance of success | SDE, `industryActivityProbabilities` | Incursus 0.30, Vexor 0.26, Damage Control I 0.34 |
| Runs of the invented copy | SDE, the invention product's quantity | Ships 1, modules and drones 10 |
| Skills | SDE, `industryActivitySkills`, activity 8 | Two science skills and one encryption skill |
| Decryptors | SDE, attributes 1112, 1113, 1114 and 1124 (chance, ME, TE, runs) | 64 published. Accelerant ×1.2, +2 ME, +10 TE, +1 run |
| Job times | SDE, `industryActivity` | Incursus: copying 4,800 s, invention 63,900 s |
| Datacore and decryptor prices | The price snapshot | Every Jita item is in it |

What is missing:

- **The chance formula is not in the SDE.** The community gives *base × (1 + (science 1 + science 2) / 30 +
  encryption / 40) × decryptor*. It has **not been checked in the game**.
- **Copying and invention job fees** use a 2% base, not the EIV ([Costing components](costing-detail.md)), and have
  not been read in the game. The costing builds manufacturing fees only.
- **Each activity has its own cost index.** A facility holds one, for manufacturing.
- **The science and encryption skills** are not among the builder's skills. They could be taken at V, as the trading
  skills are, until a character's skills are read ([#71](https://github.com/tvogel8570/EveAssist/issues/71)).
- **A decryptor changes ME and TE as well as the chance and runs**, so choosing the best one means costing each item
  once without and once with each decryptor.
- **Eight decryptors.** The SDE's *Generic Decryptor* group has 8 items on the market (Accelerant, Attainment,
  Augmentation, Optimized Attainment, Optimized Augmentation, Parity, Process, Symmetry), with chance, runs, ME and TE
  modifiers such as Accelerant ×1.2, +1, +2, +10. The 20 Sleeper, Takmahl, Talocan and Yan Jung items on the market in
  other decryptor groups carry values that do not read as invention modifiers, and are left out. What they are for was
  not checked.
- **The Tech I copy**: the copying job and its original, or a contract price.

## How long a run takes

Measured 2026-11-27 on the development computer (WSL, 32 threads, one thread used), with a throwaway program that calls
the application's costing classes on the loaded SDE and that day's order book. *Cheapest* does not exist in the
application, so the program chose build or buy itself. Each item was costed for 10 runs, with one facility.

| Costing all 4,030 items with a market group (4,029 succeeded) | Fresh process | Warmed up |
|---|---|---|
| Parts bought | 0.06 s | 0.02 s |
| Cheapest parts | 0.9 s | 0.3 s |
| Parts built | 1.0 s | 0.8 s |

| Market data | Measured |
|---|---|
| Fetch The Forge's whole order book, 8 requests at a time | 418 pages, 418,000 orders, 99 MB, **47 s** |
| Store its 343,000 Jita 4-4 orders (an empty Postgres, one table and one index) | 0.5 s |
| Read and price the 4,642 item types a full run needs | 0.2 s |
| Sales history, one request per item at about 7 a second (from [the earlier measurement](#facts-that-shape-the-design)) | about **10 minutes** for 4,000 items, estimated. Measured 2026-11-29: **2 m 52 s** for 4,030 |

- **A run is fast enough to wait for**, even over everything buildable. **Collecting market data is the slow part** and
  belongs in the background, as already decided. A sales history that is missing would make a first run wait minutes.
- **One item took most of the time**: the Upwell Palatine Keepstar, 0.2 to 0.9 s.
- **Not measured:** reading an analysis's settings, contract prices, storing and showing a result, or several users at
  once.
- **Found on the way:** 40 published recipes (old starbase structures such as the Silo) need **only the product
  itself**. The current plan and project costing give them a **cost of 0**. None of their blueprints is on the market or
  was offered on contracts, so the [blueprint rule](#how-an-item-is-costed) hides them, but the switch would show them at
  a 100% margin. One product, the Apotheosis, has a blueprint with no materials.

## Privacy

Named analyses are new data held for an account. They belong in the account export and the privacy statement, which do
not yet cover projects either ([#70](https://github.com/tvogel8570/EveAssist/issues/70),
[#63](https://github.com/tvogel8570/EveAssist/issues/63)).

## Open questions

1. **The threshold for unusual:** how far from the median, in the item's usual variation, over how many days? To be
   decided from two weeks of [collected prices](#our-own-price-history).

The questions on invention were answered on 2026-12-02 and moved into [Invention](#invention).
