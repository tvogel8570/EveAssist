# Planetary industry

Status: draft. The developer brought planetary industry (PI) into scope on 2026-12-25, for the product ranking and the
system planner described here.

## What it answers

1. **Ranking:** which PI products pay best in Jita after fees and customs tax, and how steady they are.
2. **System planner:** which of them a system's planets can make, and how a number of pilots should split those planets.

3. **Colony tracking:** what a user's own colonies are doing and how much they really yield (see below).

The first two read nothing about a character: both use the SDE and public market history.

**Pending, not ready for implementation:** allocation and yields across several accounts (slice D). It needs
[groups](groups.md), which are not ready for implementation (the developer decided on 2026-12-27).

## Terms

| Term | Meaning |
|---|---|
| P0 | A raw resource extracted from a planet |
| P1 to P4 | The four tiers of processed commodities |
| Colony | One pilot's buildings on one planet. A pilot has one per planet, and six with maximum skills |
| Di-way | A colony that extracts two raw resources and makes one P2 from them on the same planet |
| Factory planet | A colony that only manufactures, from commodities hauled in from other planets |

## Ranking

- Lists the P1 to P4 products, ranked by **net ISK per P1 unit**: price less sales tax, broker fee and customs tax,
  divided by the P1 units that go into one item. This compares tiers on the extraction they use.
- Through a factory planet, the tax on exporting and importing the P1 comes off too.
- Prices are **monthly averages of The Forge**, over the last 12 finished months. Each product shows the mean, the worst
  and best month, the swing and the units traded per day. The units are a 15-day average, and the page says so.
- Two figures show recent movement of net ISK per P1: **30 day change**, the last 30 days of history against the 30
  before, and **30 day slope**, how far a straight line through the last 30 days moves, as a part of their average.
  The developer could not choose between them on 2026-12-26 and asked for both.
- Each product says which planet types can make it on one planet, or that it needs a factory. Every P3 and P4 needs a
  factory (the developer decided on 2026-12-26).
- A product whose history has not been read says so. One with fewer than 12 months says how many it has.
- Sales tax (3.375%), broker fee (1.5%) and customs tax (5%) are inputs with these defaults.

## System planner

- The user picks a solar system from a list that fills as its name is typed, the number of pilots and the planets per
  pilot (default 6).
- It allocates colonies that make their product **on one planet**, and only P2. Products that need a factory are listed,
  not allocated.
- **No P3 colonies on one planet** (the developer decided on 2026-12-26): they reviewed the power requirements, and a P3
  colony producing as much as a P2 one does not fit even with a fully upgraded command center.
- **Exclude jumpy** leaves out products whose price swings by 8% or more, and says which.
- **Excluding a product** (the developer decided on 2026-12-27): the × beside a product in the price risk table leaves
  it out of the whole plan, and its colonies go to other products. The excluded products are listed above the plan, each
  a link that brings it back.
- **Pilot limit:** at most N colonies on one planet make the same thing. The user chooses whether that counts **per
  product** or **per raw resource**, or applies no limit. The default is 5 per product.
- Output is assumed to be **10 P2 per hour per planet**, an input: what two Advanced facilities make, fed by four
  Basic ones, two to each raw resource (the developer decided on 2026-12-27). It takes the extractors to keep them
  fed. Every planet type is assumed to yield the same.
- It shows the colonies on each planet, the planets of each pilot (never the same one twice), ISK per pilot for 30 days
  with the worst and best month, what the limit costs, and each product's share of The Forge's daily volume.
- **Price risk**, above the colonies: for each product of the plan its share of the ISK, worst month, swing and both
  30 day figures, marked **falling** (a 30 day figure of -10% or worse) or **jumpy** (a swing of 8% or more). A bar shows
  where the ISK comes from, with what a pilot would earn if every product were at its own worst month at once. The
  developer chose this from [a mockup](../mockups/planetary-planner-risk.html) on 2026-12-26, because a colony takes
  effort to set up and prices move while it produces. The limits of the two marks are the proposed ones, not measured.
- **Nothing is saved.** The inputs are in the page address, so it can be bookmarked or shared.
- The web server's access log does not keep the system from that address.

## Colony tracking

Brought into scope by the developer on 2026-12-27. Built. A colony with only factories is listed too, with their recipes and
when they last began a cycle.

- An account turns on **Track colonies**. It asks each character for `esi-planets.manage_planets.v1`, and every
  character that granted it is read. It says that it reads while the user is signed out.
- Colonies are read **also while the user is signed out**, because ESI keeps no past extractor programs: one replaced
  between two reads is lost. This is a second exception to the rule in [ESI access and tokens](esi-access.md).
- The developer changed the layout on 2026-12-31: **one row for each character** with colonies, showing the soonest
  expiry, the number of planets and the latest change. Opening the row shows that character's colonies. Which rows are
  open is remembered in the browser.
- A Colonies page shows each character's colonies: extractors and when they expire, factories, how long each program
  feeds the factories (for example 5.1 days from a 4 day program), and when the colony was last changed in the game.
  Stored contents are not shown as current.
- ESI gives a colony as it was at its owner's last change there, and the page says so. ESI's spec says it is
  recalculated when the colony is viewed in the game, but on 2026-12-27 viewing an expired colony changed nothing and
  only a submitted change did (one colony observed). On 2026-12-31 the developer viewed two colonies with running
  extractors and submitted nothing: ESI's times and stored contents were unchanged about 1 hour later. The same day
  they moved goods from one of those colonies' launchpad to the customs office: at the next read (about 17 minutes
  later) `last_update` was the time of the move, and factory cycle times and stored contents had been brought up to it.
  The extractor programs were unchanged. So `last_update` does not mean that the extractors were restarted.
- Every extractor program that was read is kept, so that real yield can be compared with what the planner assumes.
  Programs are kept until the character or the account is deleted, or tracking is turned off.
- **Turning tracking off deletes** the stored colonies and programs.
- No alerts in the first release.
- The first layout, chosen from [the mockup](../mockups/planetary-colonies.html) on 2026-12-27, was one table of every
  colony, the soonest expiry first. Characters and each character's colonies keep that order.

## Layout

The developer chose from [the mockup](../mockups/planetary-industry.html) on 2026-12-25: the ranking is **one table** with
tier and "made on" filters, and the planner shows **colonies by planet first, then planets by pilot**.

## The page says what is assumed

Output per hour, equal richness of planets and the pilot limit have not been measured, and the pages say so beside the
totals.

## Open questions

- Is the real limit per product or per raw resource, and is 5 right?
- How much does one Di-way planet yield per day, and how much less with more pilots on it?
- Should a later version allocate factory chains, once their yield is measured?
- Should a later version save plans?
