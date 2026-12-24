# Log context (MDC) and correlation

Status: **the first slice is built** (2026-12-01): `task` and `runId` on the lines of background work. The rest is
**proposed**. The developer asked for the work to be written down on 2026-11-09, as a work stream of its own. What this
document says about the code was checked on 2026-12-01. One choice is agreed for the whole of it: the ids are
[hand-written](#hand-written-ids-not-micrometer-tracing), without Micrometer Tracing (2026-12-01).

Covers how every log line gets a correlation id and the other attributes needed to follow one request, one background
run or one ESI call through the logs. The rules about what logs may never contain are in
[Deployment and operations](deployment.md#monitoring), and still apply.

## Why

A log line says what happened and in which class, and often not for whom or in which request. With several requests,
three scheduled loaders (contracts, market history and the order book), the fetchers a request starts (assets,
blueprints and corporation data) and many ESI calls writing at once, that is not enough to answer "what happened to
this request" or "which run logged this warning". The first slice answers the second question.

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

`task` and `runId` are built. The others are not.

| Key | Set where | Value | Notes |
|---|---|---|---|
| `requestId` | the first web filter | A generated id for each HTTP request | Also returned in the `X-Request-Id` response header, so a person can quote it. An incoming `X-Request-Id` must not be trusted as things stand: the Caddyfile neither sets nor strips that header, so a visitor's value reaches the app. Either always generate the id, or first have Caddy overwrite the header, and still check it against a strict pattern (letters, digits and hyphens, 8 to 64 characters). Keeping it out of Caddy's access log is covered under [Privacy](#privacy). |
| `accountId` | a filter after authentication | The account's public id (the UUID in `AccountId`) | The id only. Never an email address, a display name, a session id, an IP address or a token, because a person's data is deleted with their account (see [Ownership](data.md#ownership)). |
| `characterId` | code that works for one character | The EVE character id | For fetches and token refreshes, which belong to a character. The ESI warnings leave every id out on purpose, and this key would put one on them when the call is made for a character. See the open question below. |
| `task` and `runId` | the start of a background run | A task name from `LogContext.Task`, and 8 random hexadecimal characters | One id ties a run's start line, its batch lines, its stop line and the ESI warnings of its calls together. |
| `esiRoute` and `esiRequestId` | the ESI client | The route key with ids left out, and ESI's `X-Esi-Request-Id` response header | The client does not read that header today. See [ESI's request id](#esis-request-id). |

The keys are written by one small class, `LogContext` in the `logging` module, and an ArchUnit rule keeps every other
class away from the MDC. Task names are an enum, so that the values are listed there too. A length cap comes with the
first value that arrives from outside the app.

### ESI's request id

On 2026-12-01, unauthenticated calls got `x-esi-request-id` on a 200 and a 404 market answer, and not on `/status/` or
on a 401. Neither the ESI developer documentation nor ESI's OpenAPI spec mentioned the header, so it is undocumented
behaviour: log it when it is there, and rely on it for nothing. That CCP can look a call up by this id has not been
confirmed.

## How the context travels

**Background runs** (built). A run starts with `LogContext.startRun(task)`, closed when the run ends, which brings back
what the thread had before. So a run started inside another, such as the corporation read inside a blueprint fetch,
stays under the outer run's id.

| `task` | A run is | Started in |
|---|---|---|
| `contract-loader` | one `loadAll`, also one that finds a run going and skips | `ContractLoader` |
| `market-history` | one `loadDue` | `HistoryLoader` |
| `order-book` | one `load` | `OrderBookLoader` |
| `asset-fetch` | one character's queued fetch | `AssetFetcher` |
| `blueprint-fetch` | one character's queued fetch, or one account's corporations | `BlueprintFetcher` |
| `corporation-fetch` | one account's queued read | `CorporationFetcher` |

Each queued job has an id of its own (the developer, 2026-12-01), so one press of Refresh starts several runs.

**Threads started from a run** (built). `LogContext.wrap(...)`, for a `Runnable` and a `Callable`, copies the caller's
context to the thread that runs the work and then gives that thread back what it had, which matters for the reused
threads of `HistoryLoader`'s pool. It is used in `ContractPrices.refresh`, `HistoryLoader` and `HttpEsiClient`'s order
book pages. A new hand-off has to use it too, and nothing checks that it does.

**Web requests** (proposed). A filter sets `requestId` first, before Spring Security, so that even a rejected sign-in is
logged with an id. The `accountId` is added once the request is authenticated. Both are removed in a `finally`. A fetch
queued by a request can then carry the `requestId` that queued it beside its own `task` and `runId`.
`MarketService.currentPrices` starts a thread per item from the calling thread and needs `wrap` at that point.

**Not covered.** The lines the shutdown thread writes about a loader have no run id.

No event is published or listened to yet, and there are no server-sent event streams. When either arrives, decide how
it carries context: for events, whether an event also carries the `requestId` that caused it (the publication registry
delivers an event again after a crash, with no request behind it, and [Code structure](code-structure.md#events) says
events carry ids and the few values a listener needs); for a stream, whether one id per connection is enough.

## Format

- **Text** (built, all profiles): `logging.pattern.correlation` in `application.yaml` puts `[task runId]` before the
  logger's name, and nothing on a line outside a run. The level keeps its place, so the alarms match as before. For
  example: `... WARN ... [market-history 3f9a1c2e] c.e.esi.internal.EsiLimiter : ESI rate limited 429 for ...`
- **Prod, later** (proposed): structured JSON on the console (Spring Boot has built-in structured logging formats), so
  that CloudWatch Logs Insights can filter and group by `requestId`, `accountId` or `task` without parsing text.

JSON is the part that touches the alarms.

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

## ESI failure warnings

Built 2026-12-01. ESI's client returns a failure as a value (`EsiResult`), so nothing is logged unless the caller does.
Each caller that gives up on a fetch writes one `WARN` with the words of `EsiResult.failureLine`, which the "ESI
failures" alarm counts by "failed". A new caller of the ESI client has to do the same, and nothing checks that it does.

| Fetch | One line for |
|---|---|
| Character assets and blueprints, container names, a corporation's name or hangar names | each failed fetch |
| Corporation assets and blueprints | a corporation that no Director could read (the developer, 2026-12-01) |
| Structure names, a character's corporation or roles | each time the asking stops on a failure |
| Order book | a load that brought nothing, unless the application was stopping |
| Market history, public contracts, Jita prices | a run or a request with any failure, with the first problem. The Refresh button on the blueprint copies page is such a request |
| Adjusted prices | each failed refresh |

The problem in a line is what ESI's client says went wrong, which can include a path with character or corporation ids.

## Privacy

The privacy statement (`App/src/main/resources/templates/privacy.html`, "Technical logs") limits what the application's
logs may contain. It allows account, character and corporation ids, ids of things such as a structure or a market
analysis, the identifier the sign-in service has for a person, and the names of a user's characters (added 2026-12-18 for
the market order poller's lines), and rules out tokens and secrets.

- The keys above need no further wording while they hold only those ids, random ids and fixed names, and while
  `esiRoute` leaves ids out.
- The statement says that the logs can contain a random number that ties together the lines about one background task
  (`runId`). When `requestId` is built, widen that to "one request or one background task" and change the "Last updated"
  date.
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

Built:

- `LogContextTest`: the context is gone after a run, also a failed one; a nested run gives the outer one back; wrapped
  work carries the caller's context and leaves a reused thread clean.
- A test for each run's start, and one for each hand-off, on the lines or the ESI calls it covers.
- `ContractLoaderIT` checks what the console shows, inside a run and outside one.
- An ArchUnit rule allows only `LogContext` to use the MDC.

Still to come:

- A web test checks that a response carries `X-Request-Id`, that an incoming value is handled as decided above, and
  that the context is gone after the request.
- With JSON, no test asserts on the exact output, only on the keys.

## Not in this work stream

Metrics, distributed tracing exporters, log retention and shipping (CloudWatch stays as it is), and anything that adds
personal data to the logs.

## Open questions

- Should `characterId` be set around ESI calls, which puts an id on warnings that leave ids out today? `task` and
  `runId` tie those warnings to their run without it.
- Should the `requestId` be shown to the person on an error page so that they can quote it? The app has no error page
  of its own today.
- Which prod fields go into the CloudWatch metric filters after the move to JSON, and who updates the alarms.
