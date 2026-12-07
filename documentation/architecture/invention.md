# Invention: design and build order

Status: **proposed**, drafted 2026-12-02. **Steps 1 (the SDE), 2 (the invention costing) and 3a (structures, rigs and
systems from the SDE), 3b (their storage), 3c (terms per activity), 3d (structure and services), 3e (the analysis, project costing and quotes on the new terms)
3f-1 (the facility values reshaped) 3f-2 (the facility pages), 3g (the default research facility), 4a (the analysis's research facility), 4b (invented items costed and ranked), 4c (the invention time and breakdown) and 5 (invented parts) are built**; the rest is not. The requirements are in
[Market analysis, Invention](../requirements/market-analysis.md#invention), with the facts they rest on in
[What invention would need](../requirements/market-analysis.md#what-invention-would-need). The first user is the
[market analysis](market-analysis.md); plans and projects follow, designed in
[Invention in plans and projects](invention-in-plans-and-projects.md).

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
| `industry.internal.facility` | Indices per system and activity, rigs, taxes by category, terms per activity and product. See [below](#facilities-by-activity-and-the-research-facility). |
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

## Facilities by activity, and the research facility

**Proposed** (2026-12-02), from the requirements decided that day
([Activities, systems, rigs and taxes](../requirements/projects.md#activities-systems-rigs-and-taxes)) and layout A of
[the mockup](../mockups/facility-activities.html). It also serves reactions, which come soon, and ME and TE research.

```mermaid
erDiagram
    facility ||--o{ facility_rig : "up to 3"
    facility }o--o| system_index : "solar_system_id, owner"
    facility ||--o{ facility_index : "only with no system"
    facility {
        bigint id
        text structure_type
        int solar_system_id "optional"
        text security_band "only with no system"
    }
    facility_index {
        bigint facility_id
        text activity
        numeric index_percent
        timestamptz entered_at
    }
    facility_rig {
        bigint facility_id
        smallint slot
        int rig_type_id
    }
    system_index {
        uuid owner_account_id
        int solar_system_id
        text activity
        numeric index_percent
        timestamptz entered_at
    }
    facility_tax {
        bigint facility_id
        text category
        numeric tax_percent
    }
    facility ||--o{ facility_tax : "8 categories"
```

- **Until 3c and 3d, every facility has a manufacturing index**: today's form requires one and the migration gave every
  facility its own, so reading a facility without one fails loudly rather than costing with none. The page of 3d lets
  it be left out, as a refinery that only runs reactions needs.
- **Writing**: a facility's indices go to the system's when it has one (those given replace the system's, and a change
  marks every facility of the account in that system as changed) and to its own otherwise; its rigs and taxes replace
  what it had. A tax of 0 is no row. `updated_at` moves only when a value changes, compared by number (2.16 typed is
  2.160000 stored), and an index's `entered_at` only when that index does.
- **Indices per system, per account.** `system_index` (`owner_account_id`, `solar_system_id`, `activity`,
  `index_percent`, `entered_at`): typed by the user, so account-owned (`ON DELETE CASCADE`, in the export), with
  `activity` one of ESI's names (`manufacturing`, `researching_material_efficiency`, `researching_time_efficiency`,
  `copying`, `invention`, `reaction`). The facility form writes them, so typing them on one facility changes them for
  every facility of the account in that system, and a new facility in the system starts with them (agreed). #103 adds
  ESI's values beside these later.
- **A facility may have a solar system** (`solar_system_id`, nullable: optional by the developer's decision, so that a
  user need not say where they do industry). The SDE's systems and their security are read into memory (`sde`: a
  system's name, region and security status; today only names of a few are read).
- **A facility with no system** has its own indices in `facility_index` (`facility_id`, `activity`, `index_percent`,
  `entered_at`), shared with nothing, and a `security_band` (`high`, `low`, `null_or_wormhole`) for the rigs' scaling,
  required when it lists a rig. The migration moves today's `system_cost_index_percent` into `facility_index` as the
  manufacturing index of every existing facility, which has no system yet, so no cost changes. Choosing a system later
  offers the facility's indices as the system's where the system has none, and then drops them.
- **Rigs as rigs.** `facility_rig` (`facility_id`, `slot` 1 to 3, `rig_type_id`). `sde` gives each rig's bonuses: the
  activity, time, material and cost (attributes 2593 to 2595, reactor rigs 2713 and 2714), its security factors (2355 to
  2357), and the product groups or reaction kinds it applies to.
- **What the SDE says about a rig** (checked 2026-12-02): each of its dogma effects (`dgmEffects.modifierInfo`) modifies
  one **structure attribute**, a bucket of jobs, and takes its value from 2593 to 2595 or 2713 and 2714. There are 44
  buckets: material and time for Equipment, Ammo, Drone, Basic and Advanced Small, Medium and Large Ship, All Ships,
  Capital Ship, Advanced Components, Basic and Advanced Capital Components and Structures (2538 to 2562, 2575, 2576,
  2591, 2592, 2658, 2659); cost and time for Invention, ME research, TE research and Copying (2563 to 2570); time and
  material for Hybrid, Composite and Biochemical reactions (2715 to 2720). An L-Set rig has several effects, one per
  bucket it covers. **So which bucket a rig acts on is data.**
- **Which products a bucket covers is in the SDE too**, in tables found on 2026-12-02 (the developer's lead): CCP's
  `industryModifierSources` and `industryTargetFilters` ([sde.evetech.net](https://sde.evetech.net/), release
  20261202T110648Z), which Fuzzwork's dump we load already has as `indModifierSources` (`typeID`, `activityName`,
  `modifierType`, `dogmaAttributeID`, `filterID`; 744 rows), `indTargetFilters` (18), `indTargetFilterCategories` (14)
  and `indTargetFilterGroups` (63), the same data. For each structure and rig they say, per activity (`manufacturing`,
  `researchMaterial`, `researchTime`, `copying`, `invention`, `reaction`), which kind of bonus (`material`, `time`,
  `cost`) it gives and to which **target filter**, a list of product categories and groups. No filter means the whole
  activity. Checked against the readings and the SDE:
  - the copy rig (43729): copying cost and time, no filter, as C1 and C2 showed; the ME research rig (43724): ME
    research only; the Advanced Medium Ship material rig (43858): filter 8, *Medium T2 Ships*;
  - the L-Set Reactor Efficiency I (46496): reaction time and material for filters 16 *Hybrid*, 17 *Biochemical* and 18
    *Composite Reactions*; every reaction product group is in one of them (Molecular-Forged Materials under
    Biochemical, Hybrid Polymers under Hybrid);
  - the Tatara (35836): reaction time (2721); the Athanor has no row, so no bonus;
  - the engineering complexes (Raitaru 35825, Azbel 35826): their cost (2601) and time (2602) bonuses for
    manufacturing, **ME and TE research**, copying and invention, and material (2600) for manufacturing only.
- **So a rig's bonus is worked out from data alone**: which activity, kind and filter from `indModifierSources`, the
  size from the rig attribute that its dogma effect feeds into the structure attribute the source names, times its
  security factor, and whether a product is covered from its category and group against the filter. The effect, not
  a fixed list of attributes: most rigs hold the bonus in 2593 to 2595 (2713 and 2714 for reactor rigs), but the
  Thukker rigs hold their material bonus in 2653 (−3.7%, factors 0.1, 1.9 and 0.1). Followed this way all 690 rig rows
  resolved, none ambiguous. **Outpost Conversion Rigs** (group 1984) are left out: they carry no security factors.
  Every rig without a high-sec factor is `disallowInHighSec` (14 of 125), so no factor means it cannot be fitted there.
- **Security band** of a system: its security status rounded to one decimal, 0.5 and above high-sec, 0.1 to 0.4
  low-sec, 0.0 and below null-sec, and wormholes with null-sec. The rounding is the community's rule, not checked in
  the game at a boundary.
- **Today's typed rig percents** (`rig_material_percent`, `rig_time_percent`) stay as a typed manufacturing rig bonus,
  used only while a facility lists no rigs, so that no existing cost changes on its own. The form offers to replace them
  by rigs.
- **Taxes:** `facility_tax` (`facility_id`, `category`, `tax_percent`) for the 8 categories of a structure profile;
  today's `tax_percent` becomes the Manufacturing category's value. A product's class picks Manufacturing, Capitals or
  Super Capitals (`ProductKinds` lists capitals; super capitals, Titan and Supercarrier, are a new list). Copying is
  under Research (assumed).
- **Citadels** (checked 2026-12-03): the SDE gives bonuses for every Upwell structure that runs jobs, citadels included:
  'Draccous' Fortizar manufacturing 15% time and 3% cost; 'Horizon' Fortizar research, copying and invention 15% and 3%;
  'Moreau' Fortizar manufacturing, research, copying and invention 10% and 2%; none for the 'Marginis' and 'Prometheus'
  Fortizars, the Astrahus, Fortizar, Keepstar and Upwell Palatine Keepstar, and no material bonus for any citadel.
  `StructureData` loads them all. But a facility's structure is still the fixed `StructureType`, where every citadel is
  `upwell_no_bonus`, with no SDE type: its research, copying and invention would get no structure bonus. **Proposed for
  3d**: the structure is chosen from the SDE's industry structures (14) and stored by type id; today's keys map to their
  ids, `upwell_no_bonus` stays as "another Upwell structure, no bonus" (which citadel it was cannot be known), and NPC
  station stays.
- **Structure types** gain `athanor` and `tatara`, and their bonuses per activity: an engineering complex's time and
  cost bonus for manufacturing, research, copying and invention (read in the game for manufacturing, copying and
  invention; for research it is in the SDE's `indModifierSources`); a Tatara's ×0.75 for reactions.
- **Services: what a facility offers** (proposed for 3d, the developer asked for it on 2026-12-03, generalizing the NPC
  stations' Factory and Laboratory; [requirements](../requirements/projects.md#services-what-a-facility-offers)). Every
  facility records the services it has, and offers only the activities they enable: an Azbel cannot run reactions, a
  refinery without a Manufacturing Plant cannot build, and an NPC station without a Laboratory cannot invent (N2).
  - `facility_service` (`facility_id`, `service`): for an NPC station `npc_factory` and `npc_laboratory`; for an Upwell
    structure the service modules fitted, as SDE types: Standup Manufacturing Plant I (35878), Research Lab I (35891) and
    the faction Hyasyoda Research Lab (45550), Invention Lab I (35886), Capital Shipyard I (35881), Supercapital Shipyard
    I (35877), and the Biochemical (45539), Composite (45537) and Hybrid (45538) Reactors.
  - **Which structures a module fits is in the SDE** (checked 2026-12-03, `canFitShipGroup` and `canFitShipType`): the
    plant and the labs fit citadels, engineering complexes and refineries; the reactors refineries only, not in high-sec;
    the Capital Shipyard the Sotiyo, Azbel, Fortizars (faction ones included), Keepstar and Palatine Keepstar, not the
    Raitaru or Astrahus, and not in high-sec; the Supercapital Shipyard the Sotiyo only, not in empire space, with a
    sovereignty hub upgrade. The form offers only the modules the structure fits, and `FacilityValues` refuses others.
  - **Which activities a module enables is not in the SDE**, and is taken from the game's names until a reading confirms
    it: the Manufacturing Plant manufacturing; a Research Lab ME and TE research and **copying** (to be read); the
    Invention Lab invention; each reactor its kind of reaction; the Capital and Supercapital Shipyards capitals and
    super capitals (a capital takes the plant and the shipyard, to be read). An NPC station's Factory gives
    manufacturing and its Laboratory research, copying and invention (N1 to N3).
  - **Facilities that exist** get the services that keep what they do today: manufacturing, so the migration gives each
    the Manufacturing Plant (or the Factory for an NPC station), and no cost changes. The user adds the others.
  - `FacilityJobTerms` answers a third case, **not offered** (activity), beside `Ready` and `MissingIndex`; a job with it
    has no cost and says why.
- **NPC stations** (proposed for 3d, [requirements](../requirements/projects.md#npc-stations)): their services are the
  Factory and the Laboratory above. `FacilityValues` refuses rigs on an NPC station. Its one tax is stored as the 8
  `facility_tax` rows, so the costing does not change.
- **Terms per activity** (built as `FacilityJobTerms`; the manufacturing-only `FacilityTermsLookup` its callers used is
  removed in 3e-3, every caller moved). Manufacturing keeps the facility's typed structure values, and its typed rig values
  while it lists no rig, so that no cost made before changes; the other activities take the structure's bonuses from the
  SDE by structure type. Rigs multiply, scaled for the band; one that cannot be fitted in the band gives nothing. Which
  products are capitals and super capitals for the tax is not read in the game: EveAssist's capital ships (freighters
  and jump freighters included), and Titans and Supercarriers, which the developer confirmed to their knowledge
  (2026-12-03); capitals are far down their list. `FacilityTermsLookup.termsOf(viewer, facility, activity, product)` gives the `FacilityTerms` of
  one job: the structure's bonuses for the activity, the rigs that apply to the product (scaled for the system), the
  index of the system and activity, and the tax of the product's category. A missing index is a **gap**: the job has
  no cost and says which index is missing.
- **Project defaults:** `project_default.default_research_facility_id`, `ON DELETE SET NULL`, beside the default
  facility (agreed).
- **Analysis:** `analysis.research_facility_id`, copied from the defaults when an analysis is created, `ON DELETE SET
  NULL`, in **Costing and selling** (step 4). With none, copying and invention have no install cost and the item says
  so. A change of it, or of its values after the run, makes the result out of date.
- **Page:** layout A: name, structure, system (nice to have: a list that filters as the user types, see
  [UI conventions](ui-conventions.md#search-boxes-that-refresh-a-list)); the system's indices with a note when other
  facilities share them; up to three rigs, each with its scaled bonus; the 8 taxes; and a table of what a job gets for
  each activity. Pasting the game's hovers ([#104](https://github.com/tvogel8570/EveAssist/issues/104)) would start here.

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
| 3a. Structures, rigs and systems from the SDE (**built** 2026-12-02) | `SdeService.industryStructures`, `rigsFor`, `rig`, `covers`, `targetFilter`, `solarSystem`, `searchSolarSystems`; `StructureData` in `sde.internal` | The loader's queries on the development SDE: the Azbel's 20% time, 4% cost and 1% material, the Tatara's 25%, no bonus for the Athanor or the Astrahus; 125 rigs, the copy rig 10% cost and 20% time with no filter, the reactor rig on filters 16 to 18, a Thukker rig's 3.7% material through filter 13. Tests on the test SDE, and two mutations (fixed attributes instead of the effect, Outpost rigs kept) that each fail them |
| 3b. Storage (**built** 2026-12-03) | Migration `V20261203_0322__facility-activities`: `system_index`, `facility_index`, `facility_rig`, `facility_tax`, the facility's `solar_system_id` and `security_band`, Athanor and Tatara as structure types; each facility's index and tax moved, and the old columns dropped. `FacilityValues` and `FacilityOverview` carry the system, band, other indices, rigs and taxes; `FacilityTerms` stays the manufacturing view. Export and support rules for the new tables | A migration test over facilities stored the old way; editing tests for shared system indices, a facility of its own, rigs and taxes; two mutations (no marking of the system's other facilities, values compared with `equals`) each fail them. Every existing test unchanged in what it checks |
| 3c. Terms per activity (**built** 2026-12-03) | `ActivityTermsRules` (pure) and `TaxCategory.of` in `facility.domain`; `FacilityJobTerms.termsOf(viewer, facility, activity, product)`, answering `Ready(terms)` or `MissingIndex(activity)`; `StructureType.sdeType`; `SdeService.groupOf` | C2, I1 and R1 rebuilt from the rule's terms to the ISK of their hovers; a stored Dodenvale Azbel's copying, invention and manufacturing terms; three mutations (rigs added, no security scaling, manufacturing from the SDE) each fail the tests |
| 3d. Structure and services (**built** 2026-12-03) | Migration `V20261203_0453__facility-structures-and-services`: `structure_type_id` (the five known keys mapped; `npc_station` and `upwell_no_bonus` stay keys) and `facility_service`, every facility given its manufacturing service. `FacilityStructure` (an Upwell type, an NPC station, or another Upwell structure) and `FacilityService` (the nine modules and the station's Factory and Laboratory, each with the activities it is taken to enable; the shipyards enable nothing more yet). `SdeService.serviceModule` with each module's fitting rules; `FacilityEditing` refuses a module or rig the structure cannot fit or that cannot be onlined in the band; `FacilityValues` refuses rigs on an NPC station and station services on another structure. `FacilityJobTerms` answers **`NotOffered`**, and takes a citadel's bonuses by its type. `StructureType` stays as the current form's list until 3f | A migration test over the old keys; editing tests for a citadel by type, fittings refused and NPC station rules; N2 as not offered and N3 as priced with the 0.25% tax; two mutations (no service check, no fitting check) each fail them |
| 3e-1. Analysis on the new terms (**built** 2026-12-03) | `AnalysisRuns` reads the facility once (`FacilityJobTerms.forActivity`) and gives `ItemEvaluation` each item's terms, through the analysis's own `FacilityAnswer` (terms, missing index, not offered); a part the facility has no terms for is bought, and a built item with a gap has no cost and the warning `MISSING_COST_INDEX` or `NOT_OFFERED` | A listed Thukker rig lowers a covered component's cost from 90 to 84, worked by hand; a facility with only a Research Lab leaves items without a cost; a mutation (manufacturing ignoring listed rigs) fails it. Test facilities inserted by SQL get a Manufacturing Plant, as every real one has |
| 3e-2. Project costing on the new terms (**built** 2026-12-03) | `ProjectCostings` reads each facility once and asks the terms of each built item, so that a manufacturing rig and a capital's tax count; the new warnings `MISSING_COST_INDEX` and `NOT_OFFERED`, which block a quote, with the item costed without the facility's install cost, as with no facility. **Until 3e-3, a quote's snapshot is still per facility** (`FacilityTermsLookup`), so a new version from a quote would lose a listed rig; no page can list one before 3f. **The manufacturing index allowed to be missing moves to 3f**, which reshapes `FacilityValues` and `FacilityOverview` with the form | A project with a listed Thukker rig: the component's materials 34 and 17 instead of 36 and 18, worked by hand; a facility with only a Research Lab blocks the quote; a mutation (manufacturing ignoring listed rigs) fails it |
| 3e-3. Quotes on the new terms (**built** 2026-12-03) | **No V2 was needed**: a quote's facility values are never used to cost, since a new version points its items at the facilities by id and costs them as they are then; they only tell the user that a facility has changed. So `QuoteInputsV1.FacilityValues` gained, as optional fields, what can change a manufacturing job besides the typed values: the rigs, the band they are scaled for, whether it manufactures, and the Capitals and Super Capitals taxes. A quote stored before has none of them and reads them as what was true then (no rigs, manufactures, no such tax), as format 1 grew before (`Price.typed`, `Builder.skills`), so old quotes need no converter (the developer's "keep V1" kept, 2026-12-03). `ProjectQuoting` builds them from `FacilityQueries.overviews`; `FacilityTermsLookup` and `JdbcFacilityTermsLookup` removed, `AnalysisEditing` checking a facility through `FacilityQueries` | A quote read from JSON stored without the new fields: unchanged against the same facility, changed once it gains a rig; each new field changing reported; a band change not reported for a facility without rigs; two mutations (rigs not compared, a missing field read as not manufacturing) each fail them |
| 3f-1. Facility values reshaped (**built** 2026-12-03) | `FacilityValues` and `FacilityOverview` hold every activity's index and tax alike, manufacturing's index may be missing (a gap, the 3b refusal removed), and `TypedValues` for what is typed besides; manufacturing's structure bonuses from the SDE for a structure it knows, unless `facility.structure_bonuses_typed` (migration `V20261203_1458`: set where the typed bonuses differ from the old form's proposal for the structure, which equals the SDE's, so no cost changes). Quotes compare the manufacturing basis as costed (`FacilityJobTerms.manufacturingBasis(viewer, facility)`) and whether the manufacturing index is missing (a sixth optional field, false for older quotes). `FacilityOverview.terms()` remains as the current form's view until 3f-2 | A migration test (as proposed: not kept; typed over: kept; a structure the SDE does not know: never marked); SDE bonuses against kept-typed ones; a missing manufacturing index a gap; a quote noticing a lost index; a mutation (the mark ignored) fails them |
| 3f-2. Facility pages (**built** 2026-12-03) | `/facilities` lists the facilities one line each; `/facilities/new` and `/facilities/{id}` hold the whole form in layout A. `FacilityPage` gives the structures, what a structure can fit (services, and rigs of its group **and its size**, SDE attribute 1547 `rigSize`, which the editing checks too), a system's indices and how many other facilities share them, and the summary worked out with `ActivityTermsRules` from unsaved values. `/facilities/redraw` draws the parts a change affects (`place`, `fitting`, `summary`, and each rig's bonus line), swapped out of band; `/facilities/systems` lists matching systems, picked with the mouse or the arrow keys and Enter. A refused form comes back with what was typed (422). The old form's Fill button and `FacilityOverview.terms()` are gone | Page tests (every part, the redraw, the search, a refused form, the project kept); browser tests (structure, system by keyboard, rig scaling, NPC station tax); mutations (a rig's security factor, both size checks) fail them; shown to the developer running |
| 3g. Default research facility (**built** 2026-12-03) | `project_default.default_research_facility_id` (migration `V20261203_1605`, `ON DELETE SET NULL`), kept beside the defaults' `ProjectConfig` and not in it, since a project has no research facility yet: `ProjectDefaults.researchFacility(viewer)` for step 4, `save(viewer, config, researchFacility)`, and `save(viewer, config)` that keeps it. The defaults page has a Research facility dropdown that marks a facility offering neither copying nor invention, and its help says analyses will use it "(coming soon)", which step 4 replaces with how a new analysis copies it; the page's intro now says projects and market analyses start from the defaults (the developer, 2026-12-03); the account export has it | Use-case tests (kept, kept by a settings-only save, none, gone when the facility is deleted or the defaults reset, another account's refused, exported); a page test; a mutation (the update not replacing it) fails both |
| 4a. Research facility setting (**built** 2026-12-03) | `analysis.research_facility_id` and `ran_with_research_facility` (migration `V20261203_1618`, `ON DELETE SET NULL`); `AnalysisSettings.researchFacility`, copied from the default research facility when an analysis is created; chosen under Costing and selling (a facility that neither copies nor invents is marked, `FacilityOverview.researches()`); another account's refused; a change of its values after the run, or its deletion, makes the result out of date; in the export. The defaults page's help says how a new analysis copies it. It costs nothing yet | Use-case tests (copied at creation, refused, out of date when changed or deleted, exported) and a page test; mutations (each out-of-date rule left without it) fail them |
| 4b. Invented items costed and ranked (**built** 2026-12-03) | `ItemRules.ranked` takes invented items. `ItemEvaluation` costs an invented product once for each of `InventionCosting.options` (none and each decryptor, the cheapest source of each), its parts chosen once, and keeps the lowest delivered cost; `ProjectBuild.Typed.largestJob` and `BlueprintSplitter.cut` keep each job to one copy's runs. `AnalysisRuns` reads the research facility's copying (by the Tech I product) and invention (by the Tech II product) terms as `ResearchAnswers`, the datacores, decryptors and the Tech I products' materials with the prices, and the Tech I copies from `BlueprintOffers.techOneCopies` (copied where NPCs sell the original, else a contract copy's price per run, else none: the item is unobtainable). Skills at V (`InventionCosting.Skills.ALL_FIVE`). Warnings: `INVENTION_ESTIMATED` on every invented item; `NO_RESEARCH_FACILITY` (fees left out); `COPYING_` and `INVENTION_MISSING_INDEX` and `_NOT_OFFERED` (no cost); a contract Tech I copy is `CONTRACT_BLUEPRINT` on the Tech I product. What the research facility lacks is **said once above the result** with a link to the facility, counted over the whole result, and each row has one short marker (the developer's run of every branch on 2026-12-03 left all 1,045 invented items without a cost, said only at the end of the list). **Timed** on the development data: every branch, 3,933 items of which 1,045 invented, 1.2 s (2,903 items in 2.2 s before), so no first pass is needed | Worked by hand: an item with no decryptor and with a cheap Accelerant (cost a unit, ten 1-run jobs against five 2-run jobs), no research facility, each gap, an unobtainable Tech I copy and an unpriced datacore; the fixture's freighter from its cheaper source, switching when a contract makes the other cheaper; the notice on the page; mutations (the dearest option kept, no job cap, a missing invention index costed) fail them. On the development data all 1,045 invented items have a cost, 1,013 a margin, median 23.1% against 23.4% for the others |
| 4c. Invention time and breakdown (**built** 2026-12-03) | `analysis_result.invention_seconds` (migration `V20261203_1914`), `ItemResult.inventionSeconds()`: the attempts the item's runs need times copying one run and inventing, a column beside the build time. `AnalysisBreakdownV1.invented`: the copy kept (source, decryptor, chance, runs, ME and TE, attempts, an attempt's datacores, decryptor, Tech I copy and fees, a run's cost, an attempt's time); documents stored before read as empty. The breakdown, stored since the analysis was built but never shown, is shown in a row that opens under the item, loaded the first time (`GET /analyses/{id}/items/{type}`): the developer chose layout A of [the mockup](../mockups/analysis-breakdown.html) on 2026-12-03. Asked for while it was shown: the invention time in the opened row rather than a column; the decryptor as a line of the attempt; whole ISK; headings that stay in view; fixed column widths, the number columns narrow, so filtering no longer moves them; and a row's warnings as an icon and count for each of three categories (no figure, rough, market), listed in full in the opened row (option C of [the warnings mockup](../mockups/analysis-warnings.html)) | The time worked by hand (an attempt 54,060 s, 27.43 attempts, 1,482,789 s); the copy stored and read back, an older document read as empty; the breakdown page and a browser test opening and closing a row; a mutation (one attempt counted) fails it |
| 5. Invented parts (**built** 2026-12-04) | `PartChoice` takes several ways a part can be built (`Function<TypeId, List<Build>>`; `PartChoice.withOneWay` for one); `Build.largestJob`, at which a way's estimate is costed (the smaller of it and the batch of 100); *cheapest* compares the cheapest way with the price, and `PartChoice.wayOf` gives the way chosen, which `ItemEvaluation` hands `ProjectCosting`. An invented part has a way for each priced decryptor option its research facility can invent and copy for (`ItemRules.buildableAsPart` takes invented items); a gap there buys it. The item's `inventedParts` (copy and runs) add to its invention time and to the breakdown's `invented` list, and each warns `INVENTION_ESTIMATED` (and `NO_RESEARCH_FACILITY`, a contract Tech I copy). 115 products on the market need an invented part (2026-12-04): 74 CONCORD modules, 19 'Augmented' drones, 12 Polarized weapons, 9 officer modules, a storyline one | Worked by hand: a part built by its cheaper Accelerant way (1,051.43 a unit, 5 jobs of one 2-run copy), bought when the market is cheaper or the research facility has no invention index; a way's largest job deciding build or buy (10 ore at ME 2: 10 in a 1-run job, 9.8 in a batch); the cheapest of several ways kept and built by. Mutations (the first way taken, the job cap left out of the estimate) fail them. Two tests that built an invented capital part were wrong: no capital part's blueprint is invented (none of 65) |
| 6. Readings (**built** 2026-12-06) | The game readings of [costing-detail §8](../requirements/costing-detail.md#8-invention-and-copy-readings), taken 2026-12-02 (I1 to I3, C1, C2, N1 to N3), which needed no formula corrected; the estimate warning `INVENTION_ESTIMATED` removed by the developer on 2026-12-06, with migration `V20261206_2040` for stored results (step 8 of [Invention in plans and projects](invention-in-plans-and-projects.md#build-order)). Not read: an invention job's facility tax in an Upwell structure, an invention rig, and skills below V | The readings, checked in step 2 |

## Open questions

- ~~Which products a rig covers~~: **settled**, in the SDE's `indModifierSources` and `indTargetFilters` (above).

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
