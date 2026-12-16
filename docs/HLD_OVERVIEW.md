# TicketHub: HLD Overview (all functionality in one place)

Status: PROPOSED design. See `DECISIONS.md` for what is AGREED. Diagrams: `Draw io/D2`, `D3a`, `D3b`, `D7`.

## 1. What the system does

### Features by role

| Role | Features |
|---|---|
| **Guest** | Browse movies, search by title/city/language, see shows and the seat map |
| **Customer** | Register/login, hold seats (5 min), pay, receive ticket (PDF + QR), My Orders (keyset paged), cancel with refund, bookmarks ("check later"), reviews, notification preferences |
| **Theatre owner** | Onboarding (admin approval), manage own theatres/screens, design versioned seat layouts, schedule shows, set tier pricing, view own sales (ownership check on every call) |
| **Admin** | Approve owners, manage movies, handle disputes, platform reports |
| **Support** (optional) | Read bookings, trigger audited refunds |
| **System (background)** | Hold sweeper, outbox relay, payment reconciliation, show-seat generation, cache refresh |
| **AI (phase 2)** | Natural-language show search, policy RAG bot. Never on the booking path |

### Non-functional requirements
| Quality | Target |
|---|---|
| Scale | 10M MAU, 1M DAU, 200K bookings/day, 50x release spike |
| Correctness | One seat, one owner. Never double-booked |
| Availability | Browse 99.99%, booking 99.9% |
| Latency | Seat map p99 < 200 ms, hold p99 < 300 ms |
| Consistency | Strong for seat ownership and money. Eventual for catalog, tickets, notifications, analytics |

## 2. Capacity (assumptions stated, so they can be challenged)

| Quantity | Calculation | Result |
|---|---|---|
| Reads/day | 1M DAU x 20 | 20M |
| Avg / peak read QPS | 20M / 86,400, then x20 | ~230/s, ~5K/s |
| Holds/day | 200K bookings / 0.25 conversion | 800K |
| Avg / peak hold QPS | 800K / 86,400, then x50 | ~9/s, ~450-500/s |
| Peak confirmed bookings | 2.3/s x 50 | ~115/s |
| `show_seat` growth | 2,000 theatres x 5 screens x 4 shows x 200 seats | ~8M rows/day, ~290 GB/year |
| Hot set | today + 7 days | ~56M rows, ~6 GB |
| Seat-map bandwidth | 5K/s x ~10 KB | ~50 MB/s without caching |

**Key insight.** Averages hide the real problem. Contention concentrates on a few hot shows (about 300 seats, thousands of users). The fix is admission control and fast-fail, not more servers.

## 3. Architecture

```mermaid
flowchart LR
  U[Angular 17] --> CDN[CDN]
  U --> LB[Load balancer]
  LB --> GW[Gateway: JWT, rate limit, routing]
  GW --> CAT[Catalog]
  GW --> BK[Booking]
  GW --> PAY[Payment]
  GW --> USR[User/Profile]
  GW --> TKT[Ticket+Notify]
  CAT --- PG1[(Postgres + Mongo)]
  BK --- PG2[(Postgres)]
  BK --- RD[(Redis)]
  PAY --- PG3[(Postgres)]
  USR --- MG[(Mongo)]
  TKT --- S3[(S3/MinIO)]
  CAT -.-> K{{Kafka}}
  BK -.-> K
  PAY -.-> K
  K -.-> BK
  K -.-> TKT
  GW -.-> KC[Keycloak]
```

### Service ownership

| Service | Owns | Publishes | Consumes | CAP stance |
|---|---|---|---|---|
| Catalog | movie, theatre, screen, seat, show (PG); layouts, cast (Mongo) | `ShowsPublished`, `ShowCancelled` | none | **AP** |
| Booking | booking, booking_seat, show_seat, outbox (PG); holds/bitset (Redis) | `SeatHeld`, `SeatReleased`, `BookingConfirmed`, `BookingFailed`, `BookingCancelled` | `PaymentSucceeded`, `PaymentFailed`, `ShowsPublished`, `ShowCancelled` | **CP** |
| Payment | payment, idempotency_key, refund, outbox (PG) | `PaymentSucceeded`, `PaymentFailed`, `RefundIssued` | `BookingCancelled` | **CP** |
| User/Profile | profile, bookmarks (Mongo) | none | none | AP |
| Ticket+Notify | ticket metadata, notification log (Mongo), PDFs (S3) | `TicketIssued` | `BookingConfirmed`, `ShowsPublished`, `RefundIssued` | AP |

Rule: a service never reads another service's tables. Cross-service references are IDs only.

**Deliberate duplication.** Booking keeps its own copy of show date, tier prices and layout version (from `ShowsPublished`). If Catalog is down, booking still works.

## 4. Core flows (see D3a for numbered steps)

1. **Browse** (read path): CDN, then Redis cache-aside, then read replica. Stale is acceptable.
2. **Hold:** Redis bitset pre-check (hint), then **atomic conditional UPDATE** on `show_seat`, then booking(HELD) + outbox in one transaction, then refresh the bitset. A conflict returns 409 here, before any money moves.
3. **Pay:** state to `PAYMENT_PENDING` (hold extended), `POST /payments` with the Idempotency-Key, 202 to the client, provider webhook, `PaymentSucceeded` event.
4. **Confirm:** conditional UPDATE `PAYMENT_PENDING -> BOOKED`, booking `CONFIRMED`, `BookingConfirmed` through the outbox.
5. **Ticket:** consumer generates PDF + QR to a deterministic key `ticket-{bookingId}.pdf`, then notifies.
6. **Cancel/refund:** allowed only from `CONFIRMED` before the cutoff, idempotent, saga: cancel booking, release seats, refund.
7. **My Orders:** keyset query on `(user_id, created_at DESC, id DESC)`, served from a covering index.
8. **Layout publish:** owner submits layout, validate, version in Mongo, flatten to Postgres seats, create `show_seat` per show.

