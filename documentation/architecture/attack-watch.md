# Attack Watch

Status: **proposed**, with the points below marked **agreed** by the developer on 2026-12-13: the `watch` and `secrets`
modules, admin pages for rules in `watch`, a minimal admin area and audit log as part of this work, and the background
repository that reads with no viewer. This is the design for [Attack watch](../requirements/attack-watch.md).

**Changing:** the developer decided on 2026-12-13 that users set up their own rules, that destinations
belong to the account, and that a rule has an intro line and a full or short layout (see the
[requirements](../requirements/attack-watch.md)). The code, and the parts below about admins, the audit log and tokens held
per character, still follow the earlier decisions until the code is changed to match
[the chosen mockup](../mockups/attack-watch-chosen.html).

## Overview

```mermaid
flowchart LR
    timer[Timer, every minute] --> poll[Poll the due characters]
    poll -->|notifications| esi[esi module]
    esi --> ccp[ESI]
    poll -->|one transaction| db[(Postgres<br/>watch tables)]
    send[Send what is queued] --> db
    send --> dest{{Destination sender}}
    dest --> slack[Slack]
    admin[Admin pages<br/>rules] --> db
    user[Character's page<br/>switch and token] --> db
```

Polling and sending are separate. A poll turns new notifications into **queued deliveries** in the database. Sending works
through the queue. A Slack outage therefore never loses or blocks a poll, and a restart loses nothing.

## Module

