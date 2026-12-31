# Project stock and job progress

Status: **proposed** (drafted 2026-12-30, for the developer's review). Being built: container linking (`ProjectContainers`) and
progress from stock (`ProjectProgressQueries`) are in place, with their page at
`/projects/{id}/progress`; jobs are read and
matched, with "In jobs", the unassigned card and a table of the project's jobs; lag and the datacores of invention are not. The container is picked in a search dialog (design B of
`../mockups/project-progress-page.html`, the developer, 2026-12-30). Opening the page queues a read; Refresh also reads
the names again. Refresh also reads blueprints and, with the Inventory feature on, the characters' items. The requirements are in
[Project stock and job progress](../requirements/project-progress.md). It builds on [Projects](projects.md),
[Inventory](inventory.md) and [Corporation data](esi.md#corporation-data).

## Who reads the jobs

The developer decided that **`industry` reads corporation jobs, and `inventory` never sees job data**, for privacy.

- `industry` gains the dependencies `characters`, `esi`, `inventory` and `logging`. `inventory` does not depend on
  `industry`.
- `industry` asks `inventory` only about stock: containers, their contents and blueprints, and who holds what. These
  plain records are `inventory`'s first public API.
- Which corporation a character is in, and whether it is a Director, already come from `characters`
  (`LinkedCharacter`).
- The developer decided that `DirectorHistory`, the choice of which Director to ask first, moves from `inventory` to
  `characters`, so that both use one. Done: it is keyed by account, EVE corporation id and route.
- `industry` keeps its own fetch state (`industry_job_fetch`), with the same guard against an "unchanged" answer for jobs
  never stored.

```mermaid
flowchart LR
    characters["characters<br/>corporation, Director"]
    esi["esi"]
    inventory["inventory<br/>assets and blueprints"]
    subgraph industry["industry, internal/project/progress"]
        jobs["job fetcher and matching"]
        calc["ProjectProgress<br/>pure domain"]
        tables[("project_container<br/>project_job<br/>project_blueprint_seen<br/>industry_job_fetch")]
    end
    esi -- assets, blueprints --> inventory
    esi -- jobs --> jobs
    characters --> jobs
    inventory -- CorporationStock --> calc
    jobs --> tables
    tables --> calc
```

`industry` publishes no event for this yet. `IndustryJobsFetched` in [Code structure](code-structure.md#events) is about
characters' jobs and alerts.

## Feature and scope

A new `Feature.CORPORATION_JOBS` with `esi-industry.read_corporation_jobs.v1`, building on `CORPORATION_BLUEPRINTS` (which
builds on `CORPORATION_ASSETS`), because the ME of a running job comes from the blueprint. Jobs are read with a Director's
token, as assets and blueprints are. ESI names Factory Manager as the role, so a Factory Manager who is not a Director is
not used.

## ESI

`GET /corporations/{corporation_id}/industry/jobs?include_completed=true`, paged, cached 300 seconds, rate-limit group
`corp-industry` (600 tokens per 15 minutes, shared with corporation blueprints).

- `include_completed` is needed: without it a job disappears when delivered, and a delivery after the asset data would be
  missed. It returns up to 90 days of the whole corporation's jobs.
- **The cache must not hide jobs from a new link.** Jobs that match nothing are not stored, so after a 304 there is
  nothing to match again. Linking or unlinking a container, and adding a product, therefore forget the cached jobs route
  (a new `EsiClient.forgetCorporationJobs`, not `forgetCorporation`, which would also drop the assets).
- Read when a project with containers is opened, and on its Refresh button, while the user is signed in. No background
  read without a session.
- The checkpoint under [Background fetches](esi.md#background-fetches) applies before deployment.

## Age of the data

The lag rules compare job times with the time of the asset data. The column `corporation_fetch.data_at` holds it (built):
the answer's `Expires` less the route's cache time of one hour, set on every answer, "unchanged" included.

**`Last-Modified` is not that time.** In the asset reads stored in the dev database (seen 2026-12-30), a list that had
changed had a `Last-Modified` within 8 seconds before the read, but a list that had not changed kept one up to 26 hours
old, while its `Expires` was still an hour after the read. `Expires` less an hour matched the read, or the moment ESI made
the copy shortly before it, every time. A test in the game agrees (2026-12-30): a stack moved into a container at 23:41, just after a read whose `Expires` less
an hour was 23:40:56, was not in that copy and was in the next one, read at 00:43. How soon before a read a change is
already in the copy has not been measured, so the 5 minute window stays.

## Containers

- **Which containers can be linked:** assembled items in `corporation_asset` whose SDE type is a container. Telling a container, or a blueprint, by its type is a new `sde`
  read.
- **Names of empty containers.** `AssetClassifier.namedCandidates` asks only about items that hold something, so a new,
  empty container has no name. For corporations it now also asks about assembled containers, empty or not (built). Not about every
  assembled item: broad name requests hit ESI's 429 on `corp-asset`. In the dev data of 2026-12-30, 45 of 189 assembled
  containers in 4 corporations were empty, so each corporation still takes one names call. Container types are SDE groups
  12, 340, 448 and 649 (`SdeService.containerTypes`).
- **Stock** is the rows of `corporation_asset` whose `location_id` is a linked container, where the item is not assembled
  or its SDE type is a blueprint. Blueprints go by category, because a blueprint copy is marked assembled.
- A linked container that is no longer in the assets (trashed, repackaged, or the corporation dropped) is shown as not found. It is not unlinked by itself.
  Repackaging gives a container a new item id (seen 2026-12-30), so it has to be linked again. An audit log container can
  only be repackaged after at least 3 weeks empty (the developer).

## The facility of a job

A job gives the id of the station or structure it runs in (`facility_id`), and a container's place is a station or
structure id too. A project facility holds no such id: it has a type, a system and its bonuses. So the place is known,
and which of the account's facilities is there is what is missing.

The developer decided that **`facility` gets an optional `location_id`**, and that linking a container asks once which
facility its station or structure is. The answer serves every project, and goes in the account's export with the
facility.

Proposed:

- A facility in the same system is preselected.
- A job's facility is the one with its `facility_id` as `location_id`. With none, or several and the item's facility not
  among them, the item's facility is assumed and the line says so.
- What is still to build keeps the item's chosen facility. The answer changes no costing.

**To check against a real job:** that `facility_id` is the id the container's place has. The spec also gives a corporation
job a `location_id`, "location for the industry facility", so compare both.

## Tables

All `industry`'s, account-owned with `ON DELETE CASCADE`. None has a foreign key to `corporation`, because that row is
deleted and made again when an account's characters leave and rejoin. They hold the EVE corporation id.

| Table | Holds | Notes |
|---|---|---|
| `project_container` | `project_id`, `owner_account_id`, `eve_corporation_id`, `container_item_id`, `live` | **One live project per container:** a unique index on `(owner_account_id, container_item_id) WHERE live`, so the database enforces it. `live` is false while the project is archived |
| `project_job` | `owner_account_id`, `job_id`, `project_id` (null is unassigned), `assigned_by` (`container` or `user`), `rejected`, `activity_id`, blueprint id and type, product type, `runs`, `successful_runs`, `status`, start, end and completed times, facility, output and blueprint location ids | Unique on `(owner_account_id, job_id)`, upserted by each read. The installer is stored only when it is one of the account's own characters, so the page can name them and call everyone else another member. Other members' ids and the completer are not stored. A cancelled or reverted job's row is deleted |
| `industry_job_fetch` | `owner_account_id`, `eve_corporation_id`, fetched and data times, problem | The state of each jobs read |
| `project_blueprint_seen` | `project_id`, `blueprint_item_id`, `type_id`, `me`, `te`, `runs` | Every blueprint seen in a linked container, kept after it disappears, so that a job's ME is known while the blueprint is in use |

Linking a container and assigning a job are allowed for a Quoted project, and neither changes `project.version`: they do
not change the costing. These tables go in the account's export and are excluded from `support_ro` with the other
project tables (issue #63).

The developer decided that **a Quoted project counts as live** and that archiving frees its containers.
Restoring a project whose container is now taken restores it without that link and says so.

## Matching jobs

On each jobs answer, for each job:

1. Its `output_location_id` is a live linked container: that project. Else its `blueprint_location_id` is one: that
   project.
2. Else, if the user assigned or rejected it before, it stays so.
3. Else it is **unassigned** if it is not delivered, makes something a live project needs, and started after that project
   did. The suggestion is the newest such project.
4. Else it is not stored.

A delivered job that fits no container is left out: its output is wherever it went, and counts once it is moved in.

As built: only a manufacturing job waits for a decision, until invention is counted. A job of an archived project is left
as it is, because the project holds no containers to match it by. The job data is taken as `Expires` less 5 minutes.

## Working out what is left

`ProjectProgress` is pure domain, like `ProjectCosting`, and is computed when the page is read. Nothing it works out is
stored.

**Inputs:** the project's products, bought parts and builds, the recipes, the container stock, the project's jobs and the
time of the asset data. The builds are made from the project's tables by the same code as a costing, so that part of
`ProjectCostings` moved into `ProjectBuilds`, which both use (for a Quoted project too, which costing refuses). Facility terms are the
**current** ones, not a quote's frozen ones, because jobs are installed now.

**Stock is corrected for lag first**, with `t` the time of the asset data:

| Job | Correction |
|---|---|
| Started after `t` | its materials are still listed: take them off |
| Delivered after `t`, output into a linked container | not listed yet: add the output |
| Either time within 5 minutes of `t` | both readings are computed, see below |

The taking off never goes below zero.

**Then one walk, parents before parts.** A product's need is its quantity. For each item:
`to build = max(0, need − have − in jobs)`, `surplus = max(0, have + in jobs − need)`. Only `to build` is turned into runs
and jobs, by the item's split policy, and only those jobs' materials add to the need of what is below. A bought item has
`to buy = max(0, need − have)`.

The developer decided that **Needed means needed by what is still to be built**, not by the whole project: with a parent finished, its parts read
Needed 0, and any held are surplus.

- "In jobs" is `active`, `paused` and `ready` manufacturing jobs: runs times the recipe's units per run.
- A job's materials are the recipe at the seen blueprint's ME and the item's facility bonus, through `JobCosting`, so
  the rounding is costing's. With no blueprint seen, the project's typed ME is used and the line says so.
- A job's facility bonus is that of [the job's facility](#the-facility-of-a-job).
- **The inputs are assumed to come from the project's containers**, as the developer confirmed. A job has no field for
  where its materials came from.
- To buy depends on how the remaining runs are split, so it can differ by rounding from what the jobs installed in the
  end use.

**Uncertain lines.** For a job within 5 minutes of `t`, the walk runs twice: once reading every such job against the
project (materials still listed, output already counted), once in its favour. A line whose figures differ is marked
uncertain and carries both. The 5 minutes is a property.

The developer decided that the page shows the **cautious figures with a ⚠ marker**, those of the run against the project,
so To build and To buy are the higher values. The other figures show on hover or tap.

A stale job read is the other way round: if the asset data is more than 5 minutes newer than the job data, a job that
has since been delivered would count twice, and the page says the job data is older.

## Blueprints on the page

Built (`BlueprintCoverage`), as layout A of `../mockups/project-blueprints.html` (the developer, 2026-12-31). It needs no jobs and no new scope: `inventory` already reads corporation blueprints (`corporation_blueprint`:
item, type, location, ME, TE, runs), behind `Feature.CORPORATION_BLUEPRINTS`.

- `CorporationStock` adds the blueprints directly in given containers, and where else the account holds a blueprint type.
- Runs needed of an item = to build / units per run, rounded up. Runs held = the runs of its copies in the linked
  containers; an original there covers any number. Short = needed less held, never below zero.
- An invented item short of runs also takes runs of the blueprint it is invented from: one for each attempt, the attempts
  expected (`InventedCopy.attemptsFor`) rounded up. They are added to that item's runs needed, also when it is not built.
  A Tech III relic is not a blueprint and is left out.
- No blueprint in use is in the list, so runs in a running job are not counted as held. The page says so until jobs are read.
- Opening the page and Refresh also queue the blueprint read, which refreshes characters' blueprints and items too. With the feature off, the section says so.
- No time and no delivery date are shown ([requirements](../requirements/project-progress.md#blueprints)).

## Invented items

As [the requirements](../requirements/manufacturing-invention.md) define, and the developer confirmed, the datacores are
part of building an invented item, with the decryptors and any Tech I copy bought from contracts. So they are material
lines with Needed, Have and To buy. Costing folds them into the blueprint cost, so progress works them out itself:

1. Take the runs still to build, after stock and manufacturing jobs.
2. Take off the runs on invented copies in the linked containers. Each copy is one job, at its own ME.
3. The rest is invented: the whole number of attempts expected to give those runs (`InventedCopy.attemptsFor`, rounded
   up), with the item's decryptor choice.
4. The attempts' datacores, decryptors and bought copies add to the need.

An invention job's output counts once delivered, as copies with `successful_runs`. While it runs, its datacores are
already gone, so the developer decided that the running job's attempts come off step 3 for datacores and decryptors
only. A job does not say which decryptor it used, so the item's choice is assumed.

## Unassigned jobs on the page

The developer chose a card above the tables ([mockup](../mockups/project-unassigned-jobs.html), option A). It is shown
only when there is something to decide. Each job has a project picker, Add and **Not a project job**. After a choice, the
page says where the job went, with an undo. Only the account's own characters are named as installers.

## Use cases

`inventory` offers `CorporationStock` (built: containers, contents, holdings and the state of each read) and
`CorporationFetchQueue` (built). `CorporationStock` gets blueprints for
[the blueprint section](#blueprints-on-the-page). Container contents are taken by the blueprint category
in the SDE, not by the copy mark.

| Use case | What it does |
|---|---|
| `ProjectContainers.available / link / unlink` | Lists the corporation containers that are free to link, and keeps the links |
| `ProjectProgressQueries.of(viewer, projectId)` | Built lines, material lines, surplus, unassigned jobs, gather list, the age of both reads, and warnings |
| `ProjectJobs.assign / reject / undo` | Gives an unassigned job a project, which may be another than the page's, or marks it as not a project job |
| `ProjectEntry.refreshProgress` | Queues the corporation reads, as [What starts an ESI fetch](code-structure.md#what-starts-an-esi-fetch) requires |

**Gather list:** for each item with something to build or buy, where the account's characters and corporations hold it,
from `holder_asset`, worded as the Inventory page words places. Stock in another live project's container is shown and
marked as that project's.

## Build order

1. Containers: the names of empty ones, `data_at`, `project_container`, link and unlink, and `facility.location_id` with
   the question at linking.
2. Progress without jobs: the materials list and Needed, Have, To build and To buy from stock alone, with the gather list.
   After these, and before jobs: blueprints held and runs short, in the same PR as steps 1 and 2 (the developer,
   2026-12-31).
3. Jobs: the feature and scope, the read, `project_job`, matching, "In jobs", unassigned jobs. The privacy statement is
   updated here.
4. Lag: `project_blueprint_seen`, the corrections and uncertain lines.
5. Invention.

Steps 1 and 2 are useful on their own and need no new scope. `project_blueprint_seen` starts filling in step 3, so that
ME is known by the time step 4 uses it.

## Tests

- `ProjectProgress` with numbers worked by hand: a split over several jobs, surplus, a finished parent, each lag case on
  both sides of the 5 minutes, and the observed Ballistic Control System job (2 runs, ME 10, 1% bonus).
- Matching with job data as observed: output and blueprint location the container's item id, and the office id for a
  hangar delivery.
- The database refuses a second live link to a container.
- A 304 after linking still finds the jobs.

## Not covered and open

- **Reactions** need their recipes and activity first.
- **Turning the jobs feature off:** proposed to keep the stored jobs, as other corporation data is kept.
- To measure: how long before `data_at` a change must be made to be in the copy.
- Not observed: whether a blueprint in use is missing from the corporation's
  blueprint list as it is from the assets.
