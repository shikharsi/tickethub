# TicketHub: Decision Log

Living document. Each time a decision changes, update the row and add a line to the Change history at the bottom.
Status: AGREED = both sides confirmed. PROPOSED = suggested, waiting for you. OPEN = not yet discussed.

Last updated: Session 3 (HLD part 1 reviewed, My Orders and Bookmarks added)

---

## 1. Goals and ground rules
| # | Decision | Status |
|---|---|---|
| G1 | Goal: product-company interviews (HLD, LLD, DSA, Java 17, Spring Boot 3, Angular 17, SQL) | AGREED |
| G2 | Order: HLD + LLD discussion, then local code, then enterprise-style build/release, then AWS E2E check | AGREED |
| G3 | Max 14 days, self-paced. Every session starts with a recap from this file | AGREED |
| G4 | Every code file carries comments: `PATTERN:`, `DSA:`, `WHY:` tags saying what is used where | AGREED |
| G5 | Free tools first. Paid AWS only for a one-day E2E check, with a budget alert set first | AGREED |
| G6 | Maven, Java 17, Spring Boot 3, Angular 17 (standalone), Podman for local infra | AGREED |

## 2. Scale assumptions (to be challenged and varied later)
| Item | Value |
|---|---|
| MAU / DAU | 10M / 1M |
| Bookings per day | 200K (about 2.3/s average) |
| Holds per day | 800K (25% hold-to-booking conversion) |
| Read calls per user per day | 20, so 20M reads/day, about 230/s average, about 5K/s peak |
| Peak hold QPS | about 450-500/s (50x release spike) |
| Peak confirmed booking QPS | about 115/s |
| Read:write | about 20:1 by API call, about 100:1 including seat-map refreshes |
| Biggest table | `show_seat`, about 8M rows/day, about 290 GB/year, partitioned by show date |
| NFRs | No double booking (strong consistency). Browse 99.99%, booking 99.9%. Seat map p99 < 200 ms, hold p99 < 300 ms |

## 3. Architecture decisions
| # | Decision | Why | Status |
|---|---|---|---|
| A1 | Services: Gateway, Catalog (with theatre management), Booking (with My Orders read model), Payment, Ticket+Notification, User/Profile (with Bookmarks). Keycloak for identity. AI service in phase 2 | Depth over service count | PROPOSED (service list not explicitly confirmed) |
| A2 | Booking = CP (reject writes if primary is down). Catalog = AP (serve stale from cache/replica) | Inventory must be correct. Browsing must stay up | AGREED |
| A3 | Seat hold = atomic conditional `UPDATE ... WHERE status='AVAILABLE' OR (HELD AND held_until < now())`. Redis pre-check in front, unique constraint behind | One statement, all-or-nothing, no lock held across network calls | AGREED |
| A4 | DB is the source of truth for holds (`held_until`, DB clock). Redis is a cache and accelerator only | Redis can lose keys or fail over | AGREED |
| A5 | Payment idempotency: client key per user intent, unique constraint on the key plus request hash, store the response, pass the key to the provider, PENDING plus reconciliation on timeout | Concurrent duplicates and unknown outcomes | AGREED |
| A6 | Outbox: booking row and outbox row in one DB transaction, relay publishes to Kafka (at-least-once), consumers are idempotent | Avoids the dual-write problem | AGREED |
| A7 | `@Transactional(rollbackFor = Exception.class)` where checked exceptions matter. Never publish to Kafka inside the transaction | Default rolls back on unchecked only | AGREED |
| A8 | `show_seat` partitioned by show date (range). Hot partitions are today +7 days | Cheap retention (DROP PARTITION), pruning, small hot set | AGREED |
| A9 | Seat availability in Redis as a bitset (1 bit per seat), a 1-2 s snapshot cache, deltas pushed over SSE | About 25 bytes per show, no CDN for volatile data | PROPOSED |
| A10 | If Redis is down: circuit breaker, local Caffeine cache, single-flight request coalescing, load shedding, serve stale for the catalog. Hold writes still go to the DB guard | A cache failure must not take down the DB | PROPOSED |
| A11 | Eureka + Config Server used locally for learning. K8s DNS and ConfigMaps/Secrets replace them in production | Product-company expectation | AGREED |
| A12 | Seats in PAYMENT_PENDING are never released by the sweeper. Starting payment extends the hold. Confirmation is a conditional update (`WHERE booking_id=:b AND status='HELD'`). If the seats are no longer ours, auto-refund | A late payment must never confirm seats someone else owns | PROPOSED |
| A13 | Consumers give effectively-once behaviour: at-least-once delivery plus a `processed_event(event_id UNIQUE)` row written in the same DB transaction as the side effect. Deterministic object keys (`ticket-{bookingId}.pdf`) for blob writes. Provider idempotency keys for email/SMS. Redis is not used as the dedupe store | Exactly-once delivery is not achievable end to end | PROPOSED |
| A14 | Keyset pagination for My Orders: `WHERE user_id=:u AND (created_at,id) < (:c,:i) ORDER BY created_at DESC, id DESC LIMIT 20`, index `(user_id, created_at DESC, id DESC)` | Stable pages under inserts, flat cost at any depth | PROPOSED |
| A15 | Seat holds happen BEFORE payment, so a seat conflict is reported at the hold step (409), never after money moves. The DB conditional update is the only authority. Redis only gives a hint | Prevents "paid for a taken seat" | AGREED |

