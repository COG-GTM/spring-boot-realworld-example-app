# Service Level Objectives: RealWorld (Conduit) API

Status: **draft for review**. Targets are a starting proposal, calibrated against a local baseline (below). Revisit them after 28 days of real traffic.

## 1. Scope

The service is a single Spring Boot 2.6 process that serves:

- **REST API** (Spring MVC controllers in `io.spring.api`), authenticated with `Authorization: Token <jwt>`.
- **GraphQL API** at `POST /graphql` (Netflix DGS 4.9, schema in `src/main/resources/schema/schema.graphqls`). `/graphql` is `permitAll` in `WebSecurityConfig`; auth is enforced per field via `SecurityUtil`.
- **Persistence**: SQLite file (`dev.db`) through MyBatis. SQLite allows one writer at a time, which is why writes get their own SLO.

Out of scope: `/graphiql` (developer UI), `OPTIONS` preflight, and the static image URL (`image.default`, an external host).

## 2. Endpoint groups

Endpoints are grouped by what the user is doing and by cost profile. Each group has one availability SLO and one latency SLO.

| Group | REST endpoints | GraphQL operations |
|---|---|---|
| **Browse** (list/feed reads) | `GET /articles` (filters `tag`, `author`, `favorited`, `offset`/`limit`), `GET /articles/feed` | `query articles`, `query feed`, `Profile.articles`, `Profile.favorites`, `Profile.feed` |
| **Read** (single-resource reads) | `GET /articles/{slug}`, `GET /articles/{slug}/comments`, `GET /tags`, `GET /profiles/{username}`, `GET /user` | `query article`, `query profile`, `query me`, `query tags`, `Article.comments` |
| **Auth** | `POST /users`, `POST /users/login` | `mutation createUser`, `mutation login` |
| **Write** | `POST /articles`, `PUT/DELETE /articles/{slug}`, `POST/DELETE /articles/{slug}/favorite`, `POST /articles/{slug}/comments`, `DELETE /articles/{slug}/comments/{id}`, `POST/DELETE /profiles/{username}/follow`, `PUT /user` | `mutation updateUser`, `followUser`, `unfollowUser`, `createArticle`, `updateArticle`, `favoriteArticle`, `unfavoriteArticle`, `deleteArticle`, `addComment`, `deleteComment` |

A GraphQL request is assigned to the most expensive group among the fields it selects, root or nested: Write > Auth > Browse > Read. For example, `profile(username) { profile { feed { ... } } }` counts as Browse because it selects `Profile.feed`, and `article(slug) { comments { ... } }` counts as Read.

## 3. SLIs

All SLIs are request-based, measured server-side at the application (or at the load balancer in front of it, if one exists), over a **rolling 28-day window**.

### Availability

`availability = good requests / valid requests`

- **REST**: valid = every request to a group endpoint. Good = HTTP status `< 500`. 4xx responses (401 missing/invalid token, 403 not owner, 404 unknown slug, 422 validation or bad credentials) are client errors and count as good.
- **GraphQL**: DGS returns HTTP 200 even when a resolver fails, so the status code is not enough. Good = HTTP status `< 500` **and** no entry in `errors[]` whose `extensions.errorType` is `INTERNAL` or `UNAVAILABLE`. Errors typed `UNAUTHENTICATED`, `BAD_REQUEST`, `NOT_FOUND`, `PERMISSION_DENIED` are client errors and count as good.
  - Gap today: client errors are mis-typed as `INTERNAL` (see §7), so this SLI over-counts failures until that is fixed.

### Latency

`latency = requests served faster than the threshold / valid requests`, using server-side duration (request received to response written). A request counts toward the numerator only if it is also good for availability, so failed requests count against latency too. Each group has two thresholds: a typical one (95% of requests) and a tail one (99%).

## 4. Proposed targets

