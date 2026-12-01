# Log context (MDC) and correlation

Status: **proposed, a separate work stream, not started.** The developer asked for it to be written down on 2026-11-09
and not built yet. Nothing here changes the code today. The plan below is what to start from, and the open questions
are what to settle first. What it says about the code was checked on 2026-12-01. One choice is made: the ids are
[hand-written](#hand-written-ids-not-micrometer-tracing), without Micrometer Tracing (agreed 2026-12-01).

Covers how every log line gets a correlation id and the other attributes needed to follow one request, one background
run or one ESI call through the logs. The rules about what logs may never contain are in
[Deployment and operations](deployment.md#monitoring), and still apply.

## Why

Today a log line says what happened and in which class, and often not in which request or run. With several requests,
three scheduled loaders (contracts, market history and the order book), the fetchers a request starts (assets,
blueprints and corporation data) and many ESI calls writing at once, that is not enough to answer "what happened to
this request" or "which run logged this warning". The ESI rate limit and server error warnings are an example: they
carry the route and the rate limit group, and nothing that ties them to a run or a request.

## What MDC is, and what goes wrong with it

MDC (mapped diagnostic context) is a per-thread map that the logging framework adds to every line the thread writes.
It is thread-local, so it follows a thread and nothing else. Two things matter for this app:

- Tomcat's request threads are pooled, so a value left behind leaks into the next request unless it is cleared in a
  `finally`. The same holds for the reused threads of `HistoryLoader`'s fixed pool.
- Work that moves to another thread does not take the map with it. That is most of this app's background work (see
  [How the context travels](#how-the-context-travels)). Each hop has to carry the context on purpose.

A key also changes what **existing** log calls write: it appears on every line below the place that sets it, including
lines written to carry no ids. See [Privacy](#privacy).

## The attributes

| Key | Set where | Value | Notes |
|---|---|---|---|
| `requestId` | the first web filter | A generated id for each HTTP request | Also returned in the `X-Request-Id` response header, so a person can quote it. An incoming `X-Request-Id` must not be trusted as things stand: the Caddyfile neither sets nor strips that header, so a visitor's value reaches the app. Either always generate the id, or first have Caddy overwrite the header, and still check it against a strict pattern (letters, digits and hyphens, 8 to 64 characters). Keeping it out of Caddy's access log is covered under [Privacy](#privacy). |
| `accountId` | a filter after authentication | The account's public id (the UUID in `AccountId`) | The id only. Never an email address, a display name, a session id, an IP address or a token, because a person's data is deleted with their account (see [Ownership](data.md#ownership)). |
| `characterId` | code that works for one character | The EVE character id | For fetches and token refreshes, which belong to a character. The ESI warnings leave every id out on purpose, and this key would put one on them when the call is made for a character. See the open question below. |
| `task` and `runId` | the start of a background run | A fixed task name such as `contract-loader`, and a short id for this run | One id ties a run's start line, its batch lines and its stop line together. |
| `esiRoute` and `esiRequestId` | the ESI client | The route key with ids left out, and ESI's `X-Esi-Request-Id` response header | The client does not read that header today. See [ESI's request id](#esis-request-id). |

The keys are constants in one small class (for example `LogContext`), which is the only code that calls `MDC.put`. That
gives one allow-list, a length cap on values, and one place for an ArchUnit rule to check.

### ESI's request id

On 2026-12-01, unauthenticated calls got `x-esi-request-id` on a 200 and a 404 market answer, and not on `/status/` or
on a 401. Neither the ESI developer documentation nor ESI's OpenAPI spec mentioned the header, so it is undocumented
behaviour: log it when it is there, and rely on it for nothing. That CCP can look a call up by this id has not been
confirmed.

## How the context travels

- **Web requests**: a filter sets `requestId` first, before Spring Security, so that even a rejected sign-in is logged
  with an id. The `accountId` is added once the request is authenticated. Both are removed in a `finally`.
- **Background runs**: the code that starts the run sets `task` and `runId` as its first act on the run's own thread
  and clears them in a `finally`. The scheduled loaders start in `ContractLoadSchedule`, `HistorySchedule` and
  `OrderBookSchedule`, each with `Thread.ofVirtual()`.
- **Threads started from a thread that has context**: a helper wraps a task (`LogContext.wrap(...)`, for a `Runnable`
  and a `Callable`) so that it copies the map in and clears it out. The places found on 2026-12-01:

  | Where | Hand-off |
  |---|---|
  | `ContractPrices.refresh` | a virtual thread per contract |
  | `HistoryLoader` | a fixed pool of virtual threads |
  | `HttpEsiClient`, order book pages | a virtual thread per page |
  | `MarketService.currentPrices` | a virtual thread per item, from the calling thread |
  | `AssetFetcher`, `BlueprintFetcher`, `CorporationFetcher` | long-lived executors; the work can outlive the request that queued it |

  A fetch queued by a request can then carry the `requestId` that queued it as well as its own `task` and `runId`.

No event is published or listened to yet, and there are no server-sent event streams. When either arrives, decide how
it carries context: for events, whether an event also carries the `requestId` that caused it (the publication registry
delivers an event again after a crash, with no request behind it, and [Code structure](code-structure.md#events) says
events carry ids and the few values a listener needs); for a stream, whether one id per connection is enough.

## Format

- **Dev**: the plain text pattern, with the correlation values in a fixed place so that a line stays readable, for
  example `[requestId accountId]`.
- **Prod**: structured JSON on the console (Spring Boot has built-in structured logging formats), so that CloudWatch
  Logs Insights can filter and group by `requestId`, `accountId` or `task` without parsing text.

The ids can be built in the text format first. JSON is the part that touches the alarms.

### Alarms

`Infrastructure/prod/alarms.sh` has four metric filters on the app's log group that match text, and one on the proxy's
group, which this work does not touch. Any change of format changes the filters in the same release.

| Filter | Pattern | Under JSON |
|---|---|---|
| errors | `" ERROR "` | Expected to stop matching the app's lines, because JSON has no spaces around the level. Keycloak writes to the same group in plain text, so the new filter must match both. |
| ESI failures | `"WARN" "failed"` | Expected to still match |
| ESI rate limiting | `"ESI rate limited"` | Expected to still match |
| ESI server errors | `"ESI server error"` | Expected to still match |

The "under JSON" column has not been measured. Check each pattern against sample lines with
`aws logs test-metric-filter` before the release.

## Privacy

The privacy statement (`App/src/main/resources/templates/privacy.html`, "Technical logs") limits what the application's
logs may contain. It allows account, character and corporation ids, ids of things such as a structure or a market
analysis, and the identifier the sign-in service has for a person, and rules out tokens and secrets.

- The keys above need no further wording while they hold only those ids, random ids and fixed names, and while
  `esiRoute` leaves ids out.
- When `requestId` or `runId` is built, add to the statement that the logs can contain a random number that ties
  together the lines about one request or one background task, and change its "Last updated" date. The wording is not
  there yet because nothing writes such a number.
- Logging every request in the app, or exporting logs or traces to another service, needs the statement reviewed first.

> **Caution: do not add `requestId` to Caddy's access log without deciding it as a privacy change.** That log holds
> visitors' addresses. A shared id would let anyone with both logs join an address to the account id on the app's lines.
> The statement lists the fields of the web server's log and says it is used "only to notice and stop attacks on the
> site, never to follow what you do". Both would need review, and the statement changes before the log does (see the
> comment at the top of `Infrastructure/prod/Caddyfile`). The two logs also have different retention, 14 and 30 days.

## Hand-written ids, not Micrometer Tracing

Status: **agreed**. The developer decided on 2026-12-01 to write the ids by hand and not to adopt Micrometer Tracing.

The alternative: Spring Boot can fill `traceId` and `spanId` into the MDC itself when Micrometer Tracing is set up, and
it has a property for placing them in the log pattern. That would replace the home-made `requestId` with the standard
`traceId`.

Why not now:

- Most thread hops here are raw threads and executors. These are not expected to carry a trace without wrapping, so
  tracing would save little of that work.
- `task` and `runId` are hand-written either way.
- Tracing adds dependencies and a tracer with no exporter, which is more than the app needs today.
- The app's HTTP clients are built from Spring Boot's builder, so trace headers are expected to go out to ESI, EVE SSO
  and Keycloak unless that is turned off.

The two claims about what is "expected" have not been tried in this app. Try them first if the decision is looked at
again. Adding tracing later should not undo this work: the keys in the table above stay as they are next to `traceId`,
and the places that call `LogContext.wrap` show where context has to travel.

### When to look again

The reason to adopt Micrometer Tracing is wanting to **export traces**: to see where the time went across several steps
or processes, which lines with a shared id show only with much manual work. Without export it gives little beyond ids in
the logs. No need for that was known on 2026-12-01. These would point to it:

| Trigger | What it would look like in EveAssist |
|---|---|
| A request crosses several of the app's own services | The market loaders or fetchers become a separate worker, reached by a queue or HTTP |
| Slowness that cannot be located | A page takes seconds, and the logs cannot say how that split between the database, ESI, waiting for a permit and the app's own code |
| Fan-out where the slowest branch matters | An order book load or a corporation fetch is slow now and then, and which calls overlapped or queued has to be seen |
| Timing lines keep being added | Each investigation needs a new "took N ms" line, a deploy and a wait for it to happen again |
| Work waits between steps in different processes | A queued fetch starts long after its request, and that gap has to be measured |
| Another system's tracing meets the app's | A later REST API has callers or a gateway that send `traceparent` and expect it to be continued |

These do not justify it on their own:

- Tying lines to a run or a request, which `runId` and `requestId` do.
- Running more than one app instance. Each request still runs in one process, so ids in a shared log group are enough,
  with an instance id added to the lines.
- Watching rates, queue lengths or typical durations, which are metrics.
- Counting errors or rate limits, which the log alarms do.

A practical test: when an investigation stalls, ask whether a timeline of nested calls would have answered it, and note
it here if so. Two or three such cases in a few months are a reasonable reason to look again. If what was missing was an
id or a field, add it to the logs instead.

Exporting traces also brings these:

- Somewhere to send them, such as AWS X-Ray or a collector, with its cost and its memory use on the instance.
- Sampling. Spring Boot's documentation gives 10% as the default (read in the 4.2.0 reference), so the slow request
  that matters may not be kept.
- Spans for the parts of interest. Waiting for a permit or database work may need instrumentation of its own.
- Context across the thread hand-offs, or the timeline breaks at each one.
- A privacy review (see [Privacy](#privacy)). Span data can include full URLs, and ESI URLs contain character ids,
  which is why the `http.client.requests` metric is switched off.

## Tests

- A web test checks that a response carries `X-Request-Id`, that an incoming value is handled as decided above, and
  that the context is gone after the request.
- A test checks that the MDC is empty after a background run, including when it ends with an exception.
- A test checks that a task wrapped for a new thread logs with the original context.
- An ArchUnit rule allows `MDC.put` only in `LogContext`.
- No test asserts on the exact JSON, only on the keys.

## Not in this work stream

Metrics, distributed tracing exporters, log retention and shipping (CloudWatch stays as it is), and anything that adds
personal data to the logs.

## Open questions

- Should `characterId` be set around ESI calls, which puts an id on warnings that leave ids out today? `task` and
  `runId` tie those warnings to their run without it.
- Should the `requestId` be shown to the person on an error page so that they can quote it? The app has no error page
  of its own today.
- ESI failures that are not logged. An asset or blueprint fetch that ESI answers with a failure is stored without a log
  line, and some warnings that report a failure do not say "failed", so the ESI failures alarm does not count them. Is
  that part of this work or a change of its own?
- Which prod fields go into the CloudWatch metric filters after the move to JSON, and who updates the alarms.