## 4. Data store decisions
| Data | Store | Status |
|---|---|---|
| Users, movies, theatres, screens, shows, seats, show_seat, bookings, payments, outbox | PostgreSQL | AGREED |
| Seat holds (fast path), seat bitset, rate-limit counters, cache | Redis | AGREED |
| Screen layouts (versioned documents), reviews, audit/notification logs, movie metadata, bookmarks | MongoDB | AGREED (reviews and audit logs), PROPOSED (layouts, bookmarks) |
| Posters and ticket PDFs | MinIO locally, S3 on AWS | AGREED |
| Embeddings (AI phase) | pgvector in Postgres | PROPOSED |

## 5. Roles
GUEST, CUSTOMER, THEATRE_OWNER, ADMIN, SUPPORT (optional). Every owner endpoint needs a role check and an ownership check (`theatre.ownerId == token.sub`). Owner onboarding is a state machine: REGISTERED, PENDING_APPROVAL, APPROVED or REJECTED. Status: PROPOSED.

## 6. Layouts
Layouts are versioned, immutable documents in Mongo (sections, rows, seats with x/y/span, gaps, types). They are materialised into Postgres `seat` rows at publish time and snapshotted into `show_seat` rows per show. Angular renders generically from coordinates. Status: PROPOSED.

## 7. New: My Orders and Bookmarks (added in Session 3)
| # | Decision | Detail | Status |
|---|---|---|---|
| F1 | My Orders | Read model owned by Booking. `GET /me/orders?cursor=...`, keyset pagination on `(user_id, created_at DESC, id DESC)`. Served from a covering index. Shows status, movie, show time, seats, amount, ticket download link | PROPOSED |
| F2 | Cancel from My Orders | Allowed only while the state machine permits it (CONFIRMED and before the cutoff). Triggers a refund saga | PROPOSED |
| F3 | Bookmarks ("check later") | Owned by User/Profile. Mongo, one document per `(userId, movieId)` with a unique index. Not an array inside one user document, which would grow without bound | PROPOSED |
| F4 | Bookmark follow-up | When a bookmarked movie gets shows in the user's city, the Catalog emits `ShowsPublished` to Kafka and Notification alerts bookmarkers. This is a second Kafka use case | PROPOSED |

## 8. AI (phase 2, days 11-13)
AI never sits on the booking path. Planned: A) natural-language assistant with tool calling (LangChain4j or LangGraph, Ollama), B) RAG support bot over policy documents (pgvector). Guardrails: PII redaction, treat model output as untrusted and validate tool calls, rate limits, circuit breaker with non-AI fallback, cost metrics. Status: PROPOSED.

## 9. Open items
- Confirm the service list (A1).
- LLD step 2 (your draft): aggregate root, `show_seat` primary key, which entity needs `@Version`. D4 holds my proposed answer; compare with yours.
- LLD B-E: state machine in code, Strategy/Factory (pricing, payment), Composite (layout), Observer (events), DSA hooks.
- Observability, CI/CD, K8s and AWS plan (Days 9, 13, 14 of DAY_PLAN.md).

## 10. Knowledge tracker (for revision)
| Topic | Score | Gap to close |
|---|---|---|
| Locking strategies | 6/10 | Downsides of each, `synchronized` is single-JVM only, lock ordering to avoid deadlock |
| Payment idempotency | 7/10 | Concurrent duplicate requests, unknown-outcome handling |
| CAP / failure behaviour | 6/10 | What the system does when the primary fails |
| `held_until` in the DB | 5/10 | Redis is a cache, not a source of truth |
| `@Transactional` | 8/10 | Self-invocation, swallowed exceptions |
| HashMap internals | 9/10 | Resize split with `hash & oldCap`, untreeify at 6 |
| Capacity reasoning (Session 2) | 5/10 | What breaks first under a hot-show spike |
| Partitioning (Session 2) | 4/10 | Why date, not show_id |
| Cache/DB divergence (Session 2) | 7/10 | Which direction is unsafe |
| Outbox (Session 2) | 8/10 | Relay options: polling vs CDC |
| Cache failure (Session 2) | 6/10 | Stampede protection, graceful degradation |
| Slow payment vs hold expiry (Session 4) | 6/10 | Refund is the safety net, not the design; extend hold on pay |
| Consumer crash handling (Session 4) | 7/10 | Redis is the wrong dedupe store; use processed_event in the same tx |
| Keyset pagination (Session 4) | 7/10 | Real reason is stability under inserts; know the row-value query |
| Strong vs eventual (Session 4) | 8/10 | Display may lag, ownership may not |
| Stale cache direction (Session 4) | 8/10 | Hold-before-pay means conflicts surface at hold, not at payment |
| Capacity bottleneck (Session 3) | 5/10 | Hot-key contention, not average QPS; waiting room, fast-fail |
| Partition key choice (Session 3) | 4/10 | Date range keeps partition count small; prune + DROP PARTITION |

## Change history
- Session 1: stack, requirements and the booking state machine drafted.
- Session 2: roles, layouts, AI use cases, capacity math and the hold flow added.
- Session 3: My Orders and Bookmarks added (F1-F4), decision log created, answers scored.
- Session 4: A12-A15 added (late payment handling, effectively-once consumers, keyset query, hold-before-pay). LLD started.
- Session 5: Diagrams D2, D3a, D3b, D4, D5, D7 created in `Draw io/`. Maven multi-module skeleton (6 modules, Boot 3.2.5, Cloud 2023.0.1) builds and passes smoke tests. `infra/compose.yaml` with profiles (core, mongo, kafka, blob, auth). `docs/DAY_PLAN.md` added. Environment notes: Podman machine has 2 GiB RAM (raise to 6 GiB), no compose provider installed yet.
