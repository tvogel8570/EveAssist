# Planetary industry

Status: **proposed**. The product ranking and the system planner are built. This is the design for
[Planetary industry](../requirements/planetary-industry.md).

## Module

`planetary`, depending on `identity`, `characters`, `esi`, `sde`, `market` and `logging`. It has calculations of its
own, so it is layered: `internal/domain`, `internal/application` and `internal/web`. The ranking and the planner store
nothing. Colony tracking adds `internal/background` and `internal/persistence`.

It is not part of `industry`, which is about blueprints, plans and projects.

## Where the data comes from

| Data | Source |
|---|---|
| Recipes and cycle times | SDE `planetSchematics` and `planetSchematicsTypeMap` |
| What each planet type can extract | the extractors (group 1026): attribute 709 is the resource, 1632 the planet type |
| What a customs office counts a unit as worth | attribute 1640 on each commodity |
| Prices | The Forge's monthly history, from `MarketHistoryService.months` |
| Units a day | `MarketHistoryService.figures`, over 15 days |
| The two trends | The Forge's daily history of the last 60 days, from `MarketHistoryService.recentDays` |

`sde.internal.PlanetaryData` reads the SDE's part once, at start-up. The history loader reads the planetary products
beside the blueprint products (see [History](market-analysis.md#history)), so there is no new table.

## Ranking

- **Net per P1** = (price × (1 − sales tax − broker fee) − customs tax) ÷ P1 units in one item.
- **Through a factory planet**, the P1 is also exported and imported: P1 units × customs tax × the P1's customs value
  × 1.5 comes off first. A launchpad taxes an export at the full value and an import at half (SDE attributes 1638 and
  1639).
- A P1 or P2 is taken to be made **on one planet** when a planet type has all its raw resources. Everything else, and
  every P3 and P4, goes through a factory (`ProductTree.madeOnOnePlanet`).
- The monthly price is ESI's daily averages weighted by volume. It is of all trades in The Forge, not only sell orders
  in Jita.

- The **30 day change** takes the volume-weighted price of each 30 days, then the net of it. The **30 day slope** is a
  least-squares line through each traded day's net, and each day counts once whatever its volume (`domain.Trend`).
  Both are left empty when what they divide by is not above 0.

## System planner

- `SdeService.planetsOf` gives a system's planets; a planet with no extractors has no PI.
- Offered to each planet are the P2s whose raw resources it has, at the mean of the monthly net. One that would lose
  money is not offered, so that placing as many colonies as possible is always worth it.
- A product in `exclude` (a type id, repeated in the address) is not offered to any planet.
- The pilot limit applies to each planet. `domain.PlanetOptions` tries every mix of a planet's products,
  `domain.ColonyAllocation` combines the planets by dynamic programming, and `domain.PilotRota` deals the colonies out
  one pilot at a time, so no pilot gets a planet twice.
- A colony's 30 days are its net per P1 × 16 × P2 per hour × 24 × 30, whatever it makes.
- `GET /planetary/planner/systems` draws the list of systems under the search field.
- The worst and best month are of the whole plan, among the months all its products traded in.
- `domain.PriceRisk` holds a product's risk figures and marks. The stressed total takes each product's own worst month.
- The web server's access log drops `system` and `systemSearch`, and its error messages drop the whole query
  (`Infrastructure/prod/Caddyfile`).

## Page

`GET /planetary`, with the tier, the planet type and the three fees in the address. A fee that is not a percentage gives
a message and the usual fees.

`GET /planetary/planner` has the system and every input in its address. A search lists systems as links. Nothing is saved.
Input that is out of range gets a message and no plan.

## Colony tracking

The collection and the page are built.

`GET /planetary/colonies` is one table, soonest expiry first; colonies with no extractor come last and show what their
factories make and when one last began a cycle, since ESI has no "running" flag. A visit makes the account's
characters due if they were read more than 10 minutes ago, for the reader's next look. `domain.Extraction` is the
formula from ESI's documentation, with each cycle rounded down. "Feeds factories" is the program's yield of the
resource that runs out first, against what that colony's factories take of it.

- The account turns on `Feature.PLANETARY` ("Track colonies"). `ColonySchedule` looks every 5 minutes, and
  `ColonyPoller` reads each tracked character that is due: hourly, or 10 minutes after a failure. It reads with nobody
  signed in (see [Work with no signed-in person](code-structure.md#work-with-no-signed-in-person)).
- One character costs the colony list and one call a colony, at most 7, in the `char-industry` rate group.
- A character can also be read on request (`POST /planetary/colonies/refresh`): it is made due and
  `ColonyReadAsked` starts the reader at once. Not within 10 minutes of its last complete read, which
  `list_read_at` records whether or not anything changed. A request during a run waits for the next look.
- Only the list is stored in `esi_cache`. A colony's route is asked without an `ETag`, because its cache key would name
  the planet beside the character in a table that support can read. The hourly schedule and the 10 minutes above keep calls behind ESI's
  10 minute cache.
- `planetary_fetch` has one row a character, and the other tables cascade from it. `planetary_pin` is replaced at each
  read. `planetary_extractor_program` has one row for each start of each extractor (`install_time`) and stays when the
  colony is gone. `planetary_extractor_head` holds where each head of a program was, as last read, and goes with
  its program. `planetary_pin_content` holds what each building held, replaced with the buildings. Links, routes and
  building positions are not stored.
- The page also names a raw resource that runs out before the extractors are restarted, with the units missing
  (`domain.Shortfall`), for a restart 5 days after the last. A resource the factories use and nothing extracts counts.
  It takes the contents to be as of the colony's `last_update`, which has not been checked against the game.
- Turning the feature off deletes the account's rows at once (`characters.FeatureDataOwner`), and each run deletes what
  belongs to no tracked character, which covers a read that finished just after.
- The export holds the extractor programs. Support can read none of these tables.
- No log line names a system or a planet.
