# Attack Watch

Status: **proposed**, with the points below marked **agreed** by the developer on 2026-12-13: the `watch` and `secrets`
modules, the background repository that reads with no viewer, users setting up their own rules, destinations that belong to
the account, and messages from templates. This is the design for [Attack watch](../requirements/attack-watch.md). There is
no admin part and no audit log: an earlier decision for both was replaced before anything was released.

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
    user[User's pages<br/>switch, rules, destinations] --> db
```

Polling and sending are separate. A poll turns new notifications into **queued deliveries** in the database. Sending works
through the queue. A Slack outage therefore never loses or blocks a poll, and a restart loses nothing.

## Module

A new module, `watch`, depending on `identity`, `characters`, `esi`, `sde`, `secrets` and `logging`. It is a thin module (controller,
service, repository, as in [Code structure](code-structure.md#inside-a-module)).

It is not part of the planned `alerts` module, because these alerts do not appear in the app's alert list and share nothing
with it: no SSE, no read state.

## What it needs from other modules

| Module | Addition |
|---|---|
| `esi` | `characterNotifications(characterId)`, returning id, type, sender, time and text. The **type is a string**, not an enum, so that a new CCP type cannot break the whole answer |
| `esi` | Character, corporation and alliance names through `POST /universe/names`, and a character's corporation and alliance through `POST /characters/affiliation`. The structure name uses the existing `structure` call |
| `sde` | Planet and moon names from `mapDenormalize`. ESI's spec (compatibility date 2026-11-19) no longer lists the planet and moon routes that Pekka used |
| `characters` | The notification and structure scopes, asked for one character that has the switch on |
| `characters` | A narrow read, without a viewer, of a watched character's name, account, state and granted scopes |
| new `secrets` | The data key and AES-256-GCM, moved out of `characters`, so both modules encrypt the same way |

**Scopes per character.** `Feature` is turned on per account. The switch here is per character, so it is not a `Feature`.
`characters` owns a port, `CharacterScopeSource`, which `watch` implements. Re-authorizing a character
(`/characters/link?character=...`) asks for the account's feature scopes and that character's watch scopes. With the switch on,
the Characters page shows the character as needing them until they are granted. The plain **Link a character** button adds
none, because it names no character. If it links a watched character again, the new token lacks the watch scopes, so
linking says so and offers to re-authorize that character. The EVE
developer application must list `esi-characters.read_notifications.v1`.

**Encryption.** Destination secrets use the same data key and algorithm as refresh tokens. The associated data is the
destination's id, the setting's name and the key id, so a ciphertext does not decrypt in another row or as another setting.
The stored format of refresh tokens does not change.

## Data

A character's tables cascade from its row, and destinations from the account's, so removing a character or deleting an
account removes them.

| Table | Holds |
|---|---|
| `watch_consent` | Character, when the switch was turned on. Turning it off deletes this row and everything of the character's below |
| `watch_destination` | Account, service type (`SLACK`), the user's name for it |
| `watch_destination_setting` | Destination, name, and the value: plain, or ciphertext, nonce and key id |
| `watch_rule` | Character, destination, types, ping, channel, intro line, layout, state (active or stopped), `queued_up_to`, `failing_since`, last error |
| `watch_character_state` | Character, next poll time, whether a read is under way (and so may not have been kept), last read that worked |
| `watch_delivery` | Rule, notification id, type, time, text, state (waiting or sent), attempts, next attempt. Unique on rule and notification id |

A destination that rules use cannot be deleted. The database checks this at the end of the transaction, because deleting an
account reaches its destinations before its rules.

The text of a notification is kept only while its delivery waits, and is cleared once Slack accepts it. No page shows it.

## Polling

- A `@Scheduled` method starts a virtual thread, one run at a time, as in
  [Background tasks](code-structure.md#background-tasks). It takes the characters with consent, at least one rule
  and a due poll time.
- The next poll time is the response's `Expires`. After a read that fails, including a 429, it is 10 minutes later.
- In **one transaction**: for each rule, insert a delivery for every matching notification it has not seen, then advance
  `queued_up_to`. A read is marked as under way first. If it was not kept (the transaction failed, or the app stopped), the
  next poll forgets the stored `ETag`, or ESI would answer "unchanged" and the notifications would be skipped.
- A rule that has seen nothing yet takes the notifications newer than itself, so history is not alerted on.
- A character is read only when it has a rule, and a rule always has a destination with a token.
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
  After 2 hours the rule is stopped. The user's **Start again**, a change to the rule, or a new token for its
  destination resumes it.
- **Late** is one application-wide setting, `eveassist.late-after` (default 30 minutes): a message sent longer than that
  after its notification's time says it is late. Anything else in the app that needs to say "late" uses the same setting.
- **Names are escaped** (`&`, `<`, `>`) before they go into a message. Corporation and structure names are written by players,
  and could otherwise add a `<!channel>` ping or a disguised link.
- A template's links must be `https`. The app only writes them into messages and never fetches them.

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
| `\[` `\]` `\{` `\}` `\<` `\>` `\*` `\\` | The character as plain text, such as the brackets around the links after the system |

Placeholders: `ping`, `intro`, `title`, `time`, `late`, `watched`, `watchedId`, `watchedCorp`, `watchedCorpId`, `what`,
`structureName`, `place`, `planetType` (the part of the type name in parentheses, such as `Barren`), `system`, `systemName` (only when the name is known, so use it in addresses), `systemId`,
`attacker`, `attackerId`, `attackerCorp`, `attackerCorpId`, `alliance`, `allianceId`, `noAlliance`, `remaining`, `until`,
`fuel`, `services` (the services that went offline), `unreadable`, `missed`.

The built-in templates end the subject with `[zKb]`. To add a group template, copy a built-in one and add links inside those
brackets, such as `, [wiki](https://wiki.example.org/{systemName})`, keep the files outside git and set the `WATCH_GROUP_*` values (see the `template_` environment files).

## Pages

As in [the mockup](../mockups/attack-watch-chosen.html):

- **A page for each character** (`/characters/{id}/alerts`): the switch, the EVE permission, and its rules, with their
  state, last error, number waiting and the time of the last read. The EVE sign-in started here returns here. The message
  preview in the rule form is rendered by the server from the same template the alert will use.
- **A destinations page** (`/alerts/destinations`, **Alerts** in the top menu) for the account: add, replace a token
  (write only) and delete.
- **Characters page**: each card says where its alerts stand, through the port `CharacterAlertState`, which `characters`
  owns and `watch` implements.
- **Export and deletion**: `watch` implements `AccountDataSource` for rules and destinations without secrets. Deletion is
  by cascade.
- **Privacy statement**: updated in the same change as the feature.

A rule or destination is only ever reached through the viewer's own characters and account.

## Work with no signed-in person

Polling and sending read users' rows with no viewer, which
[Work with no signed-in person](code-structure.md#work-with-no-signed-in-person) avoids. As that section proposes for this
case, those reads live in a separate, clearly named class and repository (`WatchBackgroundRepository`), and an ArchUnit rule
allows only the two tasks to use it. Page code keeps the viewer rules.

## Build order

1. `secrets` module, moved from `characters` with no change in behaviour.
2. `esi`: the notifications call, checked against real responses.
3. `watch`: tables, switch, destinations and rules.
4. Poll and queue.
5. Slack sending, retry and stop, and the message templates.
6. The pages and the test message. (Steps 1 to 6 are built.)
7. Run beside Pekka, compare, then shut Pekka down.

## Open questions

To check while building: the Slack app's needed permission and channel membership.
