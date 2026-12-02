# Invention: design and build order

Status: **proposed**, drafted 2026-12-02. **Steps 1 (the SDE) and 2 (the invention costing) are built**; the rest is not. The requirements are in
[Market analysis, Invention](../requirements/market-analysis.md#invention), with the facts they rest on in
[What invention would need](../requirements/market-analysis.md#what-invention-would-need). The first user is the
[market analysis](market-analysis.md); a [project](projects.md) is meant to use the same domain code later.

## What it works out

For a Tech II product whose blueprint an invention job makes, and for one choice of decryptor:

```
chance          = base chance × (1 + (science 1 + science 2) / 30 + encryption / 40) × decryptor's multiplier
runs per copy   = the invention product's runs + decryptor's runs
ME, TE          = 2 + decryptor's ME, 4 + decryptor's TE
per attempt     = datacores + decryptor + one run of a Tech I copy + invention job's install cost
per run         = per attempt / (chance × runs per copy)
attempts        = runs the item needs / (chance × runs per copy)      (an expectation, not rounded)
```

- **Skills are taken at V** (agreed), so the chance is the base times **1.4583** times the decryptor's. Which of an
  invention's skills are science and which encryption does not matter at V. Inventions require 2 to 4 skills in the SDE
  (6, 1,015 and 95 blueprints with 2, 3 and 4), and which ones the formula reads only matters once a character's skills
  are applied ([#71](https://github.com/tvogel8570/EveAssist/issues/71)).
- **The formula is the community's**. The readings agree with it at V, with and without a decryptor. The first reading ([I1](../requirements/costing-detail.md#i1-invention-of-a-phobos-2026-12-02))
  agrees with it at V (37.9% for a base of 26%). Every invented item carries a warning that its cost is estimated until the
  [readings](../requirements/costing-detail.md#8-invention-and-copy-readings) check it (agreed).
- **One run of a Tech I copy**: the install cost of one copying run, from the Tech I original, which costs nothing when
  NPCs sell it. When no NPC sells it (29 products, the Triglavian and EDENCOM lines), one run of a contract copy at its
  price per run, by the rule of `BlueprintOffers`; with no offer the invented item is **unobtainable** (agreed). Every
  Tech I blueprint that starts a Tech II invention has a copying activity in the SDE (checked 2026-12-02).
- **Install costs of copying and invention** are `JobCosting.installCostLines` on a base of **2% of the estimated item
  value** (adjusted prices × base quantities of a product's manufacturing materials), per run, with the research
  facility's terms for that activity, which take the index, the structure bonus, the tax and the SCC surcharge all
  from that 2% base. For **invention** the product is the **Tech II** one, read in the game
  ([I1](../requirements/costing-detail.md#i1-invention-of-a-phobos-2026-12-02): 2% of 182,846,600, 214,560 ISK in all).
  For **copying** it is the Tech I one, read in C1 and C2, and the activity's rig cost bonus multiplies the structure's.
- **Time** of an attempt: the SDE's copying time for one run and invention time, less the structure's and the
  activity's rig time bonuses and **Advanced Industry** (3% a level), and for copying **Science** too (5% a level), as
  read ([I1](../requirements/costing-detail.md#i1-invention-of-a-phobos-2026-12-02): 128,100 × 0.80 × 0.85 = 87,108 s;
  C2: 9,600 × 0.80 × 0.85 × 0.80 × 0.75 = 3,916.8 s a run).
- **Several sources.** 7 Tech II blueprints can be invented from 2 or 3 Tech I blueprints (1,041 from one, checked
  2026-12-02). Each source is costed and the cheapest per run is used, for each decryptor option apart
  (`InventionCosting.options`): none first, then the decryptors in the order given.
- **Copying** is costed as one run per attempt, by the same time and fee rules as invention on 2% of the Tech I
  product's value. It has not been read in the game.
- **Tech III is left out**: the SDE keeps reverse engineering as the same activity (8). Only blueprints whose product is
  in the Tech II meta groups count as invented, and `ProductKind.invented` is read from the same recipes.

## Where the code lives

| Module | Adds |
|---|---|
| `sde` | **Built** (2026-12-02): `SdeService.inventionOf` and `decryptors`. `InventionRecipe` for each invented Tech II blueprint: its Tech I source blueprints, each with its datacores and quantities, base chance, runs of the result and invention seconds, and the Tech I blueprint's copying seconds. `Decryptor` for each of the 8 in group 1304 (*Generic Decryptor*): chance multiplier, runs, ME and TE (attributes 1112, 1124, 1113, 1114). In memory, as the other industry data. |
| `industry.internal.costing` | **Built** (2026-12-02, step 2): `InventionCosting`, pure domain code: for an invention recipe, a decryptor (or none), prices, adjusted prices and the research facility's two sets of terms, the `InventedCopy`: cost per run, ME, TE, runs per copy, chance, seconds per attempt and the lines of its cost. `PartChoice` learns to choose among several ways of building a part. |
| `industry.internal.facility` | A copying and an invention cost index on a facility. Terms per activity. |
| `industry.internal.project` | The default research facility in the project defaults. |
| `industry.internal.analysis` | Ranking invented items, the decryptor choice, one copy a job, the research facility setting, the invention time column, warnings and breakdown. |

No new module dependency.

## The decryptor choice

A decryptor changes the ME of the copy, so it changes the materials, and the cheapest choice is only known when the
whole item is costed. The analysis therefore costs an invented product **once for each option** (none and the 8) with
`ProjectCosting`, and keeps the lowest **delivered cost per unit**. The breakdown names the decryptor kept.

- Each option is a `ProjectBuild` for the product: the invented copy's terms and cost per run, and its runs per copy as
  the largest job (below).
- An option that cannot be costed (an unpriced datacore or decryptor) is not chosen. When none can be, the item has no
  cost and names what has no price, as with an unpriced material.
- **Cost of a run:** 9 costings of each invented product, about 1,000 products. Today a run of every branch costs 2,903
  items in 2.2 s in production. **To be measured** once built; if it is too slow, a cheap first pass (the copy's cost
  per run and ME alone) can drop options that cannot win.

## One copy a job

`ProjectBuild.Typed` gains a **largest job in runs** (none for what is not invented), and `BlueprintSplitter.cut`
takes the smaller of it and the 30-day limit (agreed: no job larger than one invented copy). 10 runs of a ship from
1-run copies are 10 jobs, each rounding its materials up.

## Invented parts

A part that is invented joins the parts switch (agreed). `PartChoice.Build` becomes one of **several ways** a part can
be built, and *cheapest* compares the cheapest way with the price:

- `PartChoice` takes `Function<TypeId, List<Build>>` instead of `Optional<Build>`. A level one part has one way; an
  invented part has one for each decryptor option.
- `Build` gains the largest job. The estimate costs a job of the smaller of that and its batch of 100 runs.
- `Parts.built` says **which way** each built part uses, so that `ItemEvaluation` hands `ProjectCosting` the same
  build that was compared.
- The 12 Polarized weapons each need their Tech II counterpart, and 93 faction and 9 officer items need one too, so this
  is reached from ordinary branches.

## Research facility and cost indices

- **Facility:** two nullable columns, `copying_cost_index_percent` and `invention_cost_index_percent` (`numeric(10, 6)`,
  as manufacturing's), typed on the facility page (agreed; [#103](https://github.com/tvogel8570/EveAssist/issues/103)
  is moving known space to ESI later). A facility that has none for an activity is a **gap**: an item that needs that
  job has no cost and says which index is missing, as `projects.md` requires for a missing index.
- **Terms per activity.** `FacilityTermsLookup` gives the terms of an activity: the structure's cost bonus, tax and SCC
  surcharge as for manufacturing, that activity's index, and the structure's time bonus. The material bonuses do not
  apply. Research rigs are not stored, so they are not counted.
- **Project defaults:** `project_default.default_research_facility_id`, `ON DELETE SET NULL`, on the defaults page
  beside the default facility (agreed).
- **Analysis:** `analysis.research_facility_id`, copied from the defaults when an analysis is created, `ON DELETE SET
  NULL`, in **Costing and selling**. With none chosen, copying and invention have no install cost and the item says so,
  as with no build facility. A change of the research facility, or of its values after the run, makes the result out of
  date, as the build facility does.

## Result and page

- **Invention time**, a new column (agreed): `analysis_result.invention_seconds`, the expected attempts times the
  seconds of one, for the item's own invention and its invented parts. Sortable like the others when sorting is built.
- **Warnings**: `INVENTION_ESTIMATED` on every item whose product or a part is invented; `MISSING_COST_INDEX` naming
  the activity; the existing contract and unobtainable warnings for the Tech I copy.
- **Breakdown** (`AnalysisBreakdownV1` gains an `invented` list, which old documents read as empty): for each invented
  type, the source blueprint, decryptor, chance, runs per copy, ME and TE, expected attempts, and the cost of the
  datacores, the decryptor, the Tech I copy and the two install costs.
- **Prices**: the run reads datacores and decryptors from the price snapshot at the material side, with the materials.

## Diagram

```mermaid
flowchart TD
    sde[sde: InventionRecipe, Decryptor]
    prices[Price snapshot: datacores, decryptors]
    offers[BlueprintOffers: Tech I copy from contracts]
    facility[Research facility: copying and invention terms]
    inv[costing: InventionCosting<br/>one InventedCopy per decryptor option]
    parts[costing: PartChoice<br/>cheapest way per part]
    eval[analysis: ItemEvaluation<br/>ProjectCosting once per option, keep the cheapest]

    sde --> inv
    prices --> inv
    offers --> inv
    facility --> inv
    inv --> parts
    inv --> eval
    parts --> eval
```

## Build order

Each step is merged on its own, with its tests.

| Step | Delivers | Checked by |
|---|---|---|
| 1. SDE (**built** 2026-12-02) | `InventionRecipe`, `Decryptor`, Tech II only | The loader's queries on the development SDE: **1,048** products from 1,056 sources, 7 with several, none missing a chance or a time; the **8** decryptors with the modifiers of [the requirements](../requirements/market-analysis.md#what-invention-would-need). Tests on the test SDE for several sources, reverse engineering left out, and unpublished and other groups' decryptors left out |
| 2. Invention costing (**built** 2026-12-02) | `InventionCosting` and `InventedCopy`, pure; `JobCosting.estimatedItemValue` taken out of `JobCosting.cost`; `FacilityTerms.rigCostPercent`; the Science skill | The game readings I1 to I3, C1 and C2 instead of a hand-worked Ishkur: chance, ME, TE, runs, times and every line of three cost hovers. A Phobos attempt and run worked by hand. Five mutations (fee on the Tech I product, decryptor runs multiplied, Advanced Industry left out, rig and structure bonuses added, Science left out) each fail the tests |
| 3. Facilities | Copying and invention indices, terms per activity, the default research facility | Pages and storage tests |
| 4. Analysis | Invented items ranked, decryptor choice, one copy a job, research facility setting, warnings, breakdown, invention time | An invented item worked by hand against the result; a run of every branch timed |
| 5. Invented parts | `PartChoice` with several ways | A Polarized weapon whose counterpart is cheaper to invent |
| 6. Readings | The game readings of [costing-detail §8](../requirements/costing-detail.md#8-invention-and-copy-readings); the formulas corrected; the estimate warning removed | The readings |

## Open questions

1. ~~Invention's 2%~~: **settled** by [I1](../requirements/costing-detail.md#i1-invention-of-a-phobos-2026-12-02),
   the Tech II product's value, with the SCC surcharge on the 2% base too.
2. ~~Research rigs~~: **settled** for copying by C1 and C2 (a cost and a time bonus, per activity). No invention rig has
   been read.

Copying was read in [C1 and C2](../requirements/costing-detail.md#c1-and-c2-copying-a-damage-control-i-and-a-thorax-2026-12-02)
(2026-12-02): its fee is as designed (2% of the Tech I product's value a run, its own index), with a **research rig's
cost bonus** that multiplies the structure's, and its time is shortened by the structure, Advanced Industry, the rig's
time bonus and **Science** (5% a level). Built in step 2: `FacilityTerms.rigCostPercent` (0 unless given, as for every
manufacturing job) multiplied in `JobCosting.installCostLines`, and `InventionCosting.Skills.science`. **Rigs are per
activity**: the copy rig showed on copying and not on invention, so step 3 stores rig bonuses for each activity.

Decryptors were read in [I2 and I3](../requirements/costing-detail.md#i2-phobos-with-an-attainment-decryptor-2026-12-02)
(2026-12-02): the chance is multiplied after skills, runs, ME and TE are added (an ME of 2 − 2 is 0), and a decryptor
changes neither the job's time nor its cost. The design above already assumed all four.
3. **Speed** of 9 costings per invented item: measured in step 4.
