# Planetary industry

Status: **proposed**. The product ranking is built. The system planner is not yet. This is the design for
[Planetary industry](../requirements/planetary-industry.md).

## Module

`planetary`, depending on `identity`, `sde` and `market`. It has calculations of its own, so it is layered:
`internal/domain`, `internal/application` and `internal/web`. It stores nothing.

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
- A product is taken to be made **on one planet** when a planet type has all its raw resources. That includes 8 of the
  P3s, though running that many extractors on one planet has not been tried. Everything else goes through a factory.
- The monthly price is ESI's daily averages weighted by volume. It is of all trades in The Forge, not only sell orders
  in Jita.

- The **30 day change** takes the volume-weighted price of each 30 days, then the net of it. The **30 day slope** is a
  least-squares line through each traded day's net, and each day counts once whatever its volume (`domain.Trend`).
  Both are left empty when what they divide by is not above 0.

## Page

`GET /planetary`, with the tier, the planet type and the three fees in the address. A fee that is not a percentage gives
a message and the usual fees.