## 5. Read/write handling

| Concern | Technique |
|---|---|
| Read volume | CDN, Redis cache-aside (TTL + jitter), read replicas, keyset pagination, ETag/conditional GET |
| Seat map | Redis bitset (1 bit/seat), 1-2 s snapshot, SSE deltas |
| Write correctness | Atomic conditional UPDATE, unique constraints, `@Version` where updates are read-modify-write |
| Write contention | Waiting room, per-user/per-show rate limit, Redis fast-fail, bounded connection pools |
| Decoupling | Kafka, outbox, idempotent consumers |
| Storage growth | `show_seat` range-partitioned by date; `DROP PARTITION` for retention |

## 6. Consistency and idempotency rules

- Seat ownership and money: **strong**. Everything else: **eventual**.
- The DB is the only authority on holds. `held_until` uses the DB clock. Redis is a hint.
- Payment idempotency: client key per intent, unique constraint, request hash, stored response, key forwarded to the provider, `PENDING` plus reconciliation on timeout.
- Messaging: at-least-once delivery, `processed_event` unique row in the same transaction as the side effect. We do not chase "exactly once".
- The sweeper releases only `HELD`, never `PAYMENT_PENDING`.

## 7. Failure modes (see D3b)

| Failure | Effect | Defence |
|---|---|---|
| Redis down | More DB reads | Circuit breaker, Caffeine local cache, single-flight, load shedding, serve stale catalog |
| Postgres primary down | Booking unavailable (by design) | Multi-AZ failover, 503 not bad writes |
| Kafka down | Tickets delayed | Outbox accumulates, relay resumes |
| Provider slow | Hold expiry race | Extend hold on pay, timeouts, `PENDING` + reconcile, auto-refund if seats lost |
| Duplicate message | Double ticket | Idempotent consumer |
| Hot show | DB contention | Waiting room, rate limit, Redis fast-fail |
| Poison message | Consumer stuck | Retry topic, then DLQ |
| Clock skew | Wrong expiry | DB clock |
| Forged/replayed webhook | Fake confirmation | Signature check + idempotency |

## 8. Security

OAuth2/OIDC with Keycloak. The gateway validates the JWT. Every service re-checks with `@PreAuthorize` **and an ownership check** (`theatre.ownerId == token.sub`), which defends against IDOR. Webhooks are signature-verified. No card data stored (provider tokens only). Secrets from env/secret manager. PII redaction before any LLM call.

## 9. API surface (versioned `/api/v1`)

| API | Notes |
|---|---|
| `GET /movies?city=&q=&cursor=` | Cached, keyset, public |
| `GET /shows/{id}/seats` | Bitset snapshot + ETag |
| `GET /shows/{id}/seat-events` | SSE |
| `POST /holds`, `DELETE /holds/{id}` | 201 / 409 |
| `POST /bookings` | `Idempotency-Key` header, returns 202 |
| `GET /bookings/{id}` | Status |
| `GET /me/orders?cursor=` | My Orders |
| `POST /bookings/{id}/cancel` | Idempotent |
| `GET /tickets/{bookingId}` | PDF blob, authorised |
| `GET/PUT/DELETE /me/bookmarks` | Bookmarks |
| `/owner/theatres/**`, `/admin/**` | Role + ownership |

Status codes: 201, 202, 400, 401, 403, 404, 409, 422, 429 (`Retry-After`), 503. Errors use RFC 7807 `ProblemDetail`.

## 10. Scaling ladder (name the bottleneck before adding a box)

1. Stateless replicas behind a load balancer.
2. Redis and CDN for read volume.
3. Read replicas for catalog.
4. Kafka to decouple tickets, notifications, analytics.
5. Partition `show_seat` by date.
6. Waiting room and admission control for hot releases.
7. Only then: shard by city or `theatre_id`, per-region deployment.

## 11. Observability and operations

Micrometer + Prometheus + Grafana. Trace ID propagated across services (OpenTelemetry). SLI/SLO dashboard (p95/p99, error rate, Kafka lag, outbox backlog, hold-conflict rate, cache hit ratio). Alerts on SLO burn, not on single errors. Health probes via actuator.

## 12. Deployment and release

Local: Podman compose with profiles. Release: multi-stage Docker images (non-root), GitHub Actions (build, test, scan, push), environments (dev, staging, prod), Kubernetes or ECS, config via ConfigMaps/Secrets, rolling or blue/green deploy, DB migrations through Flyway (backward compatible, expand then contract). AWS mapping: S3+CloudFront, ALB, ECS/EKS, RDS Multi-AZ, ElastiCache, MSK, DocumentDB or Atlas, Secrets Manager, CloudWatch.

## 13. AI layer (phase 2, outside the critical path)

Natural-language show search (tool calling, proposes only, the user confirms) and a policy RAG bot over pgvector. Guardrails: PII redaction, validate every tool call, per-user rate limit, circuit breaker with a non-AI fallback, token cost metrics, evaluation set.

## 14. Out of scope (say this in the interview)
Recommendations, dynamic pricing, multi-region active-active, loyalty, food ordering.

## 15. HLD interview script
1. Clarify functional and non-functional requirements.
2. Estimate capacity, stating assumptions.
3. API design.
4. Data model and store choice per data type.
5. High-level diagram, then deep-dive the hardest part (the hold).
6. Failure modes and what limits the blast radius.
7. Scaling ladder and trade-offs.