| Group | Availability SLO (28d) | Error budget (28d) | Latency SLO | Local baseline (p95 / p99) |
|---|---|---|---|---|
| **Browse** | 99.9% | 0.1% of requests (≈40 min of full outage) | 95% < 200 ms, 99% < 500 ms | 55 ms / 90 ms |
| **Read** | 99.9% | 0.1% (≈40 min) | 95% < 100 ms, 99% < 300 ms | 18 ms / 38 ms |
| **Auth** | 99.9% | 0.1% (≈40 min) | 95% < 400 ms, 99% < 800 ms | 238 ms / 268 ms |
| **Write** | 99.5% | 0.5% (≈3 h 22 min) | 95% < 300 ms, 99% < 1000 ms | 41 ms / 69 ms; **99.17% available** under load |
| GraphQL (all ops, roll-up) | 99.9% | 0.1% (≈40 min) | 95% < 300 ms, 99% < 1000 ms | 65 ms / 104 ms (queries), 48 ms / 89 ms (mutations) |

Notes on the numbers:

- Error budget minutes assume uniform traffic: 28 d = 40,320 min, so 0.1% = 40.3 min and 0.5% = 201.6 min. The budget is spent in requests, not minutes.
- Latency budget: 5% of requests may exceed the 95% threshold and 1% may exceed the 99% threshold in the window.
- Thresholds are set at roughly 3-4x the local p95/p99 to leave room for real networks, bigger datasets and slower hosts, while still catching regressions such as an N+1 query or a missing index.
- **Auth** is slower by design: BCrypt (`BCryptPasswordEncoder`, default strength 10) dominates the request. Do not lower that threshold by weakening the hash.
- **Write** is 99.5%, not 99.9%, because SQLite allows one writer at a time. Even 99.5% is **not met today** under concurrent writes (§7). Raise it to 99.9% once writes stop failing with `SQLITE_BUSY`.
- The GraphQL roll-up gives a single number for the `/graphql` URI. Each GraphQL operation also counts toward its group above.

### Baseline used for calibration

Local run of `docs/slo/baseline-load.js` (k6): 10 VUs for 60 s, ~405 req/s, seeded with 20 users, 200 articles and 400 comments, against `./gradlew bootRun` (JDK 11, SQLite file DB, default `application.properties` including DEBUG SQL logging) on a single dev VM. 26,513 requests in total. The percentiles below include the 17 failed writes; the script now marks 5xx responses as unexpected, so later runs can filter on `expected_response:true` to match the latency SLI.

| Group | Requests | p50 | p90 | p95 | p99 | max | 5xx |
|---|---|---|---|---|---|---|---|
| Browse (`rest_read_list` + `rest_read_feed`) | 10,306 | 16-25 ms | 33-46 ms | 43-55 ms | 74-90 ms | 253 ms | 0 |
| Read (`rest_read_item`) | 8,552 | 4 ms | 13 ms | 18 ms | 38 ms | 217 ms | 0 |
| Auth (`rest_auth`) | 792 | 162 ms | 226 ms | 238 ms | 268 ms | 502 ms | 0 |
| Write (`rest_write`) | 2,037 | 15 ms | 31 ms | 41 ms | 69 ms | 274 ms | **17** (`SQLITE_BUSY`) |
| GraphQL queries | 3,331 | 23 ms | 52 ms | 65 ms | 104 ms | 433 ms | 0 |
| GraphQL mutations | 775 | 17 ms | 36 ms | 48 ms | 89 ms | 158 ms | 0 |

The GraphQL 5xx column only covers HTTP failures. The script's server-error check (any `INTERNAL` or `UNAVAILABLE` entry in `errors[]`) is the GraphQL availability SLI; a 15-second re-run with the current script saw no such errors, so GraphQL availability was 100%.

This is a single-host lab number, not production evidence. Replace it with 28 days of real data before the targets are committed.

## 5. How to measure each SLI with what the app exposes today

What the app exposes today:

- **No metrics endpoint.** `spring-boot-starter-actuator` and Micrometer are not dependencies. `/actuator/health` returns 401 (it falls through to `anyRequest().authenticated()`).
- **No HTTP access log.** Tomcat access logging is off, so there is no per-request status or duration record.
- **Application logs only**: one `ERROR ... Servlet.service() for servlet [dispatcherServlet] ... threw exception` line per unhandled REST 5xx, DGS `Exception while executing data fetcher` stack traces for GraphQL resolver failures, and MyBatis SQL at DEBUG (about 50 MB of log per minute at 400 req/s).

