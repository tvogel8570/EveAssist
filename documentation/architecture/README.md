# EveAssist Architecture

Status: draft, interview in progress.

This describes how EveAssist is built to meet the [requirements](../requirements/README.md). An earlier
prototype, the modules `Api/` and `Client/`, was removed from the working tree and is kept in git under the tag
`prototype-api-client`. It showed which tools work (Spring Boot, Keycloak, Postgres, Thymeleaf with Tailwind and
Alpine, Spring's `RestClient` against ESI, the Fuzzwork SDE dump), but it is not the architecture described here.

Each decision says what was chosen and why. **Agreed** decisions were made with the developer. **Proposed** decisions
follow from the agreed ones or are technical details. They stand unless the developer changes them, and they are listed
for review under [Open questions](#open-questions).
**Potential** ideas are options the developer has seen and not decided on: they are not proposed decisions and not in the open
questions, and nothing depends on them.

## Files

- [Inventory](inventory.md): how assets are stored and browsed, the filter and the page's two answers
- [UI conventions](ui-conventions.md): behaviour every page shares, starting with search boxes that refresh a list
- [Identity and ESI tokens](identity-and-tokens.md): sign-in, character linking, token storage and refresh
- [ESI access](esi.md): the ESI client, background fetches, freshness, prices and alerts
- [Data and ownership](data.md): database layout, ownership and sharing, SDE import and versioning
- [Projects: persistence and use cases](projects.md): the project's tables, use cases, quotes as snapshots and the steps to a UI-ready backend (proposed)
- [Project stock and job progress](project-progress.md): stock from linked containers, progress from corporation industry jobs (proposed, not built)
- [Market analysis](market-analysis.md): market data loaders, the analysis run, its tables, page and build order (partly agreed, not built)
- [Invention](invention.md): costing invented Tech II copies, the decryptor choice, research facilities and its build order (proposed, steps 1 to 6 built)
- [Invention in plans and projects](invention-in-plans-and-projects.md): costing invented items in plans and projects as the analysis does, before marked items go to a project or a plan (proposed, steps 1 to 8 built)
- [Attack watch](attack-watch.md): polling character notifications and sending attack alerts to Slack (proposed; built, not yet run beside Pekka)
- [Planetary industry](planetary.md): the product ranking and the system planner (proposed; both are built)
- [External REST API](api.md): the API for outside clients and automation, designed now and built later
- [Deployment and operations](deployment.md): dev, prod in AWS, backups, secrets and monitoring
- [Automating the deployment](deployment-pipeline.md): options for a deployment pipeline, **potential** (not proposed, nothing depends on them)
- [Log context and correlation](logging.md): MDC attributes and correlation ids for logs (proposed, a later work stream)
- [Code structure](code-structure.md): Spring Modulith for module boundaries, hexagonal layering inside modules with real domain logic

## Context

```mermaid
flowchart LR
    browser[Browser]
    client[External client<br/>later]
    subgraph aws[Prod: AWS / Dev: Docker Compose]
        app[EveAssist app<br/>Spring Boot]
        kc[Keycloak]
        pg[(Postgres<br/>app, sde, keycloak)]
    end
    idp[EVE SSO, Google,<br/>Discord, Facebook]
    sso[EVE SSO<br/>character linking]
    esi[ESI]
    kms[AWS KMS]
    fw[Fuzzwork SDE dump]

    browser -- HTTPS, session cookie, htmx, SSE --> app
    browser -- sign-in redirects --> kc
    client -. HTTPS, bearer token, /api/v1 .-> app
    kc -- brokers --> idp
    app -- OIDC --> kc
    app --> pg
    kc --> pg
    app -- authorization code, refresh --> sso
    app -- REST --> esi
    app -- unwrap data key --> kms
    app -- admin import --> fw
```

## Decisions at a glance

| Area | Decision | Status |
|---|---|---|
| Module layout | One new Spring Boot app in a new top-level module, with internal module boundaries; no code taken from `Api/`, `Client/` or `spikes/` | Agreed |
| UI | Server-rendered Thymeleaf with htmx, Tailwind and daisyUI; no React | Agreed |
| Data ownership | Owner column on every personal row, explicit share tables for groups later | Agreed |
| Refresh tokens | AES-256-GCM in the app, data key wrapped by AWS KMS (dev: key from `env.properties`) | Agreed |
| Log context | Correlation id and other attributes in every log line through MDC, carried across threads on purpose; not started | Proposed |
| Background tasks | In-process tasks, each run on its own virtual thread and kept to one at a time by an in-memory flag; no database lock held across ESI calls; fetch state in the database | Agreed |
| SDE | Fuzzwork Postgres dump, loaded into a staging schema, diffed against the live one, then swapped, during an outage | Agreed |
| Prod in AWS | One EC2 instance with Docker Compose (app and Keycloak), Postgres on RDS | Agreed |
| Alerts | Stored in Postgres, pushed to open pages with server-sent events (SSE) | Agreed |
| External REST API | Designed now, built later; Keycloak OAuth for third-party apps and personal access tokens for scripts; serves stored data only | Agreed |
| Language and framework | Java 25 and Spring Boot 4.1 | Agreed |
| Module folder name | `App/` (the prototype `Api/` and `Client/` were removed; see tag `prototype-api-client`) | Agreed |
| Sessions | Spring Session stored in Postgres | Agreed |
| Character linking | A separate EVE SSO application, called by the app directly, not through Keycloak | Agreed |
| SDE location | A schema in the app's database, not a separate database | Agreed |
| TLS and builds | Caddy on the EC2 instance; GitHub Actions builds images into Amazon ECR | Agreed |
| Code structure | Spring Modulith enforces module boundaries; hexagonal layering only inside `industry` and `market`; feature modules use the `esi` module's API directly | Proposed |
| Architecture checks | Modulith, jMolecules and ArchUnit rules in the build from the first commit of `App/` | Agreed |
| Pages, the API and the facade | Pages call use cases directly, the API and other modules call a small facade, and a plan can only be loaded through a viewer-checking class | Proposed |

## Module layout

Status: **agreed**.

EveAssist is one Spring Boot application, started as a new top-level module, `App/`. It is written from
scratch: nothing is copied or inherited from the prototype in `Api/` and `Client/`, or from the UI spikes in `spikes/`,
so that none of their shortcuts carry over. The prototype is no longer in the working tree; it stays in git under the
tag `prototype-api-client` as reference. The UI spikes were never merged: they are kept for reference on branch
`ui-spikes` (pushed to `origin`), and their findings are recorded below.

Why one application rather than the prototype's two: both would sign in through Keycloak and both would need the
database, and the Client would only relay calls to the Api. One deployable is cheaper to run on one EC2 instance and
simpler to keep working across several computers. The htmx pages and the later REST API are two sets of controllers
over the same use cases (see [Pages, the API and the facade](code-structure.md#pages-the-api-and-the-facade)).

Module boundaries inside the application are enforced (with Spring Modulith, see [Code structure](code-structure.md)):

| Module | Holds |
|---|---|
| `identity` | Accounts, profile, Keycloak sign-in, admin actions and the audit log |
| `characters` | Linked characters, ESI tokens, scopes and re-authorization state |
| `esi` | The ESI client: caching, rate limits, error limit, pagination |
| `sde` | Read-only access to the SDE and the SDE import |
| `inventory` | What the user's characters own, read from ESI: assets, their fetch state and the inventory pages (added 2026-11-09, see [Pilot inventory](../requirements/pilot-inventory.md)) |
| `industry` | Blueprints, facilities, plans, costing, projects, invention and job tracking |
| `market` | Public prices, orders, contracts, shopping lists and volumes |
| `trading` | A character's own market orders and wallet, their collection and the Market page (see [Trading](trading.md), added 2026-12-18) |
| `alerts` | Stored alerts, the SSE stream, job-finish and contract timers |
| `watch` | Attack alerts to Slack: consent, rules, destinations, polling and sending (see [Attack watch](attack-watch.md), added 2026-12-13) |
| `secrets` | The data key and the cipher for stored secrets (added 2026-12-13) |
| `planetary` | Planetary industry: the product ranking, the system planner and colony tracking (see [Planetary industry](planetary.md), added 2026-12-25) |
| `groups` | Phase 2: groups, membership, group roles and sharing |
| `api` | Later: the external REST API's controllers, tokens and rate limits (see [External REST API](api.md)) |

Modules talk only through their public services and events, and those services take and return plain objects, never
pages or JSON.

## UI

Status: **agreed**.

Pages are rendered on the server with Thymeleaf. htmx updates parts of a page (a recalculated plan, a moved job) and
receives alerts and fetch progress over SSE. Styling is Tailwind with daisyUI components, both built with npm by the
Maven build in place of the spikes' CDN links. UI text stays in `messages.properties`. Small pieces of JavaScript are
allowed where a screen needs them, such as drag and drop with SortableJS.

How it was chosen: the same plan editor was built in Thymeleaf with htmx, in React and in Vaadin (`spikes/ui/` on
branch `ui-spikes`), and a drag-and-drop job board was then added to the htmx and React versions.

- Vaadin was rejected because it keeps the UI of every open browser tab in server memory, which the developer does not
  consider scalable. It would also need sticky sessions for a second instance.
- React showed live previews while dragging (the job's duration and the slot count for the character under the
  pointer) and instant moves. It needed a second toolchain, the API types and rules written again in TypeScript, and
  routing of its own. The developer judged that not worth it for EveAssist's screens.
- htmx did everything the screens need, with the results shown after each click or drop.

What the htmx UI must get right, found while building the spikes:

- **Template tests**: every template is rendered in a test with sample data that covers each case (empty lists,
  missing values, rare item kinds), and the test fails on any error or on a missing message key (`??key??`).
  Thymeleaf checks nothing when the code compiles, so these tests are what catch mistakes before production.
- **One shared htmx set-up**, written and tested once: the CSRF header on every request; `HX-Redirect` when the session
  has expired, so the sign-in page is not swapped into a fragment; a visible message on 4xx and 5xx responses;
  `hx-sync` against overlapping requests; loading indicators.
- **htmx 4**: the developer chose it over 2.x, because it becomes htmx's `latest` version during 2027 and starting there
  avoids an upgrade. It swaps 4xx and 5xx responses by default, so `layout.html` turns that off with `noSwap`.
- **Table rows in an htmx response need `<hx-partial>`**, found by a browser test. htmx parses a response inside a
  `<template>`, whose parsing mode comes from the first tag, so a bare `<tr>` after an `<input>` is silently dropped, with
  a correct response and no error. Only a browser shows this, so each kind of update has a browser test.
- **A request waiting in an `hx-sync` queue sends the values from when it was triggered.** The shared set-up in `app.js`
  refreshes `expectedVersion` just before it is sent, or a quick second edit is refused as out of date.
- **`app.js` loads before htmx**, found by a browser test. htmx 4 starts on a timer when the page is already read, so it
  can start before a later deferred script has arrived. With `app.js` second, a late `app.js` made `/try` send an empty
  plan on reload, and the answer could replace the plan the browser had kept.
- **Latency**: screens are tried with Chrome's network throttling at 50 ms and 150 ms, which stand for a player near
  the AWS region and one on another continent.
- **Large plans** update only the rows that changed and the totals, not the whole tree.
- **Thymeleaf order**: `th:replace` runs before `th:if` and `th:each`, so on one element they do nothing useful. Put the
  condition or loop on a `th:block` around it. This caused a missing fragment and duplicated rows while `App/` was built.
- **Sorting** runs in the browser and lasts for one page view, so it costs no request. It is put back after an update.
- **Escaping**: only `th:text` is used for data. `th:utext` is not used for anything a user or ESI supplied.
- **Drag and drop**: the drop target is the whole column, and on drop the column under the pointer decides, not the
  last one the pointer crossed. The server checks every move.

## Open questions

- **Proposed decisions still to review**: the shape of the external API ([External REST API](api.md#shape)). The
  developer chose to keep it proposed until the phase that builds the API is decided, and to review it then.
- **Code structure**: [Code structure](code-structure.md) is proposed and still to review, except its architecture checks, which are agreed.
