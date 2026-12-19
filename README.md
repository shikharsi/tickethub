# TicketHub

A BookMyShow-style booking platform, built as a learning project for senior/product-company interviews
(HLD, LLD, DSA, Java 17, Spring Boot 3, Angular 17, SQL, Kafka, caching, idempotency, resilience).

**Read first:** [`docs/DECISIONS.md`](docs/DECISIONS.md) is the source of truth for every design decision and its status.

| Document | What it is |
|---|---|
| [`docs/HLD_OVERVIEW.md`](docs/HLD_OVERVIEW.md) | All functionality, capacity, architecture, flows, failures, scaling (HLD in one place) |
| [`docs/LLD_GUIDE.md`](docs/LLD_GUIDE.md) | Every design pattern with its problem, class diagram and flow, plus SOLID and DSA hooks |
| [`docs/DAY_PLAN.md`](docs/DAY_PLAN.md) | 14-day build plan |
| [`docs/ANGULAR_17_CRASH_COURSE.md`](docs/ANGULAR_17_CRASH_COURSE.md) | Angular 17 crash course. **The 5 exercises are in section 18 (end of file)** |
| [`docs/LEETCODE_PLAN.md`](docs/LEETCODE_PLAN.md) | Daily LeetCode list. **Day 1: Two Sum and Group Anagrams** |

## Layout

```
TicketHub/
  docs/                  DECISIONS.md (decision log), ANGULAR_17_CRASH_COURSE.md, DAY_PLAN.md
  Draw io/               Diagrams (open with the draw.io VS Code extension)
  backend/               Maven multi-module (Java 17, Spring Boot 3.2.5, Spring Cloud 2023.0.1)
    gateway/             :8080  entry point, routes /api/v1/** to services
    catalog-service/     :8081  movies, theatres, shows, layouts          (AP)
    booking-service/     :8082  holds, bookings, My Orders, outbox        (CP)
    payment-service/     :8083  idempotent payments, refunds
    user-service/        :8084  profile, bookmarks
    ticket-service/      :8085  PDF/QR, notifications
  infra/                 compose.yaml (Postgres, Redis, Mongo, Kafka, MinIO, Keycloak) + init scripts
  frontend/              (created on Day 1 with `ng new`)
```

## Diagrams (in `Draw io/`)

| File | What it answers |
|---|---|
| `D2_Service_View.drawio` | Services, data ownership, sync vs async arrows |
| `D3a_Sequence_Hold_Pay_Confirm.drawio` | Happy path, 18 numbered steps |
| `D3b_Sequence_Failure_Paths.drawio` | Seven failure scenarios and which step handles each |
| `D4_Domain_Classes.drawio` | Entities per owning service, aggregate roots |
| `D5_State_Machines.drawio` | Booking, ShowSeat, owner onboarding |
| `D7_Deployment_Scale.drawio` | Replicas, AZs, primary/replica, Kafka, observability |
| `LLD.drawio` | Your own sketch (untouched) |

Each file has one page. If you prefer a single multi-page file, in draw.io use File > Properties or copy pages across.
Convention: blue = service, yellow = entity, green = datastore, orange = Kafka, purple = actor, grey = infra.
Solid arrow = synchronous call, dashed = async event or return.

## Run it

Prerequisites: Java 17, Maven 3.9+, Podman (or Docker), Node 18.13+ (frontend).

```powershell
# 1. Build everything and run the smoke tests
cd backend
mvn verify

# 2. Start one service (example)
mvn -pl booking-service spring-boot:run
# check: http://localhost:8082/actuator/health  -> {"status":"UP"}

# 3. Infrastructure (needs a compose provider, see Setup below)
cd ../infra
podman compose --profile core up -d            # postgres + redis
podman compose --profile core --profile kafka up -d
podman compose down                            # stop, keep data
podman compose down -v                         # stop, wipe data
```

## One-time setup you must do

1. **Compose provider.** Podman 5 needs one. Easiest: `pip install podman-compose`
   (or install Docker Compose v2 and Podman will use it).
2. **Podman machine memory.** Podman runs inside WSL2 here, so memory and CPUs come from `%USERPROFILE%\.wslconfig` (yours already sets 8 GB and 4 CPUs). `podman machine set --cpus` is not supported for WSL machines, so ignore it. Check: `podman machine ssh free -m`.
3. **Angular CLI** (Day 1): `npm i -g @angular/cli@17`
4. **Git:** this folder is not a git repository yet. Run `git init` when you are ready.
   Add a `.gitignore` with at least: `target/`, `node_modules/`, `dist/`, `.angular/`, `.idea/`, `.vscode/`, `.env*`.

## Code conventions (so you can always see what is used where)

Every class has a header comment. Inline tags:

- `// PATTERN: <name> - <why here>`   design pattern
- `// DSA: <structure> - <complexity>`   data structure / algorithm
- `// WHY: <reason>`   a decision or a trade-off
- `// TRAP: <what goes wrong>`   a known interview gotcha

## Rules we hold ourselves to

- A service owns its data. No cross-service table reads. Cross-service links are IDs only.
- The DB is the authority for seat ownership. Redis is a hint.
- Every consumer of Kafka is idempotent. Delivery is at-least-once.
- Money is never a `double`.
- Write the failing test first when we demonstrate a race condition, then add the fix.