So, today:

| SLI | Can be measured today? | How |
|---|---|---|
| REST availability | Partly | Synthetic probes (below) measure it end to end. Counting `dispatcherServlet ... threw exception` log lines gives the number of 5xx (bad events) but not the total requests, so no ratio without a proxy or LB log. |
| REST latency | Synthetic only | Probe response times. Nothing server-side records duration. |
| GraphQL availability | Synthetic only | Probes that check `errors[]` in the body. The logs show resolver failures but not the request total. |
| GraphQL latency | Synthetic only | Probe response times. |

**Synthetic probing (available now).** Run a low-rate probe (for example k6 or a blackbox exporter, 1 request per group every 30 s) from outside the host against one representative call per group:

- Browse: `GET /articles?limit=20`
- Read: `GET /tags` and `GET /articles/{known-slug}`
- Auth: `POST /users/login` with a dedicated probe account
- Write: `POST /articles/{probe-slug}/favorite` followed by `DELETE` (idempotent pair) with the probe account's token
- GraphQL: `{ articles(first: 20) { edges { node { slug } } } }`, checking `errors` is absent

Probe SLI = successful probes / total probes and probe duration under threshold. This measures availability as a user sees it, but it is a sample, not every request.

## 6. Instrumentation needed for request-based SLIs (recommended follow-up)

These are small, additive changes. They are not part of this PR.

1. **HTTP metrics.** Add `spring-boot-starter-actuator` and `micrometer-registry-prometheus`. Spring MVC then records `http_server_requests_seconds{method, uri, status, outcome}` with `uri` as the route template (`/articles/{slug}`), which maps directly onto the groups in §2. Requests that Spring Security rejects with 401 before reaching a controller (for example `GET /articles/feed` or `PUT /user` without a token) have no route template and are tagged `uri="UNKNOWN"`, so route filters leave them out. They are client errors (good), so leaving them out only makes the SLI slightly stricter.
   ```properties
   management.endpoints.web.exposure.include=health,prometheus
   management.metrics.distribution.slo.http.server.requests=100ms,200ms,300ms,400ms,500ms,800ms,1s
   ```
   Do not expose `/actuator/prometheus` publicly: route data, error rates and latency are useful to an attacker. Either serve it on a separate management port (`management.server.port`) that is bound to an internal interface (`management.server.address`) or firewalled to the Prometheus host, or keep it on the main port behind authentication (for example HTTP Basic for a scrape user in `WebSecurityConfig`). Only the health endpoints (`/actuator/health` and `/actuator/health/**`, so the liveness and readiness probes in (3) are not rejected with 401) should be `permitAll`.
2. **GraphQL metrics.** Every `/graphql` call shows up as a single `uri="/graphql"` in `http_server_requests`, with status 200 even when a resolver fails, so the HTTP metric only gives the roll-up latency. The DGS Micrometer module (`graphql-dgs-spring-boot-micrometer`) does not fit the SLIs either: its `gql.query` timer marks any error as a failure (including bad credentials), stops before the response is serialized, and `gql.error` counts errors rather than failed requests. Instead, add one per-request metric:
   - A DGS `Instrumentation` that, per request, walks the selection set and applies the group rule above (a nested field such as `Profile.feed` moves a request from Read to Browse, so the operation name is not enough), checks the result's `errors[]` for `INTERNAL` or `UNAVAILABLE`, and stores `slo_group` and `outcome` (good or bad) as request attributes.
   - A servlet filter on `/graphql` that times the whole request (received to response written) and records `graphql_slo_requests_seconds{slo_group, outcome}` as a histogram with the same SLO buckets. HTTP 5xx is recorded as bad. Requests that fail before DGS assigns a group (unparseable body, a filter error) get `slo_group="unknown"`: they count in the GraphQL roll-up but in no endpoint group.
3. **Liveness and readiness.** Enable the probe groups (`management.endpoint.health.probes.enabled=true`). Point process restarts at `/actuator/health/liveness`, which ignores the database, and load balancers and uptime checks at `/actuator/health/readiness` with the DB health indicator added (`management.endpoint.health.group.readiness.include=readinessState,db`). A database outage then takes the instance out of rotation instead of restarting a healthy JVM.

