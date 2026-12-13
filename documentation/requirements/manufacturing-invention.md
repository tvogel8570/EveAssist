# Manufacturing and Invention

Status: draft, interview in progress.

## Goals

Planning, tracking and profit analysis all have equal weight.

- **Plan**: choose one or more products and quantities, then get the full material tree, the jobs needed and their cost.
- **Track**: see running and finished jobs for all characters in one place, with alerts.
- **Analyse**: rank what is worth building, using the user's blueprints, skills, facilities and current prices.

## Profit ranking

Specified in [Market analysis](market-analysis.md) from 2026-11-26, which replaces what follows. Where they differ, that document applies: it ranks by margin % first and starts
with chosen market groups.

- A toggle limits the ranking to products the user can build from their own blueprints (imported or hand-entered,
  plus what they can invent from them), or shows everything buildable in the SDE.
- The ranking can be sorted by volume-capped profit per day (see [Market and logistics](market-logistics.md)),
  margin % and profit per unit.
- Filtering by manufacturing group or market group comes later.

## Build tiers

All of these are in scope:

- Ammunition and consumables (charges, scripts, boosters, fuel and similar)
- T1 ships, modules and components
- T2 through invention: datacores, decryptors, success chance and T2 components
- T3 through reverse engineering: relics, strategic cruisers, T3 destroyers and subsystems
- Capital components, capital ships, Upwell structures and structure rigs

## Blueprints

