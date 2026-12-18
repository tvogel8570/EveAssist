# Attack watch (POCO, structure and starbase alerts)

Status: draft, interview in progress.

This replaces Pekka, a quick prototype (repository `pekka`, outside this repository). Pekka polls the ESI notifications of one
character and posts CONCORD alerts about attacks on that character's customs offices (POCOs) to Slack. Once this feature is
built and tested, Pekka is shut down. Pekka was written quickly, with many hardcoded values, so it is a source of behaviour to
keep and not a design to copy.

## What Pekka does today (behaviour to keep)

- Every 60 seconds it reads the character's notifications from ESI (`/characters/{id}/notifications/`).
- It selects notifications sent by CONCORD (sender id `1000125`) whose type contains "Orbital": `OrbitalAttacked` and
  `OrbitalReinforced`.
- For each one it posts a Slack message that starts with `@channel` and gives: the time in EVE time, the watched character and
  its corporation, the POCO (type, planet, planet type, system), the aggressor (character, corporation, alliance or "not in
  alliance"), and the shield remaining (attacks) or the time the reinforcement ends (reinforced). Names link to zKillboard, and
  the system also links to a map and a wiki.
- It remembers the newest notification it handled, so that nothing is sent twice.
- After a restart, it ignores notifications older than 5 minutes before the start (or older than a time given at launch).

## Terms

- An **alert rule** says: for this character, when a notification of these types arrives, send to this destination with this
  ping. A character can have several rules (for example, POCO attacks to one channel and structure attacks to
  another).
- A **destination** is where a rule's alerts are sent: a service type (for now only Slack) and the named settings that service
  needs.
- A **watched character** is a character that has at least one alert rule.

## Requirements

### Who is watched, and who configures it

- Any user's character can be watched, and **the user sets it up themselves** (the developer decided on 2026-12-13,
  replacing an earlier decision that an admin creates the rules). A user creates, changes and removes the rules of their own
  characters. No admin is involved, and no admin sees a character's rules, token or notifications.
- A character is watched only while its **notification alert** switch is on. Consent is per character. While it is off, the
  character is not polled for attack alerts and nothing is sent.
- **Turning the switch off deletes** that character's alert rules and waiting alerts (the developer decided). Its button is
  red. Turning it on again starts with no rules. The account's [destinations](#destinations) stay, because other characters
  may use them.
- A new rule starts with customs office attacked and reinforced and a ping to everyone. The user can send a **test
  message**, which pings nobody, to check the token and channel. Saving does not depend on it.
