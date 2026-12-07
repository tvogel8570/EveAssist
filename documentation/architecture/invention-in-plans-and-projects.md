# Invention in plans and projects: design and build order

Status: **proposed**, drafted 2026-12-05; the developer decided P1 to P5 the same day (see [Decisions](#decisions)). **Steps 1 (the
shared code), 2 (project storage), 3 (project prices), 4 (project costing), 5 (quotes and documents), 6 (the project page), 7 (plans) and 8 (after the readings: the estimate warning removed, and a plan's
invention credit) are built**. It comes before starting a project from marked items
(first written as adding them to a plan): the developer decided on 2026-12-04 that **plans and projects cost invention first**, so that an invented item costs the
same there as in the analysis that found it ([Marking items](../requirements/market-analysis.md#marking-items)). It reuses what
[Invention](invention.md) built for the analysis (steps 1 to 5) and adds no new costing formula.

## The problem today

A plan and a project cost an invented Tech II item **as if its blueprint were owned**:

| | Analysis (built) | Plan (today) | Project (today) |
|---|---|---|---|
| ME / TE of an invented blueprint | 2 / 4, plus the decryptor's | 10 / 20 (`Costing.ME`, `TE`) | 10 / 20 (`ProjectItem.typed`), or what the user types |
| Blueprint cost per run | the invented copy's (`InventedCopy.perRun`) | none | 0, or what the user types |
| Largest job | one copy's runs | one job for all runs | the 30-day limit and the time bound |
| Datacores, decryptor, Tech I copy | priced, with the materials | not bought | not bought |
| Copying and invention fees | from the analysis's research facility | none (a plan has no fees at all) | none |
| Decryptor | the cheapest of none and the 8 | none | none |

So a Tech II item marked in an analysis at, say, 12% margin would show a much higher margin once it reached a plan, with
materials at ME 10, no datacores and no failed attempts. For the developer's own **Tech II originals** the plan's figure is
right, and a project can already say so by typing ME and TE with a cost of 0
([Blueprints](../requirements/projects.md#blueprints)). That case has to keep working.

## What does not change

- **The costing code.** `ProjectCosting` already costs an invented build: the analysis hands it a `ProjectBuild.Typed` with the
  copy's ME, TE, cost per run and `largestJob` (`ItemEvaluation.inventedBuild`). `InventionCosting` already works out every option.
  A project uses both as they are.
- **The formulas and skills at V**, as in [Invention](invention.md#what-it-works-out). The estimate warning was removed on
  2026-12-06 (P3, step 8). A character's skills
  come with [#71](https://github.com/tvogel8570/EveAssist/issues/71) for all three users at once.
- **Attempts are an expectation**, not rounded, as in the analysis: the cost of failed attempts is spread over the runs. Jobs to
  run each attempt are later work ([Projects, Later](../requirements/projects.md#later): "Invention, copy and research jobs
  inside a project"), and so is recording real successes.

## Shared code first

**Built** 2026-12-05 (step 1). The code that turns a type into its invented copies was private to the analysis
(`ItemEvaluation.invention` and `inventedWay`), and a project may not use `analysis`. It now lives where both can reach it:

- **`InventedBuilds`** (`industry.internal.costing.domain`, pure): for an invented type, its `Invention`: the options of
  `InventionCosting.options` (none and each decryptor), and the research facility's gaps for invention and for copying as its
  own `Gap` (`MISSING_INDEX`, `NOT_OFFERED`), which the analysis turns into its `ItemWarning`s. `Invention.usable()` gives the
  copies a type can really be built from: none where it cannot be invented, else the priced ones, and of those only the ones
  whose Tech I copy is bought where copying has a gap. `InventedBuilds.way(copy, manufacturing)` gives the `PartChoice.Build`
  of a copy: its ME and TE with the manufacturing job's facility and builder, its cost per run, and one copy's runs as the
  largest job. Skills are a parameter (`InventionCosting.Skills.ALL_FIVE` for both users today).
- **`FacilityAnswer` and `ResearchAnswers` moved** from `analysis.domain` to `costing.domain` unchanged (decided in the code:
  the smaller change). A project will turn its `ActivityTerms` into them, as `AnalysisRuns` does.
- **`TechOneCopies`** (`industry.internal.costing.application`, new) holds what was `BlueprintOffers.techOneCopies`: copied where
  NPCs sell the original, else a contract copy's price per run, else none.

No new module dependency: all of it stays inside `industry`.

## Projects

### Storage

**Built** 2026-12-05 (step 2), migration `V20261205_1424__project-invention`. Nothing is costed from it yet.

```mermaid
erDiagram
    project ||--o{ project_item : "built items"
    project }o--o| facility : "research_facility_id"
    project ||--o{ project_price : "prices, datacores and decryptors too"
    project {
        bigint research_facility_id "ON DELETE SET NULL"
        boolean invents_by_default "false for every project so far"
    }
    project_item {
        bigint project_id
        int type_id
        text blueprint_kind "typed, owned, invented (new)"
        int me "kept, unused when invented"
        int te "kept, unused when invented"
        numeric blueprint_cost_per_run "kept, unused when invented"
        text decryptor_choice "cheapest, none or chosen; only when invented"
        int decryptor_type_id "only when chosen"
    }
```

- **`project.research_facility_id`** (`ON DELETE SET NULL`), copied from `project_default.default_research_facility_id` when a
  project starts, as an analysis copies it (step 4a). One per project: a per-item research facility is not asked for. In the
  domain it is `ProjectInvention`, kept **beside** `ProjectConfig` and not in it, as the defaults keep their research facility
  beside theirs (decided in the code: both can move into the configuration in one later change). `Project.researchFacility`
  changes it in a Draft; a facility of another account is refused (`FacilityNotFoundException`), as for the default facility.
- **`project_item.blueprint_kind` gains `invented`**, with `DecryptorChoice` (P2): *cheapest*, *none*, or *chosen* with the
  decryptor's type. The table and `ProjectItem` both require a choice when, and only when, the item is invented, and a type
  when, and only when, one is chosen. An invented item **keeps its typed ME, TE and cost unused**, so that switching it back to
  typed finds them; `ProjectItem.invented(type)` starts at ME 10, TE 20, no cost and the cheapest decryptor.
- **P4 without touching existing items** (decided in the code, replacing the typed rows the first draft proposed, which needed
  the SDE inside a migration). `project.invents_by_default` says whether an item **with no row of its own** is invented when its
  blueprint is. It is false for every project that existed before step 4, and true for every project started since
  (`JdbcProjectRepository.create`). An item with no row then stays typed at ME 10 / TE 20 in every project started before,
  so none changes cost on its own, and no migration needs to know which items are invented.
- **Exported** with the project: `researchFacility`, `researchFacilityId` and `inventsByDefault`, and for each item `decryptor`,
  `decryptorTypeId` and `decryptorName`. Support still cannot read the project tables
  ([projects.md, Support access](projects.md#support-access)).
- The page switches an item between typed and invented, and sets the research facility (step 6, [Page](#page)).

### Prices

**Built** 2026-12-05 (step 3). A project owns its prices and never reads the shared Jita orders when it costs
([projects.md, Decisions](projects.md#decisions-the-developer-2026-11-18)). Invention needs more of them:

- **`ProjectRecipes.requiredTypes`** adds, for every invented Tech II type the products could need (`ProductKind.invented`, as
  the analysis reads it), the datacores of every source, **all the decryptors** (the cheapest is only known when each is costed),
  and the **Tech I blueprints no NPC sells**. It does so whether the item is set to invented yet or not, so that switching it
  needs no new price. Everything that uses the set follows: adding a product fetches them, removing it drops them, a refresh
  replaces them, and their price can be typed.
- **The Tech I copy from contracts** (29 products, the Triglavian and EDENCOM lines) is an **ordinary project price of the Tech I
  blueprint type**: the price per run of an ME 0 / TE 0 copy, on both sides, so that the price side does not change it (decided in
  the code: simpler than the `contract` source first proposed, and it needs no schema change). `ProjectEntry` sends a blueprint
  no NPC sells to the contract prices (`MarketService.bpcPrices`) and everything else to Jita's orders, whichever path asks:
  adding a product, a refresh, or taking the market's price again. A blueprint no contract offers gets no price and is not
  counted as failed, and a refresh then keeps the price it had, as for an item ESI could not answer; step 4 says when that price
  is old.
- **Starting a project** copies the plan's prices, which do not hold these until plans cost invention (step 7), so
  `ProjectEntry.startAndCost` fetches whatever the project needs and has no price for, before it costs.
- **Adjusted prices** for the copying and invention fees are the shared ones. The copying fee is worked out on the **Tech I
  product's** materials, which a project does not otherwise need: step 4 asks for their adjusted prices.
- A plan that starts a project will hold these prices too once step 7 is built, so that the project copies them.

### Costing

**Built** 2026-12-05 (step 4). How an item is made is said in one place, `ProjectRecipes.itemOf`: the item's own row, or with
none, `ProjectItem.invented` when the project invents by default and the SDE says the item is invented, and otherwise typed at
ME 10 / TE 20. Costing and the page both call it. `ProjectCostings.compute` gains one branch. For an item that is `invented`:

1. Read the research facility once, for copying (by the Tech I product) and invention (by the Tech II product), as `forActivity`
   does for manufacturing. The datacores, the decryptors and the Tech I copy bought from contracts are priced from the
   **project's own prices** at its price side; a Tech I copy whose original NPCs sell is copied. Skills are all at V, as in the
   analysis. The adjusted prices asked for include the Tech I products' materials, for the copying fee.
2. Ask `InventedBuilds` for the options, and keep the **candidates** the decryptor choice allows: with a decryptor chosen, that
   one; with none, none; with "cheapest", all of them. Each is still the cheapest **source** for its decryptor, and if two sources
   are left (a choice of none or one decryptor) the project's cost picks between them as below. An option with no price is not a
   candidate: under "cheapest" a decryptor with no price is passed over **without a warning**, which can only leave the cost
   higher than with it, never lower, so no quote is too low for it.
3. Put each candidate in as `ProjectBuild.Typed(copy terms, copy.perRun(), policy, copy.runs())` and choose among them with
   `CheapestBuilds` (below), starting each item at its cheapest run. `ProjectCostResult.invented` names the copy each item was
   costed with.
4. With **no candidate** (no Tech I copy can be had, or the decryptor chosen, or the datacores, have no price) the item is costed
   at its kept typed ME, TE and cost, so that the rest of the project can be, and a blocking warning says why: the cost shown is
   not how it can be made.

A **gap in the research facility** does not stop the item being costed: the job's fee is left out and the warning says so, as for
`NO_FACILITY` in manufacturing. A copying gap is not raised for a copy bought from contracts, which needs no copying.

**Several invented items in one project.** Choosing each one's cheapest decryptor by costing the whole project would be 9ⁿ
costings for n invented items. Instead each item's decryptor is chosen **on its own**, the others held at their current choice,
in the order costing reaches them: about 9 × n costings. **Agreed** with the developer on 2026-12-05, who chose it over trying every
combination. **To be measured**: a project with the 12 Polarized weapons and their Tech II counterparts.

**What it can miss.** A shared part is costed once, for the demand of every item that uses it added up and rounded up to whole
runs, so one item's decryptor changes what the others' choices are worth. Choosing one item at a time can then stop short of the
cheapest combination. For example, products A and B each need 10 of a part P, which makes 10 units a run at 1,000 ISK and whose
surplus is credited 60 ISK a unit. A decryptor on either lowers its need to 5 and adds 400 ISK to its own cost:

| A, B | Own costs | P needed | P runs | P less surplus credit | Total |
|---|---|---|---|---|---|
| none, none | 20,000 | 20 | 2 | 2,000 | **22,000** |
| decryptor, none (or none, decryptor) | 20,400 | 15 | 2 | 1,700 | **22,100** |
| decryptor, decryptor | 20,800 | 10 | 1 | 1,000 | **21,800** |

Neither item gains from switching alone, so the choice stays at 22,000, while both switching gives 21,800.
`CheapestBuildsTest` works the same kind of case through `ProjectCosting` (3,100 kept where both switching gives 2,200), and one
where switching does pay item by item.

- **The bound:** about one run of a shared part, times the share of that run left as surplus, times what a surplus unit costs to
  build less what it is credited. It needs both a part made in batches and a build cost above the part's market price.
- **For a part made one unit a run** (most components) only the rounding of its materials per job is left, about a material
  unit, so the choice is the cheapest or close to it. A part made in batches, such as a R.A.M. at 100 a run, can miss up to that
  run's cost less its surplus credit.
- The result names the decryptor used for each item, and the user can choose another (P2). Trying every combination among the
  items that share a batch part is the way to an exact answer, and is left until a real project shows a difference worth it.

**Warnings**, new kinds of `ProjectWarning`, with their page texts (built):

| Kind | When | Blocks a quote |
|---|---|---|
| ~~`INVENTION_ESTIMATED`~~ | an item or a part is built from invented copies | **Removed** 2026-12-06 (P3, step 8): it blocked a quote until the readings confirmed the formulas |
| `NO_RESEARCH_FACILITY` | an invented item with no research facility: fees left out | yes, as `NO_FACILITY` |
| `COPYING_MISSING_INDEX`, `INVENTION_MISSING_INDEX` | the research facility has no index for the activity | yes |
| `COPYING_NOT_OFFERED`, `INVENTION_NOT_OFFERED` | the research facility does not run it | yes |
| `UNOBTAINABLE_BLUEPRINT` | no Tech I copy can be had; costed typed | yes |
| `UNPRICED_MATERIAL` (existing), naming the datacore or decryptor | the decryptor chosen, or every option, has no price; costed typed | yes |
| `CONTRACT_BLUEPRINT` | the Tech I copy is priced from contracts | no, a notice |

### Documents and quotes

**Built** 2026-12-05 (step 5). All three are **additions of optional fields**, so by the
[format rules](projects.md#how-the-json-is-stored-the-hybrid) they stay at format 1 and old documents read as before
(`DocumentJsonTest` reads each without them):

- **`QuoteInputsV1.Item`** gains `decryptor`: `cheapest`, `none` or the chosen decryptor's type id, and null for an item that is
  not invented. An old quote has only `typed` items, which read as they always did. **`Config`** gains `researchFacility` and
  `inventsByDefault`; an old quote reads as no research facility and false, which is what every project was before step 4.
  **`FacilityValues`** gains `research`, for the project's research facility only: for copying and for invention, whether it runs
  the job, whether it has the index, and the terms that change an attempt (index, structure and rig time and cost bonuses, tax,
  SCC surcharge). A new version says the research facility changed when any of these did, as it does for manufacturing; an old
  quote, which has none, cannot say so. `FacilityJobTerms.basis` gives an activity's terms whatever the item, as
  `manufacturingBasis` did for manufacturing. `Project.replaceInputs` takes the restored `ProjectInvention`, and a research
  facility that is gone is left out and reported.
- **`CostingDocumentV1`** gains an `invented` list per item: source, decryptor, chance, runs per copy, ME and TE, the runs built
  and the expected attempts for them, the cost of an attempt by part (datacores, decryptor, Tech I copy, two fees), per attempt and
  per run, and the two jobs' times. The page shows it under the item in step 6, as the analysis's breakdown does.
- **`TraceDocumentV1`** gains `attempts`: each invented item's copying and invention install-cost lines (copying null for a
  bought copy) and times, as for a manufacturing job. Its `unitPrices` also keep, since 2026-12-06, the prices of what the
  invented copies used were bought with: the datacores of each copy's source, its decryptor, and its Tech I copy when bought
  from contracts (`ProjectCostings.inventionInputs`). A project folds them into the blueprint cost, so they are not among its
  bought items, and a refresh replaces them in the project; before, the trace kept only the sums of the costing's `invented`
  line. The list only grows, so the document stays at format 1.
- **Invariant kept**: a new version from a quote, costed again with the same prices, gives the quote's delivered cost to the
  digit. With "cheapest" the choice is made again from the same prices, so it lands on the same decryptor. `ProjectQuotingIT`
  checks it on a Freighter with no row of its own, so built from invented copies by default, at a research facility, quoted
  through `ProjectQuoting.issue` since step 8 lifted P3's block (before, the test stored the quote through the repository).
- **Costing out of date** (`CostingStaleness`) also when the research facility changed after the costing, as for any facility
  the project uses: **built** in step 4 (`QuoteInputs.facilitiesOf`, the project list's query), and deleting the research
  facility adds one to the version of the Drafts that use it and counts them as using it.
- **`invents_by_default` goes into the quote's inputs** as well (`Config.inventsByDefault`), so that a new version from a quote
  costs items with no row of their own as the quote did (found in step 4).

### Page

**Built** 2026-12-05 (step 6), in layout A of the mockup `documentation/mockups/project-invention.html`, which the developer chose:

- The Items table gains a **Blueprint** column: Typed and Invented for an item whose blueprint is invented (`ItemLine.inventable`,
  from `ProjectRecipes.invented`), and "Typed" for any other. An invented row shows its copy's ME, TE and cost a run read-only,
  from the last costing's `invented` lines, and a **Decryptor** column: "Cheapest (the one it chose)", "No decryptor" and the
  SDE's decryptors. A typed row keeps its inputs and shows no decryptor. The row's fields are those of its saved source:
  pressing the other button marks the row unsaved, and its fields change once it is saved.
- The item form sends `blueprintSource` and `decryptor`, both optional, and ME and TE only for a typed row; what a form leaves
  out keeps its value. An item switched to invented keeps its decryptor choice, or starts at the cheapest. `ProjectEditing.setItem`
  refuses an invented blueprint for an item whose blueprint is not, and a decryptor the SDE does not list (a datacore, an
  unpublished type); the page says "check the values".
- **Research facility** in Settings, after the default facility. A facility with neither copying nor invention is named
  "— does not copy or invent" (`FacilityOverview.researches`), and a note under the select says what none, or such a facility,
  leaves out. `SetProjectConfigCommand.setsResearchFacility` is set only by a form that sends the field, so the quote card's
  form leaves it.
- Under each invented row, **Invention breakdown** opens the copy (source, decryptor, chance, runs, ME and TE), one attempt
  (datacores, decryptor, Tech I copy, the two fees, the two times) and the project's figures (runs built, expected attempts, per
  run, the blueprint cost). Its estimate warning went with P3's change (step 8).
- Delivered cost gains the **expected invention time**: the sum over invented items of attempts × each job's time, copying and
  invention given apart. It is not added to the jobs' build time.

The plan before it was built:

- Each built item's blueprint choice offers **Invented** beside the typed ME and TE where the SDE says it can be invented, with
  the decryptor dropdown (P2). A Tech II original stays a typed item at its ME and TE.
- **Research facility** in the project's settings, beside the default facility, marked when it neither copies nor invents.
- The item's invention figures open under it (chance, runs, attempts, the attempt's costs), with the estimate warning.
- Total time gains the expected copying and invention time, shown apart from the build time, as in the analysis.
- A mockup comes before this step (`documentation/mockups/`), with options for where the decryptor choice and figures sit.
- **Until then** (step 4): an invented item shows its kept typed ME and TE, which costing does not use, and the warnings say it is
  invented. Saving its row keeps it invented with its decryptor choice (`ProjectDetails.ItemLine.decryptor`).

## Plans

**Built** 2026-12-06 (step 7). The developer chose, the same day, one job per copy (rather than one job for all runs, the plan's
rule for every other item) and the invention figures as columns of Runs needed.

- `Costing` takes an `InventedWay` for each invented item: the job's terms are the copy's ME and TE with no facility and no skills,
  the runs are split into jobs of at most one copy's runs (each rounded on its own, so 30 one-run jobs at ME 2 need 150 Tritanium
  where one job of 30 runs would need 147), and the whole attempts (`InventedWay.attempts`, the expectation rounded up) add their
  datacores, decryptor and, for a copy bought from contracts, one run of the Tech I copy to the plan's demand. What an attempt uses
  is visited as the item's materials, so its demand is complete before it is costed. `LineCost.invention` holds the decryptor, the
  attempts and the copies.
- `PlanInventions.choose` takes the decryptor, or none, that gives the plan its lowest total, one item at a time with the others
  held, as a project's "cheapest" does. A plan keeps no choice.
- `PlanCostings` makes the ways from the plan's own prices with the shared `InventedBuilds` and `InventionCosting`, no research
  facility (so no fees) and skills at V. A Tech I copy no NPC sells is bought at the plan's contract price a run; one whose
  original NPCs sell costs nothing and is not listed. With no priced copy the item is still invented, without a decryptor, so that
  its unpriced datacores are listed to buy; with no Tech I copy to be had at all it is built as before, at ME 10.
- `InventionInputs` (in `costing.application`) is shared by plans and projects: which items are invented, what inventing them
  takes (`requiredTypes` adds it for both), and current prices with the Tech I copies from the stored contracts, never from Jita.
  The visitor's plan prices those copies from the stored contracts too, outside its price-fetch limits, since that asks ESI
  nothing.
- Runs needed gains Decryptor, Attempts and Copies columns, and a note, only when the plan invents something.
- **Invention credit** (step 8, the developer, 2026-12-06): the plan still buys whole attempts, but its total charges only the
  runs it builds, each at an attempt's inputs over the runs a success is expected to give, as a project and an analysis charge
  them. `PlanCost.inventionCredit` is the attempts past the expected ones (`InventedWay.attempts` less `InventedCopy.attemptsFor`)
  at what an attempt's inputs cost, so it covers both the rounding up and a last copy's runs the plan does not use; zero for an
  item whose attempt has an input with no price. The total is net of it, so `PlanInventions.choose` compares net totals, and the
  total bar says what is bought and what is credited. The credit is not carried to later plans: that waits for tracking (open
  question 2).

The design before it was built:

A plan is simple on purpose: ME 10 / TE 20, one job per item, **no facility and no fees**, and a list of what to buy
([Plans](../requirements/manufacturing-invention.md#plans)). How invention fits it was decision **P1**: option A, agreed on 2026-12-05.

- An invented item in a plan is built at **ME 2 / TE 4 plus the decryptor's**, from copies of the decryptor's runs.
- Its **attempts are rounded up to whole attempts**, since a plan is a shopping list: the datacores, decryptors and Tech I copies
  of those attempts are added to the plan's **materials to buy**, priced like any material.
- **No fees**, as a plan has none for manufacturing either. So a plan's invented item is cheaper than the analysis's by the copying
  and invention fees, and the page says so, as it already says a plan assumes one job.
- The decryptor is the cheapest by the plan's own costing, chosen per item; a plan keeps no choice per item.
- **Runs needed** lists the expected attempts and the copies beside the runs.
- A **Tech II original** has no place in a plan today: the plan does not know what the user owns. With option A a plan would cost
  even an owned original's item as invented. The developer chose A without C's switch: a Tech II original is costed in a
  project, as a typed item.
- The visitor's plan without an account ([Trying a plan](../requirements/manufacturing-invention.md#trying-a-plan-without-an-account))
  uses the same costing, so it would show invention too, with its 10-product limit and the visitor price-fetch limits counting
  the datacores and decryptors.

## Decisions

All five decided by the developer on 2026-12-05.

| | Question | Options | Decided |
|---|---|---|---|
| **P1** | How a plan costs an invented item | **A.** Invented, attempts rounded up, datacores, decryptors and Tech I copies on the shopping list, no fees (above). **B.** The same, but with fees from the account's default research facility: a plan's first fee, and then it should charge manufacturing fees too to be consistent. **C.** Each invented item in a plan has a switch, *invented* or *owned original*, default invented, so the developer's Tech II originals cost as today | **A**, without C's switch |
| **P2** | How a project stores the decryptor | **A.** Per item: *cheapest* (default) or one decryptor or none, chosen by the user. **B.** Always the cheapest, worked out at each costing, no choice stored. **C.** Chosen once at start, then fixed until the user changes it | **A**: "Decryptor choice: compare decryptors" is a requirement, and the user may hold a stock of one decryptor |
| **P3** | Does `INVENTION_ESTIMATED` block a quote? | **A.** A notice: a quote can be issued, and the quote page shows that the invention figures are estimates. **B.** Blocks, until the readings of [costing-detail §8](../requirements/costing-detail.md#8-invention-and-copy-readings) confirm the formulas: no Tech II quote until then | **B**: no Tech II quote until the readings of §8 are taken and the estimate warning is removed (step 6 of [Invention](invention.md#build-order)). The analysis keeps the warning as a warning. **Then, 2026-12-06:** the readings I1 to I3, C1, C2 and N1 to N3 confirmed the formulas, and the developer removed the warning everywhere and the block with it (step 8). An invention job's facility tax in an Upwell structure and an invention rig are not read; neither keeps the warning |
| **P4** | Existing projects with invented items | **A.** Kept as typed (migration writes their rows); the user switches. **B.** Switched to invented on the next costing | **A**: a costing never changes on its own |
| **P5** | Attempts in a project | **A.** An expectation, as in the analysis. **B.** Whole attempts, rounded up, as in a plan | **A**: a quote is an expected cost, and it matches the analysis that found the item |

## Build order

Each step is merged on its own, with its tests, as in [Invention](invention.md#build-order).

| Step | Delivers | Checked by |
|---|---|---|
| 1. Shared code (**built** 2026-12-05) | `InventedBuilds` and `TechOneCopies` in `industry.internal.costing`, `FacilityAnswer` and `ResearchAnswers` moved there; `ItemEvaluation` and `AnalysisRuns` call them | Every analysis test passing with no assertion changed (`ItemEvaluationTest` gained two imports). `InventedBuildsTest`, since five mutations of the moved rules showed two the analysis's tests never covered (a copying gap and an unpriced decryptor for a part): all five fail it now. A mutation of `TechOneCopies` fails `AnalysisIT`. **Not run, and closed by the developer on 2026-12-06:** comparing an analysis on the development data before and after this step. The step 4 comparison on the same day found an analysis and a project giving the same invented copy to the cent through this shared code |
| 2. Project storage (**built** 2026-12-05) | Migration `V20261205_1424`: `project.research_facility_id`, `project.invents_by_default` (P4), `invented` as a blueprint kind, `decryptor_choice` and `decryptor_type_id` with their checks; `BlueprintSource.INVENTED`, `DecryptorChoice`, `ProjectInvention`; the repository and the export; the default research facility copied at start | Repository round trips (each decryptor choice, back to typed, the research facility kept and cleared when deleted, another account's refused, the default kept); the table's checks; domain rules; start copies the default; the export. Six mutations (facility not written, owner not checked, not copied at start, a table check dropped, the item rule dropped, every choice stored as cheapest) each fail them. No migration test is needed: no existing row changes |
| 3. Project prices (**built** 2026-12-05) | Datacores, decryptors and the contract Tech I copy in `requiredTypes`; blueprints priced from contracts in every fetch; missing prices fetched at start | `ProjectEditingIT` on the test SDE's invented freighter: adding it prices its datacores, the decryptor and the drone's blueprint copy (50 for 5 runs, 10 a run, on both sides) and not the hauler's, which NPCs sell; Jita is never asked for a blueprint; removing it drops them; starting from a plan asks ESI for exactly the three it lacks; a refresh takes the copy from contracts again; a datacore's price can be typed. Five mutations (no invention types, blueprints asked of Jita, nothing fetched at start, no decryptors, the NPC-sold blueprint priced too) each fail them |
| 4. Project costing (**built** 2026-12-05) | The invented branch, the decryptor choice per item (`CheapestBuilds`), the warnings; `CostingStaleness` and facility deletion for the research facility; new projects start with `invents_by_default` | `ProjectCostingsIT` worked by hand on the test SDE's Zeta Freighter: the cheapest run (the drone's contract copy, 685,737.14 a run), a chosen decryptor (the hauler's, 1,600,000), a decryptor that pays (285,733.33) and none, the research facility's fees (the copying fee on the Tech I product's materials), its gaps, a contract copy, an unpriced decryptor, an unobtainable copy, a project that does not invent by default. `CheapestBuildsTest` by hand. `FacilityEditingIT` for staleness and deletion, `ProjectPagesIT` for the texts and the item form. Eighteen mutations (a chosen or no decryptor ignored, the choice not applied, the job cap dropped, fees from no research facility, no Tech I materials, each warning dropped or misplaced, the default flag ignored, each staleness and deletion query, the item form dropping the decryptor) each fail them; three survived the first run and got the tests that now catch them: the choice not applied (a time value that makes the Accelerant the project's cheapest though its run costs more), the job cap (3 Freighters from 1-run copies), and the contract notice blocking a quote (`ProjectWarningTest`, since every contract case also carries the blocking estimate). **Compared** with the analysis on the development data on 2026-12-06 (10 Arazu, the Accelerant in both): the invented copy's run agrees to the cent once the fees are counted (2,133,631.19 in the project, 1,970,531.64 in an analysis with no research facility, plus 148,421 an attempt over 0.91 expected runs an attempt = 163,099.55). The delivered costs differ by 1,154,235 a unit only through settings: that research facility, and the analysis buying the Celestis, the Magnetometric Sensor Clusters and the R.A.M.- Starship Tech (parts "cheapest") where the project builds them (6,755,931 install and 3,160,187 materials more over 10), less a 14,759 surplus credit and plus the 10,000 contract fee. **Timed** on the development data on 2026-12-06: a project of the 12 Polarized weapons, 41 jobs and 12 items built from invented copies (their Tech II parts), each with its decryptor chosen one item at a time, costs in 145 ms. `ProjectCostings.costAndStore` logs the time of every costing |
| 5. Quotes and documents (**built** 2026-12-05) | The optional fields of `QuoteInputsV1`, `CostingDocumentV1` and `TraceDocumentV1`; a new version from a quote with an invented item | `DocumentJsonTest`: each document without the new fields reads as before. `QuoteInputsTest`: the decryptor choices, the research facility and inventing by default come back; an old quote reads as none and false; a research facility whose invention values changed, or that stopped inventing, is reported, and one that is gone is left out. `ProjectQuotingIT`: the round trip to the digit, the costing's `invented` line and the trace's attempt by hand (an invention fee of 0.04 + 0.016), and a changed invention index reported. `ProjectQuotingIT` also restores an earlier quote's research facility after a later quote had none. Fifteen mutations (inventing by default, the research facility or the decryptor not written, a chosen decryptor read as cheapest, the invention not restored, the research values not compared or not read, the index or the service not compared, no `invented` lines, no attempts, no runs built, the basis on the manufacturing index, an old quote read as inventing, an old costing's list left null) each fail them; the invention not being restored survived the first run, since a Quoted project cannot change it, and the earlier-quote test was added for it. The invention prices in the trace (added 2026-12-06): `ProjectQuotingIT` finds the drone's two datacores and its contract copy with their prices, and neither the Accelerant (priced, not used) nor the hauler's blueprint; three mutations (no invention prices kept, the bought copy left out, every offered decryptor kept) each fail it |
| 6. Project page (**built** 2026-12-05) | Layout A of the mockup: the Blueprint column, the decryptor, the research facility setting, the breakdown under the item, the expected invention time | `ProjectPagesIT`: an invented item's copy figures, "Cheapest (Accelerant Decryptor)", the breakdown, the invention time and its own default note, with no typed fields; turned typed and invented again with its typed ME kept; a decryptor chosen, kept by a form without one, and none; a datacore, an unpublished decryptor and a word refused as decryptors; the hauler refused as invented; the research facility set, kept by the quote card's form, marked when it cannot research, and cleared. `ProjectInventionBrowserIT`: Typed marks the row unsaved and saving shows the typed fields; a decryptor marks it; the breakdown opens. Eight mutations (the decryptor or the invented check dropped, the research facility not set, every config form taken as sending it, the choice always cheapest, the source ignored, no facility marked, no source names) each fail them. A copy of the invented check in the controller was removed, since it hid the one in `ProjectEditing` from the tests. The developer checked the page in the app on the development data on 2026-12-06 |
| 7. Plans (**built** 2026-12-06) | P1 as decided, on the signed-in and the visitor plan, with one job per copy | `PlanInventionIT` worked by hand on the test SDE's Zeta Freighter: 3 with the Accelerant at 10 (3 attempts, 2 jobs, 900,135) and at 2,000,000 (none: 7 attempts, 3 jobs, 2,100,145); 30 in 30 one-run jobs (150 Tritanium, not 147); 7 at exactly 16 attempts, not 17; the hauler's NPC-sold copy not bought (1,600,095); an unpriced decryptor not chosen; unpriced datacores listed; the Interceptor, with no copy to be had, at ME 10 as before. `PlanPagesIT` and `TryPlanPagesIT`: Runs needed and the materials for a Freighter, the drone's copy priced from contracts and never asked of Jita, no invention columns for a Tech I plan, and a copy no contract offers not fetched. Fifteen mutations (one job for all runs, the attempts buying nothing or not visited, attempts rounded down, the copy's ME ignored, the bought copy or the decryptor not bought, never switching, no fallback, unpriced options used, no invention prices, Jita asked for copies, the visitor counting copies or not reading contracts, no decryptor name) each fail them; two survived the first run and got the tests that catch them (the unpriced decryptor, the copy no contract offers). The developer checked a plan in the app on the development data on 2026-12-06 |
| 8. After the readings (**built** 2026-12-06) | P3 changed: `INVENTION_ESTIMATED` removed from `ItemWarning` and `ProjectWarning`, so a Tech II project can be quoted; migration `V20261206_2040` takes it out of stored analysis results and project costings and marks a costing quotable that it alone blocked. A plan's invention credit (above) | `InventionNoLongerEstimatedMigrationIT` on rows shaped as the development data (726 results and two costings named it); `ProjectCostingsIT` quoting an invented Freighter; `ProjectQuotingIT` issuing such a quote through `ProjectQuoting.issue`; `PlanInventionIT` with the credit worked by hand (3 Freighters: 900,135 bought, 42,860 credited, 857,275) and the page's credit line. Mutations (no migration; every costing marked quotable; no credit) fail them |

Then **starting a project from the marked items** ([Marking items](../requirements/market-analysis.md#marking-items), changed
2026-12-06: marking, then a project, then an optional plan) can start: the project, and the plan if one is made, cost an invented
item as the analysis did, apart from what P1 leaves out.

## Open questions

P1 to P5 are decided (above). Still open:

1. **Owned blueprints (step 5 of projects)** will add Tech II copies the user already holds as a fourth source beside typed,
   invented and owned originals. Nothing here should make that harder: `blueprint_source` is the switch, and an owned copy brings
   its own ME, TE and runs.
2. **Leftover runs**, decided in part on 2026-12-06: the developer chose to **credit them to the plan or project that invents
   them**, and to consider carrying them to later plans once tracking is built. A project and an analysis already charge only the
   runs they use, and a plan now does too (step 8). The requirement as written ([Invention requirements](../requirements/manufacturing-invention.md#invention)):
   an invented copy's runs a project does not use "stay available as blueprints for later plans". With expected attempts there is
   no real copy to keep, so that part waits for tracking.