- Owned BPOs and BPCs are imported from ESI for each character, with ME, TE and remaining runs. Corporation blueprints
  of the user's own corporations follow corporation assets (see
  [Pilot inventory](pilot-inventory.md#corporation-assets-of-your-own-corporations)), and sharing them is for the group phase.
- The user can also enter blueprints by hand, for example a blueprint they plan to buy or research, so it can be used in
  plans and profit analysis.
- Imported and hand-entered blueprints must be told apart.

### Blueprints page

Decided with the developer on 2026-11-17, and built the same day from the table mockup
(`documentation/mockups/blueprints-page.html`). Blueprints have a page of their own (`/blueprints`), and it is the main
place to see and work with them, like the blueprint window in the game.

- **One row per blueprint**: a tick box, its type, BPO or BPC, status, ME, TE, runs (for a BPC), the character or
  corporation that holds it, and where it is. The place, container and hangar are worded as in
  [Pilot inventory](pilot-inventory.md#browse-view), because each blueprint is matched to its asset row by item id.
- **Not matched yet.** ESI's blueprint and asset lists are cached apart, so a blueprint can arrive before its asset row.
  Such a blueprint is still shown: its place is named from its own location id and marked "not matched yet".
- **Status.** The column is there, but industry jobs are not read yet, so every blueprint shows "Under development".
  Manufacturing, copying, ME and TE research and invention come when industry jobs are fetched, with their own
  scopes.
- **The holder has its colour** (the developer decided on 2026-11-18). The holder's name has a square of the holder's
  colour in front of it, the same colour as in the bars of the inventory page: the characters in the order they were
  linked, then the corporations by name. A corporation's colour is its place among all the account's corporations, not
  among the ones this page shows, so it matches the inventory page even though this page leaves some out
  (`HolderColors`).
- **Search, sort and filter**: by text, type, BPO or BPC, status, a minimum ME or TE, holder, or originals that still
  need research. As on the inventory page, the address is the filter, and the menu link brings the page back with the
  filter it last had in the session (see [Pilot inventory](pilot-inventory.md#browse-view)). The order in which the parts of a filter were chosen does
  not matter: a search, a kind, a tech level and a sort give the same list and the same address whichever came first.
  The server says the address for each change of the filter, and the hidden fields of the form (sort, direction, type
  and tech level) are made new with every list, so a later change does not forget an earlier one.
- **Paged like the inventory page** (the developer decided on 2026-11-17, with 14,000 blueprints in the first real
  account). The list shows 100 rows, "Show more" adds 100, and it stops at 1,000 with a note to narrow the filters. The
  summary says "Showing 300 of 14,213 blueprints", and the total is counted in the database for the current filter.
  A new sort order starts again at the first page, and a blueprint's drawer closes back to the page size it had. The
  tick box in the header picks the rows on screen. Export takes every picked row, however many pages they came from.
- **Tech level** (the developer decided on 2026-11-18). A row has a Tech column (T1, T2, T3, or a dash), and buttons
  above the table separate the list: All, T1, T2, T3 and **No tech level**, each with how many blueprints it holds under
  the other filters (a level with none has no button). The level is the `techLevel` attribute (422) of what the
  blueprint makes. A Structure item that has none is read from its meta group: Structure Tech I and Structure Faction
  are T1, and Structure Tech II is T2. What has no tech level in the game, mostly components, fuel blocks and tools,
  is "No tech level" (15.6% of the first real account). The address carries it (`tech=0` to `tech=3`), so it is
  remembered with the rest of the filter, and the list can be sorted by it, with "No tech level" last.
- **Variant badge.** A different matter from the tech level: a small badge beside the blueprint's name for the meta
  group of what it makes, such as Faction, Storyline, Officer, Deadspace or Abyssal, and "Structure" for Upwell items.
  Tech I, Tech II, Tech III and items with no meta group have none. The two disagree in places (a Storyline item can be
  T2), which is why they are not one list. A filter by variant can follow when it is wanted.
- **Actions on ticked rows.** A menu offers Load into project (shown but off until the plan → project function defines
  its workflow), Show in Inventory, Export picked as CSV and Clear selection. Ticks survive filtering, and the server
  checks again that every picked blueprint belongs to the account.
- **Detail.** A blueprint's name opens a drawer over the list (its own address, `/blueprints/{itemId}`, so it can be
  linked; Esc or the backdrop closes it). It shows ME, TE, runs, holder and place, one run's materials at the
  blueprint's own ME next to ME 10 and the build time at its own TE next to TE 20, and the other blueprints of the same
  type the account holds. Another account's blueprint is not found.
- **Fetch state is one line** (the developer decided on 2026-11-17). Under the heading it says, for example, "16 holders
  · all up to date · read 20:23 UTC", "3 holders · 1 needs attention" (in the warning color) or "reading from ESI…".
  Opening it shows each holder's state, when it was read, how many blueprints it holds, and the characters that need
  authorization again. It stays open while the line is refreshed.
- **Corporations without a Director who can read blueprints are left out.** A corporation is listed, filtered on and
  read only when one of the account's characters is a Director of it with the corporation blueprints scope. For the
  others nothing is shown and ESI is not asked about the corporation (not even for its name, which the inventory page
  still reads for its own list). The Characters page is where a character is asked to authorize again.
- **Refresh** is the same button as on the Inventory page (one shared template), so changing its look changes both.
- **Fetch.** Character ME, TE and runs are read from `GET /characters/{id}/blueprints` (scope
  `esi-characters.read_blueprints.v1`), under the same rules as assets (see
  [Pilot inventory](pilot-inventory.md#fetching)). Corporation ME, TE and runs are read from
  `GET /corporations/{id}/blueprints` (scope `esi-corporations.read_blueprints.v1`) through a Director, alongside
  corporation assets. The character and corporation blueprint scopes are separate features, and each requires its
  corresponding assets feature. The developer accepts asking already-linked characters to authorize the new scopes
  again, since EveAssist has only one user; the page says which characters need authorization.
- **The inventory page links here.** Inventory keeps showing a blueprint as an item, tagged BPC or BPO. The item's name
  links to this page filtered to that blueprint type (`/blueprints?type={typeId}`), so ME, TE and runs are read here
  and not repeated in the inventory rows.
- **Loading into jobs.** The list of blueprints with their ME and TE can be loaded into jobs: the user picks a
  blueprint, and the job takes its ME, TE and remaining runs instead of the ME 10 / TE 20 a plan assumes. The page
  where jobs are set up is not designed yet (see [Open questions](#open-questions)), and plans keep costing at ME 10 /
  TE 20 (see [Plans](#plans)).

## Facilities

- Builds happen in Upwell structures that the user or their corporation owns.
- A facility records its structure type, rigs, system (for security status and the system cost index) and tax rate.
- NPC stations are a facility too, with no bonus, no rigs, a 0.25% tax and the services the user marks (decided
  2026-12-02, see [Projects, NPC stations](projects.md#npc-stations)). Public structures are not needed for now.
- The user sets a default facility per activity or product group (for example components in a Raitaru, ships in an
  Azbel). A plan uses the defaults, and the user can change the facility of any job.

## Intermediates: build or buy

- Each intermediate in a plan (components, T2 components and similar) is marked build or buy.
- A default rule sets the first choice, for example "build if cheaper than buying". The user can override any item.
- Reaction products are always bought for now and priced from the market. Reaction planning comes later.

## Skills and implants

- Each character's skills are read from ESI.
- Each character's industry implants are read from ESI and stored. The stored set is updated only when the user asks,
  so jumping to another clone does not change plans.
- Plans assign each job to a character, and that character's skills and stored implants are used for time, cost,
  invention chance and slot counts.

## Plans

- A plan holds one or more products, each with a number of finished units. Shared intermediates are added up across
  the products.
- The tool works out the runs. When a job needs more runs than one BPC has, or would run past the job length limit, the
  tool splits it into several jobs, and the user can change the split.
- Surplus from rounding and batch sizes (extra components, extra units) is listed for each plan and credited at market
  value in its cost.
- **Blueprint levels in a plan.** A plan costs every product, and every part marked build, as built from a blueprint
  with ME 10 and TE 20. It is a plan, not a record of what the user owns, so it does not look at the user's blueprints.
  Other levels are for projects and for the facility and skill effects described above.
- **One job per item in a plan.** A plan assumes each built item is made in a single job, so the materials are rounded
  up once for all its runs. This is the cheapest case. A job that is split into several smaller ones rounds up on its
  own and uses more materials, and an item with a small base quantity gets no ME saving at all (a job never uses less
  than one of a material for each run). The page says so. In a project, each built item has its own job size and the
  materials are worked out per job.
- **Invented items in a plan** (the developer, 2026-12-05 and 2026-12-06; decision P1 of
  [Invention in plans and projects](../architecture/invention-in-plans-and-projects.md#plans)). An item whose blueprint is
  invented is built from invented copies instead: at the copy's ME and TE (2 and 4 plus the decryptor's), **one job per
  copy**, each rounded up on its own, from the whole attempts expected to give the copies. The attempts' datacores,
  decryptors and Tech I copies bought from contracts are in the materials to buy. The decryptor is the one that makes the
  plan cheapest, and the plan has no copying or invention fees, so it costs these items a little less than an analysis does.
  The page says so. Runs needed shows the decryptor, the attempts and the copies of each such item, and its time is at the
  copy's TE.
- **Runs needed.** The plan has a section that lists, for each product and each part marked build, the total runs needed:
  the units the plan needs of it (for a product, the units asked for; for a part, the sum over everything that uses it)
  divided by the units one run makes, rounded up. Next to the runs it shows the units needed, the units made, the
  surplus and the time at TE 20 for all the runs. A plan shows no job count, since it assumes one job. Parts marked buy are not in this section, since
  they have no runs. They are listed with the materials to buy instead.

### Working with plans

Added 2026-11-10 at the developer's request.

- **New plan** can be started from the Plans list and from a plan's own page (a New button opens a small box for the
  name, because plans cannot be renamed yet).
- **Remove a product.** Each product row has a remove button. The plan is costed again at once, and a message says what
  was removed and offers **Undo**, which puts it back with the units it had and the prices the plan already had. A plan
  may be left with no products.
- **Units** are whole numbers from 1 to 1,000,000. Anything else is refused with the reason (a 0 says to use Remove), and
  the number the plan holds returns to the box, so the box never shows what the plan does not have.
- **Archive.** An archived plan is hidden from the Plans list until the user ticks **Show archived plans**, where it is
  marked and can be **restored**. It can still be opened and edited. Archiving is a status, not an edit, so it does not
  change the plan's version. It is offered on the list and on the plan's own page.
- **Delete.** A plan can be deleted from the list and from its own page, after a question that names the plan and says
  that its products and prices go with it. Delete cannot be undone, and the question points to archive as the way to keep it.
- An archived plan the user has not asked to see is not counted as "no plans yet": a list that is empty only because
  everything is archived says so.

### Trying a plan without an account

Decided with the developer on 2026-11-10. A visitor who has not signed in can build and cost a plan, so a new player can
see what EveAssist does before creating an account.

- **Its own page.** It is separate from the signed-in plan page, and it has no list of plans. The costing, ME 10 and
  TE 20, the build or buy choice, the runs needed and the total are the same as for a signed-in plan, and the two pages
  share the parts that show the results.
- **Nothing is saved on the server.** The plan is kept in the browser's own storage for that site. It survives closing
  the browser, but it is lost if the visitor clears the site's data or uses another browser or computer, and the page
  says so. The address is not used to hold the plan, because it is too short for a large plan.
- **No save, rename, archive, delete or list.** The visitor can start a new plan, which clears the page.
- **At most 10 products** in a plan, so that one visitor cannot ask for an unlimited amount of work.
- **Prices.** The page uses the prices the server already holds, however old, and asks for an item's price only when
  the server holds none. **Refresh prices** is not offered. The page shows how old the prices are and warns when they
  are stale.
- **Limits on fetching prices for visitors.** ESI allows 12,000 tokens per 15 minutes for the market orders of the whole
  app (see [ESI](../architecture/esi.md#jita-prices)), so every user shares one allowance, and a fresh fetch costs 2
  tokens. A plan of ten large ships needs about 100 to 150 items fetched when nothing is stored, and most plans need
  under 50. The starting limits, to be tuned against real usage, are:
  - **One visitor** (identified by network address) can have at most **200 items fetched per hour**. Beyond that the
    page uses stored prices only and lists the items it could not price.
  - **All visitors together** can have at most **1,500 items fetched per 15 minutes**, a quarter of the allowance. The
    rest is kept for signed-in users. Beyond it, visitors get stored prices only, with the same list.
  - An item whose price is already stored costs nothing against either limit.
- **No characters.** The page reads nothing about the visitor's characters, so it has no materials on hand.
- **Taking a plan into an account** when the visitor signs in is wanted but not required at first.

### Comparing material efficiency of a product

Decided with the developer on 2026-11-10. Many products are not made from a blueprint at ME 10: a capital ship or a T2
item is built from a blueprint whose ME is what research gave it, or what invention produced, while its parts are
made at ME 10. The tool answers which parts the product's ME actually changes, and by how much money.

- **The user enters the product, the runs of the product and two ME levels** to compare, for example 8 and 10.
- **Only the product's blueprint changes between the levels.** Its parts are taken as a plan takes them: ME 10, TE 20
  and one job for each part. The parts and their runs are worked out by a plan made from the product, so the user
  does not enter them.
- **The result is a list of the product's parts.** For each part it shows the units the product needs at each level
  and the ISK saved by the higher level over the lower. A part is valued as a plan values it: its Jita sell price when
  bought, or what it costs to build from its own materials at ME 10 when it is marked build. Parts that the two levels
  do not change are shown last, and the list says so when none changes. The list is ordered by ISK saved, the biggest
  first, so that the few parts that matter are at the top.
- **Rounding is the reason some parts matter and others do not.** A job takes whole units, rounded up once for all its
  runs, and never less than one for each run (see [Plans](#plans)). A part with a small base quantity, or a product
  with few runs, often needs the same units at both levels, so for one run only a few parts differ. With more runs the
  rounding spreads out and more parts differ, so the result is for the runs the user entered.
- **Only the ISK saved is shown.** The tool does not weigh the research time or the price of a better blueprint against
  it (see [Research](#research)).
- **It needs no blueprints of the user's own**, only the levels the user types, and no characters.

Not decided: where it sits (a page of its own, linked from a plan, is the proposal; projects could later open it with the
ME of the blueprint the user really has), and whether visitors without an account may use it.

## Research

- ME/TE research jobs on BPOs are tracked (running jobs, slots and finish times) but not planned. The tool does not
  weigh research time against its payoff. Copy jobs for invention are planned, as described under Invention.

## Invention

How market analysis costs an invented item is decided in [Market analysis](market-analysis.md#invention)
(2026-12-02): the best decryptor per item, a Tech I copy the user makes, skills at V and a research facility.

The tool helps with:

- **Decryptor choice**: compare decryptors, and no decryptor, by cost per successful run and per T2 unit built.
- **Run sizing**: how many attempts are needed to reach a target number of T2 units at the expected success chance.
- **BPC sourcing**: copy T1 BPCs from owned BPOs (including the copy jobs) or buy them.
- **Result tracking**: record actual successes and failures and compare them with the expected chance.
- **Leftover runs**: invented BPCs whose runs a project does not use stay available as blueprints for later plans. Their
  share of the invention cost goes with them. **Until tracking is built** (the developer, 2026-12-06), that share is credited
  to the plan or project that invents them: each charges only the runs it builds, and a plan's total says what it buys and
  what it credits.

## Reverse engineering

- Relic quality (intact, malfunctioning, wrecked), with its run count and success chance.
- Decryptor choice, compared the same way as for invention.
- T3 strategic cruiser and T3 destroyer hulls and subsystems as outputs.
- Relics are priced from the market like other materials. Relic availability is not tracked.

## Projects

Quoting a project (blueprints, facility, builder, fees, delivered cost and the price to a buyer) is specified in
[Projects](projects.md). What is below is the tracking side, which comes after it.

- A saved plan becomes a live project.
- Expected cost and profit are frozen when the project is saved. Current prices are shown beside them so the user can
  see the drift.
- The tool suggests matches between the project's jobs and ESI industry jobs (by character, blueprint and runs) as they
  start and finish. The user confirms or changes each match. The project shows what is left.
- Plans do not read assets from ESI. The user records materials on hand by pasting a list copied from the game (for
  example an inventory window).
- Materials on hand are one shared pool. Each project reserves what it uses, so the same item is not counted for two
  projects.
- Each project has one setting for when it ends: when all its units are sold (from wallet transactions and confirmed
  contract sales), or when the user closes it.
- Actual profit uses real sales (wallet transactions and confirmed contract sales, see
  [Market and logistics](market-logistics.md#contracts)) against the frozen expected material cost. Purchases are not
  matched to projects.

## SDE updates

- When a patch changes a blueprint, live projects keep the quantities they were saved with.
- Saved plans that use a changed blueprint are flagged, and the user re-costs them.
- SDE updates are done during an outage, so no open screen has to change while one is applied.

## Job slots

- The tool shows each character's used and free manufacturing, science and reaction slots and when running jobs finish.
- The user decides which character runs which job. The tool does not suggest assignments or build a timeline.

## Alerts

- Alerts are raised when a job finishes and when a project is blocked (its next job cannot start because materials or a
  BPC are missing). Contract alerts are described in [Market and logistics](market-logistics.md#contracts).
- Alerts are shown in the web app, on a dashboard and in a notification list.
- Email, Discord and other channels are not needed for now. Attack alerts are the exception: they go to Slack (see
  [Attack watch](attack-watch.md)).

## Prices and fees

Prices, the price basis and fees are defined in [Market and logistics](market-logistics.md).

## Open questions

- Blueprints: which page loads a blueprint into a job (a project's jobs, or an industry jobs page not designed yet),
  whether one blueprint can be loaded into several jobs at once, and when hand-entered blueprints are added to the
  Blueprints page.
- Where the material efficiency comparison sits: a page of its own that a plan links to is the proposal, and a project
  could open it with the ME of the blueprint the user really has. Whether visitors without an account may use it.
- Updating the stored prices in the background, so that a price is not old when someone opens a plan, is worth
  considering. It would help signed-in plans and the plan without an account. Not decided.
- How old a price must be before a plan warns that it is stale. The same age could serve both kinds of plan. The page
  without an account uses 24 hours for now.