- The user is told on the character's page when EVE no longer lets the notifications be read, and can give permission again.
- Watching needs the notifications scope (`esi-characters.read_notifications.v1`). A character without it is marked as
  missing the scope, as described in [ESI access and tokens](esi-access.md#failures).
- A rule also asks for the structure scope (`esi-universe.read_structures.v1`), used only to show structure names. It is
  optional (see [Names in messages](#names-in-messages)).
- The watched character (the one whose notifications raise the alerts) must hold the `Director` or `Station_Manager` role in
  the corporation that owns the POCOs, structures or starbases (the developer decided). ESI spells the second role
  `Station_Manager`. A character without either role may not receive these notifications, so its rules would stay silent.
- This is an exception to the rule in [ESI access and tokens](esi-access.md#when-character-data-is-fetched) that nothing is
  fetched for signed-out users: watched characters are polled whether or not anyone is signed in, using the stored refresh
  token. Nothing else about those characters is fetched while signed out.
### Alert rule contents

Each rule stores, per user (the developer decided):

- the character it watches;
- the notification types it matches;
- its destination (see [Destinations](#destinations));
- an optional **intro line** of the user's own, and a **full or short** layout (the developer decided on 2026-12-13). The
  rest of the message comes from a [template](#message-templates);
- the ping: everyone, those active or none. For Slack these are `@channel`, `@here` and no mention;
- any other setting the rule needs.

A rule stores **no links** of its own (the developer decided on 2026-12-13, replacing link templates on each rule). Links come
from the message templates (see [Message templates](#message-templates)).

Credentials are encrypted at rest, never shown again after saving, never logged and never committed. Pekka's seed code holds a
token in source, and none of that is carried over.

### Message templates

Decided on 2026-12-13, so that the developer's group keeps its own links while pilots outside it use the feature:

- A message is made from a **template**. EveAssist has two built in, full and short, which a rule chooses between. Their
  only links are to zKillboard: a character's, corporation's or alliance's name is the link, and the system's name is
  followed by one.
- A deployment can add **one group template** (full and short), kept in files on the server and **never in this repository**.
  It applies to watched characters in the corporations or alliances the deployment lists. The developer's group uses it for
  its Tripwire and wiki links, which Pekka added and users find very useful. A character who leaves those corporations gets
  the built-in message from the next alert.
- A template's links and bold text are written in a neutral form, not in one service's own, so that the same template works
  for another service later.
- Users writing their own templates is later work. Placeholder names are a promise to users from then on, not before.

### Destinations

Other services may need differently named secrets, or a different number of them, so a destination is stored in a generic
shape from the start (the developer decided). This is deliberately limited:

- A destination is a **service type and a set of named settings**. Each setting is marked secret or not, and the secret ones
  are encrypted at rest.
- A destination belongs to the **account** and has a name. The user manages them on their **own page**, and any rule of any
  of their characters can pick one (the developer decided on 2026-12-13, replacing one token for each character).
- Settings of the service as a whole, such as a Slack workspace token, belong to the destination. Where in it an alert goes,
  such as a Slack channel, belongs to the **rule**.
- **Only Slack is built.** A destination holds its token (secret), and a rule holds its channel. They are the **user's own** Slack workspace and
  token, not the operator's (the developer decided).
- **The user enters the token themselves, and no admin ever sees it.**
- A destination is removed when the user deletes it or their account. One that rules still use cannot be deleted.
- Sending goes through one small interface per service type. Each service type validates its own settings and translates the
  rule's ping.
- Retry, the 2-hour stop, waiting alerts and the failing mark work the same for every service type.
- Not built now: any other service (such as Discord), a form generator or a plugin system.

### Privacy and data export

- The privacy statement says what this feature stores (rules, destination settings including the Slack token, notification positions and
  waiting alerts), that watched characters are polled while nobody is signed in, that alert contents are sent to the user's Slack workspace, and that
  turning "notification alert" off deletes the rules and waiting alerts, while a destination and its token stay until the
  user deletes it or their account.
- The export of a user's data (see [Users, accounts and roles](users.md#exporting-an-accounts-data)) includes the alert rules
  but **no tokens, credentials or other secrets** (the developer decided).

### What is watched

A rule can match these types (the developer decided the scope):

| Group | Types | Sender seen |
|---|---|---|
| POCO attacked and reinforced | `OrbitalAttacked`, `OrbitalReinforced` | CONCORD (`1000125`) |
| Upwell structure attacks | `StructureUnderAttack`, `StructureLostShields`, `StructureLostArmor`, `StructureDestroyed` | `1000137` |
| Upwell structure fuel and power | `StructureFuelAlert`, `StructureServicesOffline`, `StructureWentLowPower`, `StructureWentHighPower` | `1000137` |
| Starbase (POS) | `TowerAlertMsg` (attacked), `TowerResourceAlertMsg` (fuel) | `1000137` (`TowerAlertMsg`) |

- Notifications are matched by exact type name alone. Pekka's "type contains Orbital" match and its CONCORD sender check are
  not kept: structure and starbase notifications come from `1000137`, so a CONCORD check would drop them all.
- No sample has been seen of `StructureLostArmor`, `StructureDestroyed` or `TowerResourceAlertMsg`. Their senders and fields
  are not confirmed.
- No other types are in scope (the developer decided). This includes skyhooks, mercenary dens, reagent alerts
  (`StructureLowReagentsAlert`, `StructureNoReagentsAlert`), sovereignty, wars, industry jobs paused
  (`StructuresJobsPaused`) and unanchoring. Services going offline and power changes were added on 2026-12-18 (the developer
  decided): they are the first warning that a structure has run out of fuel.

### Notification text

Seen in real responses on 2026-12-12 (two characters):

- The text is **YAML**, including anchors and aliases (`&id001`, `*id001`). It is read with a YAML parser that only builds
  plain data (no arbitrary types). Pekka's line-by-line `key: value` split is not kept.
- Field names differ between types: orbital notifications use `solarSystemID`, structure notifications `solarsystemID`.
- `OrbitalAttacked`: `aggressorID`, `aggressorCorpID`, `aggressorAllianceID` (may be `null`), `planetID`, `planetTypeID`,
  `typeID`, `solarSystemID`, `shieldLevel` as a fraction (0 to 1).
- `OrbitalReinforced`: the same without `shieldLevel`, with `reinforceExitTime` (Windows FILETIME). Checked
  against the in-game mail for one event: the converted time matched (2026-12-14 04:58 UTC).
- `StructureUnderAttack`: `structureID`, `structureTypeID`, `solarsystemID`, `charID`, `corpName`, `allianceID`,
  `allianceName`, and `shieldPercentage`, `armorPercentage`, `hullPercentage` (0 to 100).
- `StructureLostShields`: `structureID`, `structureTypeID`, `solarsystemID`, `timeLeft` (a duration in 100 ns units),
  `timestamp` (Windows FILETIME) and `vulnerableTime`. It names no attacker.
- `StructureFuelAlert`: `structureID`, `structureTypeID`, `solarsystemID` and `listOfTypesAndQty`, a list of pairs that
  looks like quantity then type id.
- `StructureServicesOffline`: the same three fields and `listOfServiceModuleIDs`, a list of type ids (seen 2026-11-03).
- `StructureWentLowPower` and `StructureWentHighPower`: only `structureID`, `structureTypeID` and `solarsystemID` (seen
  2026-11-03: low power two minutes after the services went offline, high power 15 minutes after that).
- `TowerAlertMsg`: `aggressorID`, `aggressorCorpID`, `aggressorAllianceID`, `moonID`, `typeID`, `solarSystemID`, and
  `shieldValue`, `armorValue`, `hullValue` as fractions (0 to 1).

### Delivery

- Alerts go to Slack, as in Pekka. This is an exception to the statement in
  [Manufacturing and invention](manufacturing-invention.md#alerts) that Discord, email and other channels are not needed.
- One message is sent for each matching notification and each rule that matches it.
- **One alert per character** (the developer decided): when several watched characters receive the same structure attack, each
  one's rules send their own alert. Copies of an event are not merged.
- The message has the content Pekka gives for POCOs. For the other types it gives the time, the watched character, the
  structure or starbase (type and system, and the moon for a starbase) and what the text holds: the attacker and the remaining
  shield, armor and hull for an attack, the time the reinforcement ends, the fuel listed, or the services that went offline. The links come from the template, so the personal map and wiki hosts that Pekka has
  built in are no longer built in.
- Alerts are not added to the app's alert list (the developer decided).
- **An alert is kept until Slack accepts it** (the developer decided). It is retried with a growing delay, honouring Slack's
  `Retry-After`. An alert counts as handled only when Slack has accepted it. A failing rule does not hold back other rules.
- An alert is marked as **late** in the message when it is sent more than a set time after its notification's time. EveAssist
  has one definition of late for the whole application (the developer decided), a configuration setting that defaults to
  30 minutes, because every alert arrives some minutes after its event through ESI's cache.

### Timing and state

- The poll follows ESI's cache time (`Expires`) and rate limits, as in [ESI access and tokens](esi-access.md#standards).
  Polling every 60 seconds, as Pekka does, would mostly read the cache.
- Measured against the live endpoint on 2026-12-12 (`GET /characters/{character_id}/notifications/`):
  - **Cache time: 10 minutes.** `Expires` was exactly 10 minutes after `Last-Modified`. A new notification can therefore reach
    Slack up to 10 minutes after it happens in game, plus the poll delay. The developer accepted this delay.
  - **Rate limit: 15 requests per 15 minutes** (`x-ratelimit-group: char-notification`, with `x-ratelimit-limit`,
    `x-ratelimit-remaining` and `x-ratelimit-used` on each response). The limit is per character. Calling only after `Expires`
    needs about 1.5 requests per 15 minutes, so a fixed 60-second poll is not used.
  - **No time filter.** The endpoint has no "since" parameter. Each call returns the whole list, and the service filters it by
    notification id and time.
  - **Cap: 500 notifications.** The response held exactly 500, reaching back to 2025-07-18 for one character and 2023-07-09 for
    another. The list is limited by count, not by age.
  - These values come from one response and from the response headers, not from the documentation (the OpenAPI spec states no
    cache time), so the service reads `Expires` and the rate-limit headers from each response and does not hard-code them.
- For each watched character, the newest notification handled is stored (id and time), and for each rule the delivery state of
  each notification is stored, so that an alert is never lost in a restart and is not repeated, except when the app stops
  after Slack has accepted a message and before that is recorded (the developer accepted this). The state is kept in the
  database, not in memory.
- When a rule is first created, history is ignored and only new notifications are alerted on.
- **After downtime, nothing is skipped** (the developer decided). When the service starts again, every notification that ESI
  still returns and that has not yet been handled is alerted on, oldest first, marked as late when they are (see [Delivery](#delivery)). ESI returns at most the newest
  500 notifications of a character, so a downtime during which more than 500 newer notifications arrived cannot be fully
  caught up. The service notices this when the oldest notification in the response is newer than the stored position, and
  says so in the log and in the first alert after the gap.

### Failures

- A failure of Slack, ESI or a token is logged.
- A revoked token marks the character as needing re-authorization, as in [Users, accounts and roles](users.md#eve-characters).
- A rule whose delivery has failed for **2 hours** (for example because its token or channel became invalid) is stopped
  (the developer decided). Its user is shown it as failing, with the last error and the number of alerts waiting. A stopped
  rule makes no further Slack calls. Its waiting alerts are **kept until the rule is fixed**, however long that takes, and are
  then sent, oldest first, marked as late when they are (see [Delivery](#delivery)).
- The failing mark on the user's page is how the user is alerted for now. Email may be added later.

### Names in messages

- Names (characters, corporations, alliances, planets, systems, types) are looked up from public ESI or the SDE, and cached,
  so that one alert does not make a dozen sequential calls. A failed lookup shows the id, and the alert is still sent.
- A structure's name needs the structure scope and in-game access to the structure. When either is missing, or the lookup
  fails, the alert is still sent with what is available (structure type and system).
- Unknown fields in a notification's text do not stop an alert. The alert says what could not be read.

### Cutover from Pekka

- Pekka and EveAssist run side by side for a while, with Pekka's Slack in silent mode (it only logs), so that the alerts can be
  compared before Pekka stops (the developer decided).
- Pekka's stored state is one position per character. EveAssist starts from now, so nothing is migrated.

## Out of scope

- Other channels for alerts (Discord, email) and email about failing rules. Later work may add them.
- Admin pages for attack alerts.
- Reading or showing a notification to anyone except in the Slack alert.

## Open questions

- The layout is decided (2026-12-13): a page for each character with its setup top to bottom, and a page for the account's
  destinations. See [the mockup](../mockups/attack-watch-chosen.html).
- Turning alerts off asks for confirmation, naming what is deleted, as in the mockup.
- Is a limit needed on rules per character and on test messages, before pilots outside the group use it? Suggested: yes.
- Is Discord, whose setup is one pasted address, wanted in the first release or after Pekka is retired?
- Are the records of sent alerts (number, type, time) deleted after 30 days? Suggested: yes.

The sample notifications still missing are listed under [What is watched](#what-is-watched).
