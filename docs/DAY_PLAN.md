# TicketHub: Day Plan (14 days max, self-paced)

Rule: never skip the "Say it aloud" step. It is where interview readiness comes from.
Each day: **Build** (with comments tagged PATTERN/DSA/WHY/TRAP), **Break it** (a test that fails without the fix), **Say it aloud** (I quiz you), **LeetCode** (2 problems).

## Day 1: Foundation (starts tomorrow)

**Goal:** all 6 services start, Postgres + Redis run, Angular shell talks to the gateway.

| # | Task | Concept | Who types |
|---|---|---|---|
| 1 | Raise podman memory, install a compose provider (see README "One-time setup"), start `--profile core`, connect with a DB client | Infra, DB per service | You |
| 2 | Run `mvn verify`, start booking-service, open `/actuator/health` | Boot startup, actuator | You |
| 3 | Add `spring-boot-starter-data-jpa` + Postgres driver + Flyway to **catalog-service**; migration V1 creates `movie`, `theatre`, `screen`, `seat`, `show` | Flyway, schema as code, UUID keys | Together |
| 4 | `Movie` entity + repository + `GET /api/v1/movies` with **keyset pagination** (cursor) | JPA, DTO vs entity, keyset | You, I review |
| 5 | `@ControllerAdvice` returning RFC 7807 `ProblemDetail` | Error handling | Together |
| 6 | `ng new tickethub-ui` (Angular 17), proxy to gateway, `MovieListComponent` with `@for` + `track` | Standalone, new control flow | You |
| 7 | Circular dependency lab (deliberate A<->B beans), then fix 3 ways | Spring internals, 3-level cache | Together |

**Before Day 1:** do the 5 exercises at the end of `ANGULAR_17_CRASH_COURSE.md`.
**LeetCode:** Two Sum, Group Anagrams (hash maps).
**Say it aloud:** HashMap internals (put flow, resize, treeify), why constructor injection surfaces cycles.

## Day 2: Catalog depth + SQL optimisation
Seed 1M `show_seat`-like rows. `EXPLAIN ANALYZE` before/after composite and covering indexes. Redis cache-aside for movies (TTL + jitter, stampede protection with single-flight). Angular: search typeahead (`debounceTime` + `switchMap`), `@defer`. DSA: **Trie** autocomplete.

## Day 3: Booking core (the hard day)
Flyway for `show_seat` partitioned by date, `booking`, `outbox`. Atomic conditional-UPDATE hold (A3). **Break it:** 100 threads on one seat with a naive read-then-write, watch double booking, then fix. Optimistic `@Version` vs pessimistic comparison. Angular seat map. DSA: **adjacent-seat sliding window**, **bitset**.

## Day 4: Payment + idempotency + outbox + Kafka
Idempotency-Key table and concurrent duplicate test. Outbox relay (polling). Kafka producer/consumer with `processed_event`. DLQ. DSA: **LRU cache** (HashMap + DLL), **min-heap top-K**.

## Day 5: Tickets, blobs, real time
PDF + QR to MinIO (deterministic key). Angular BLOB upload with progress, PDF download with `createObjectURL`. SSE for seat updates. Serialization topics (Jackson, `Serializable`, Avro vs JSON).

## Day 6: Resilience + scale
Resilience4j circuit breaker, retry with jitter, bulkhead. Redis token-bucket rate limiter at the gateway. Load test (k6). Nginx with 3 booking replicas. Waiting room idea. DSA: **consistent hashing ring**, **sliding-window rate limiter**.

## Day 7: Security
Keycloak, JWT at the gateway, `@PreAuthorize` + ownership checks (IDOR lab). Theatre owner flow and onboarding state machine.

## Day 8: Layouts + Mongo
Versioned layout documents, publish to Postgres seats, Angular generic seat renderer from x/y/span. Bookmarks (unique index) and `ShowsPublished` notification.

## Day 9: Observability
Micrometer + Prometheus + Grafana, trace IDs across services, structured logs, SLO dashboard (p95/p99).

## Day 10: Testing
JUnit 5, Mockito, Testcontainers (Postgres, Kafka), the concurrency tests as permanent regression tests. Angular: component + HTTP tests, Cypress E2E for the booking happy path.

## Day 11-12: AI phase (A and B from the decision log)
RAG over policy documents with pgvector, a natural-language assistant with tool calling. Guardrails: PII redaction, validate tool calls, circuit breaker with a non-AI fallback.

## Day 13: Enterprise build and release
Dockerfiles (multi-stage, non-root), GitHub Actions (build, test, scan, image), environments, Kubernetes manifests or Helm, config and secrets, blue/green or canary explanation.

## Day 14: AWS E2E + mock interview
One-day deployment (ECR, ECS or EKS, RDS, ElastiCache, MSK-or-self-hosted Kafka), then **tear it all down**. Budget alert set before starting. Then a full mock: HLD "design BookMyShow" (45 min), LLD "parking lot" (45 min), 20 rapid-fire Java/Spring/SQL questions.

---

## Interview readiness checklist (tick as you go)
- [ ] I can do the capacity math for TicketHub on a whiteboard in 5 minutes.
- [ ] I can explain the hold flow and its failure modes without notes.
- [ ] I can explain idempotency, outbox, saga, and effectively-once in my own words.
- [ ] I can explain HashMap, ConcurrentHashMap, `@Transactional`, and the bean lifecycle.
- [ ] I can read an `EXPLAIN ANALYZE` and fix a slow query.
- [ ] I can explain signals vs RxJS and `switchMap` vs `exhaustMap`.
- [ ] I have 2 DSA problems per topic solved: hash map, sliding window, heap, trie, LRU, intervals, graph.