A new module, `watch`, depending on `identity`, `characters`, `esi`, `sde` and `logging`. It is a thin module (controller,
service, repository, as in [Code structure](code-structure.md#inside-a-module)).

It is not part of the planned `alerts` module, because these alerts do not appear in the app's alert list and share nothing
with it: no SSE, no read state.

## What it needs from other modules

| Module | Addition |
|---|---|
| `esi` | `characterNotifications(characterId)`, returning id, type, sender, time and text. The **type is a string**, not an enum, so that a new CCP type cannot break the whole answer |
| `esi` | Character, corporation and alliance names through `POST /universe/names`. The structure name uses the existing `structure` call |
| `sde` | Planet and moon names from `mapDenormalize`. ESI's spec (compatibility date 2026-11-19) no longer lists the planet and moon routes that Pekka used |
| `characters` | The notification and structure scopes, asked for one character that has the switch on |
| `characters` | A narrow read, without a viewer, of a watched character's name, account, state and granted scopes |
| new `secrets` | The data key and AES-256-GCM, moved out of `characters`, so both modules encrypt the same way |

**Scopes per character.** `Feature` is turned on per account. The switch here is per character, so it is not a `Feature`.
`characters` owns a port, `CharacterScopeSource`, which `watch` implements. Re-authorizing a character
(`/characters/link?character=...`) asks for the account's feature scopes and that character's watch scopes. With the switch on,
the Characters page shows the character as needing them until they are granted. The plain **Link a character** button adds
none, because it names no character. The EVE
developer application must list `esi-characters.read_notifications.v1`.

**Encryption.** Destination secrets use the same data key and algorithm as refresh tokens. The associated data is the
character id, the setting's name and the key id, so a ciphertext does not decrypt in another row or as another setting. The
stored format of refresh tokens does not change.

## Data

All tables cascade from the character row, so removing a character or deleting an account removes them.

| Table | Holds |
|---|---|
| `watch_consent` | Character, when the switch was turned on. Turning it off deletes this row and everything below |
| `watch_destination` | Character, service type (`slack`) |
| `watch_destination_setting` | Destination, name, secret or not, and the value: plain, or ciphertext, nonce and key id |
| `watch_rule` | Character, types, ping, channel, state (active or stopped), `queued_up_to`, `failing_since`, last error |
| `watch_rule_link` | Rule, position, label and URL of a link template |
| `watch_character_state` | Character, next poll time, whether a read is under way (and so may not have been kept) |
| `watch_delivery` | Rule, notification id, type, time, text, state (waiting or sent), attempts, next attempt. Unique on rule and notification id |

The text of a notification is kept only while its delivery waits, and is cleared once Slack accepts it. No page shows it.

## Polling

- A `@Scheduled` method starts a virtual thread, one run at a time, as in
  [Background tasks](code-structure.md#background-tasks). It takes the characters with consent, at least one rule with a
  destination, a usable token and a due poll time.
- The next poll time is the response's `Expires`. A 429 sets it from `Retry-After`.
- In **one transaction**: for each rule, insert a delivery for every matching notification it has not seen, then advance
  `queued_up_to`. A read is marked as under way first. If it was not kept (the transaction failed, or the app stopped), the
  next poll forgets the stored `ETag`, or ESI would answer "unchanged" and the notifications would be skipped.
- A rule that has seen nothing yet takes the notifications newer than itself, so history is not alerted on.
- A character is read only when it has a rule and a saved token.
- Notification ids are compared as increasing with time. In the two responses read on 2026-12-12, 500 notifications each,
  they were.
- **Gap**: when the response holds 500 notifications and the oldest is newer than `queued_up_to`, some were missed. It is
  logged, and the rule's next message says so.
- The text is read with SnakeYAML's `SafeConstructor`, with its alias limit. A text that cannot be read still gives an alert,
  with the type, time and character.

## Sending

- A second task takes waiting deliveries, oldest first for each rule, and stops at a rule's first failure so that order holds.
- One interface per service type, `DestinationSender`: how a message is written (ping, link, escaping) and how it is sent. Only
  `SlackSender` exists. It is the one class outside `esi`, `characters` and the Keycloak admin client that uses an HTTP client.
- A run sends at most 10 alerts per rule, so that a backlog does not run into Slack's rate limit at once.
- Slack is called with `POST https://slack.com/api/chat.postMessage`, the token in the `Authorization` header and the message
  in a JSON body (Pekka puts it in the query string). Slack answers **200 with `"ok": false`** for many failures, so the body
  decides, not the status. A 429 waits for `Retry-After`.
- Failures retry with a growing delay, up to 5 minutes. `failing_since` is set at the first failure and cleared by a success.
  After 2 hours the rule is stopped. An admin's **Start again**, or a new token from the user, resumes it.
- **Late** is one application-wide setting, `eveassist.late-after` (default 30 minutes): a message sent longer than that
  after its notification's time says it is late. Anything else in the app that needs to say "late" uses the same setting.
- **Names are escaped** (`&`, `<`, `>`) before they go into a message. Corporation and structure names are written by players,
  and could otherwise add a `<!channel>` ping or a disguised link.
- Link templates must be `https` with a fixed set of placeholders (character, corporation, alliance, system, system name).
  The app only writes them into messages and never fetches them.

## Message templates

`MessageTemplates` holds the two built-in templates (`App/src/main/resources/watch/templates/`) and, when configured, the
group's two (`eveassist.watch.group-template.*`). The group's are used when the watched character's corporation or alliance
is listed, which `esi` reads from `POST /characters/affiliation` (no token, cached for an hour). A group file that cannot
be read stops the start-up, naming the line.

One template serves all alert types. Lines and parts with nothing to fill them are left out:

| Form | Meaning |
|---|---|
| `{name}` | A placeholder. A line that has placeholders and fills none is left out |
| `[label](https://…)` | A link. Placeholders in the address are URL-encoded. Without a value there, only the label shows, or nothing if the label is fixed text |
| `**text**` | Bold |
| `<<text>>` | Left out when a placeholder in it has no value |

Placeholders: `ping`, `intro`, `title`, `time`, `late`, `watched`, `watchedId`, `watchedCorp`, `watchedCorpId`, `what`,
`structureName`, `place`, `system`, `systemName` (only when the name is known, so use it in addresses), `systemId`,
`attacker`, `attackerId`, `attackerCorp`, `attackerCorpId`, `alliance`, `allianceId`, `noAlliance`, `remaining`, `until`,
`fuel`, `unreadable`, `missed`.

To add a group template, copy a built-in one, add links such as `<< [wiki](https://wiki.example.org/{systemName})>>` after
the system, keep the files outside git and set the `WATCH_GROUP_*` values (see the `template_` environment files).

## Admin area and audit log

`identity` owns the audit log (`admin_audit`, public interface `AuditLog`), which keeps entries for a year and purges older
ones daily. Every change an admin makes to a rule is recorded. `/admin/**` needs the ADMIN role. The admin's view of other
accounts' characters is names and ids only (`characters`' `CharacterNames`).

## Pages

- **Character's page**: the "notification alert" switch, what it means, the Slack token (write only: shown as set or not set,
  with replace) and the scopes it needs.
- **Admin pages**: for an account's characters that have consented, the rules (types, channel, ping, links), their state,
  last error and number waiting. Never the token or a notification.
- **Export and deletion**: `watch` implements `AccountDataSource` for rules without secrets. Deletion is by cascade.
- **Privacy statement**: updated in the same change as the feature.

The layouts are not decided. [The mockup](../mockups/attack-watch.html) has three designs for the user's and the admin's
pages and two for the audit log.

## Work with no signed-in person

Polling and sending read users' rows with no viewer, which
[Work with no signed-in person](code-structure.md#work-with-no-signed-in-person) avoids. As that section proposes for this
case, those reads live in a separate, clearly named class and repository (`WatchBackgroundRepository`), and an ArchUnit rule
allows only the two tasks to use it. Page code keeps the viewer rules.

## Build order

1. `secrets` module, moved from `characters` with no change in behaviour.
2. `esi`: the notifications call, checked against real responses.
3. `watch`: tables, consent switch and token entry.
4. Admin pages for rules, with the audit log.
5. Poll and queue.
6. Slack sending, retry and stop.
7. Run beside Pekka, compare, then shut Pekka down.

Steps 1, 2, 5 and 6 can be tested without the admin pages.

## Open questions

To check while building: the Slack app's needed permission and channel membership.