Example queries once (1) is in place (Prometheus, Browse group). Always filter on `method` too, because `POST /articles` (Write) shares the `/articles` URI with `GET /articles` (Browse). `or vector(0)` makes a full outage (only 5xx series) read as 0 instead of no data:

```promql
# Availability over 28 days
(sum(rate(http_server_requests_seconds_count{method="GET", uri=~"/articles|/articles/feed", outcome!="SERVER_ERROR"}[28d])) or vector(0))
/
sum(rate(http_server_requests_seconds_count{method="GET", uri=~"/articles|/articles/feed"}[28d]))

# Latency: share of all requests that are good and under 200 ms
(sum(rate(http_server_requests_seconds_bucket{method="GET", uri=~"/articles|/articles/feed", outcome!="SERVER_ERROR", le="0.2"}[28d])) or vector(0))
/
sum(rate(http_server_requests_seconds_count{method="GET", uri=~"/articles|/articles/feed"}[28d]))
```

Alert on error-budget burn rate, not on single errors. Use multi-window alerts: page at 14.4x burn over 1 h (and 5 min), open a ticket at 6x over 6 h (and 30 min).

## 7. Risks found while drafting (they affect whether the targets are reachable)

1. **Concurrent writes fail with `SQLITE_BUSY`.** In the baseline, 17 of 2,037 REST writes (0.83%) returned 500 with `[SQLITE_BUSY] The database file is locked`. That alone breaks the 99.5% Write SLO. Possible fixes: set a SQLite `busy_timeout` and WAL journal mode on the datasource, serialize writes through a pool of size 1, or move to a server database (Postgres or MySQL) for production.
2. **No effective query timeout.** `mybatis.configuration.default-statement-timeout=3000` is in **seconds**, and the pinned SQLite driver (`sqlite-jdbc` 3.36.0.3) implements `setQueryTimeout` by setting the connection's lock wait (`busy_timeout`) to that value (about 50 minutes). It never cancels a slow query, so lowering it alone cannot protect a latency SLO. Set the lock wait deliberately (for example 3-5 s) and bound slow requests at the request level (an async request timeout, or a server database with real statement timeouts).
3. **GraphQL client errors are typed `INTERNAL`.** `{ me { username } }` without a token, and `article(slug: "missing")`, both return HTTP 200 with `extensions.errorType: "INTERNAL"`. `GraphQLCustomizeExceptionHandler` only maps `InvalidAuthenticationException` and `ConstraintViolationException`. `ResourceNotFoundException`, `NoAuthorizationException`, `DgsInvalidInputArgumentException` (missing `Authorization` header) and `io.spring.graphql.exception.AuthenticationException` (unauthenticated article, comment and follow mutations) should map to `NOT_FOUND`, `PERMISSION_DENIED`, `UNAUTHENTICATED` and `UNAUTHENTICATED`. Otherwise the GraphQL availability SLI counts user mistakes as outages.
4. **DEBUG SQL logging in the default profile.** `logging.level.io.spring.infrastructure.mybatis.*=DEBUG` writes about 50 MB per minute at 400 req/s. That adds latency and disk-full risk. Drop to INFO outside development.
5. **Single process, file database.** Every group shares one JVM and one SQLite file, so an outage burns all budgets at once. Per-group SLOs still help: they show which user journey suffers first.

## 8. Error budget policy (proposal)

- **Budget remaining > 50%**: normal feature work.
- **Budget remaining 0-50%**: changes that touch the affected group need a rollback plan, and reliability fixes from §7 take priority.
- **Budget exhausted**: freeze feature changes for the affected group until the 28-day SLI is back above target, except reliability fixes and security patches.
- Review targets quarterly, or after any incident that consumed more than 25% of a budget.

## 9. Open questions

- Where does the app run in production, and is there a load balancer or ingress whose access logs could provide request-based SLIs before the app is instrumented?
- Is SQLite the production database? If not, recalibrate the Write targets on the real database.
- Are there client-side latency expectations (for example a frontend time-to-first-render budget) that should tighten the Browse thresholds?
