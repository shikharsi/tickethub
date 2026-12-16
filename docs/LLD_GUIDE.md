# TicketHub: LLD Guide (design patterns, each with its flow)

Status: PROPOSED design. Nothing here is coded yet. We will confirm each section together before writing it.
Companion diagrams: `Draw io/D4_Domain_Classes.drawio`, `D5_State_Machines.drawio`, `D3a/D3b` sequences.
Code tags we will use: `PATTERN:`, `DSA:`, `WHY:`, `TRAP:`.

## 0. Pattern map (where each pattern lives)

| # | Pattern | Service | Class(es) | Problem it solves |
|---|---|---|---|---|
| 1 | **State** | Booking | `BookingState`, `HeldState`, `PaymentPendingState`... | Legal transitions only, no giant `if/else` on status |
| 2 | **Strategy** | Booking | `PricingStrategy` (weekday, weekend, tier) | Add a pricing rule without touching booking code |
| 3 | **Strategy + Adapter** | Payment | `PaymentGateway` (Razorpay, Stripe, Fake) | Swap providers, test with a fake |
| 4 | **Factory** | Ticket+Notify | `NotificationSenderFactory` | Pick email, SMS or push without `switch` everywhere |
| 5 | **Composite** | Catalog | `LayoutNode` (Screen, Section, Row, Seat) | Treat a tree of layout parts uniformly |
| 6 | **Builder** | Catalog, Booking | `ScreenLayoutBuilder`, `BookingBuilder` | Construct complex objects step by step, validated |
| 7 | **Observer / Domain events** | Booking | `SeatHeld`, `BookingConfirmed`... | Decouple "something happened" from "who reacts" |
| 8 | **Template Method** | All consumers | `IdempotentKafkaConsumer` | Same dedupe + transaction skeleton, different handler |
| 9 | **Chain of Responsibility** | Gateway | filter chain (auth, rate limit, trace) | Ordered cross-cutting steps |
| 10 | **Decorator** | Booking | `DiscountDecorator`, `ConvenienceFeeDecorator` | Stack pricing add-ons |
| 11 | **Repository** | All | `BookingRepository` etc. | Hide persistence behind an interface |
| 12 | **Proxy** (Spring-provided) | All | `@Transactional`, `@Cacheable` | Know the self-invocation trap |
| 13 | **Singleton** (Spring-provided) | All | beans | Why Spring beans replace hand-written singletons |
| 14 | **Outbox** (architectural) | Booking, Payment | `OutboxEvent`, relay | Atomic DB write + eventual publish |

Interview rule: name the **problem first**, then the pattern. "The status checks were spreading across five methods, so I used State."

---

## 1. State pattern: Booking lifecycle

**Problem.** `if (status == HELD) ... else if (status == PAYMENT_PENDING) ...` repeated in every method, and illegal transitions slip through.

**Idea.** Each state is an object that knows which actions are legal and what comes next.

```mermaid
classDiagram
  class Booking {
    -BookingState state
    +pay()
    +confirm()
    +expire()
    +cancel()
  }
  class BookingState {
    <<interface>>
    +pay(Booking)
    +confirm(Booking)
    +expire(Booking)
    +cancel(Booking)
  }
  class HeldState
  class PaymentPendingState
  class ConfirmedState
  class TerminalState
  Booking --> BookingState
  BookingState <|.. HeldState
  BookingState <|.. PaymentPendingState
  BookingState <|.. ConfirmedState
  BookingState <|.. TerminalState
```

**Flow (pay, then confirm).**
1. `booking.pay()` delegates to `state.pay(this)`.
2. `HeldState.pay` checks the hold is still valid and moves to `PaymentPendingState`.
3. `PaymentPendingState.confirm` moves to `ConfirmedState`.
4. In `HeldState`, `confirm()` throws `IllegalTransitionException`.
5. **The persisted guard is still a conditional UPDATE** (`WHERE status = :expected`). The State objects keep the *code* clean. The SQL keeps *concurrency* safe. Both are needed.

**TRAP.** In-memory state alone is not safe across multiple instances. Two instances can both believe the booking is `HELD`. Only the DB condition decides.

**Alternative to mention.** A transition table (`Map<State, Set<State>>`, or an enum with `canTransitionTo`). It is simpler for small machines. State objects win when behaviour differs per state.

**SOLID.** Open/Closed (new state = new class), Single Responsibility (one class per state).

---

## 2. Strategy: pricing

**Problem.** Weekday, weekend, premium tier, festival rates. Each change edits the same `if` chain.

```mermaid
classDiagram
  class PricingStrategy {
    <<interface>>
    +Money priceFor(ShowSeat, Show)
  }
  class WeekdayPricing
  class WeekendPricing
  class TierPricing
  class PricingService {
    -List~PricingStrategy~ strategies
    +Money quote(Show, List~ShowSeat~)
  }
  PricingStrategy <|.. WeekdayPricing
  PricingStrategy <|.. WeekendPricing
  PricingStrategy <|.. TierPricing
  PricingService --> PricingStrategy
```

**Flow.**
1. `PricingService.quote(show, seats)` picks the strategy that `supports(show)`.
2. It prices each seat and sums with `BigDecimal` (never `double`).
3. The **price is snapshotted** into `BookingSeat.priceSnapshot` at hold time, so later price changes never alter an existing booking.

**Decorator on top.** `ConvenienceFeeDecorator(DiscountDecorator(TierPricing))`. Each wraps another `PricingStrategy` and adjusts the result. Use it when add-ons stack in any order.

**SOLID.** Open/Closed and Dependency Inversion: `PricingService` depends on the interface.

---

## 3. Strategy + Adapter: payment providers

**Problem.** The provider's SDK types and error codes leak into your domain.

```mermaid
classDiagram
  class PaymentGateway {
    <<interface>>
    +ChargeResult charge(ChargeRequest, String idempotencyKey)
    +RefundResult refund(String providerRef, Money, String idempotencyKey)
    +boolean verifyWebhook(String body, String signature)
  }
  class RazorpayAdapter
  class StripeAdapter
  class FakeGateway
  PaymentGateway <|.. RazorpayAdapter
  PaymentGateway <|.. StripeAdapter
  PaymentGateway <|.. FakeGateway
```

**Flow.**
1. `PaymentService.start()` inserts the row under the unique idempotency key. A duplicate returns the stored response.
2. It calls `gateway.charge(request, key)`, which passes the same key to the provider.
3. Timeout means the outcome is **unknown**. Keep it `PENDING`, never assume failure.
4. The webhook handler calls `verifyWebhook`, then updates idempotently and writes an outbox row.

**Why `FakeGateway` matters.** It can simulate slow, failing, duplicate and out-of-order webhooks. That is how we test the failure paths in D3b without a real provider.

**SOLID.** Dependency Inversion and Liskov (every adapter honours the same contract).

---

## 4. Factory: notification channels

```mermaid
classDiagram
  class NotificationSender {
    <<interface>>
    +send(Notification)
  }
  class EmailSender
  class SmsSender
  class PushSender
  class NotificationSenderFactory {
    +NotificationSender forChannel(Channel)
  }
  NotificationSender <|.. EmailSender
  NotificationSender <|.. SmsSender
  NotificationSender <|.. PushSender
  NotificationSenderFactory ..> NotificationSender
```

**Flow.** `BookingConfirmed` arrives, the handler reads the user's preferred channels, asks the factory for each sender, and calls `send`. Each send carries an idempotency key `bookingId:channel`.

**In Spring.** Inject `Map<Channel, NotificationSender>` (or a list indexed by `supports(channel)`). Spring becomes the factory. Mention both: the plain GoF factory and the Spring way.

---

## 5. Composite: screen layout tree

**Problem.** A layout is a tree: Screen has Sections, which have Rows, which have Seats. You want `totalSeats()`, `render()`, and `findAdjacent(n)` to work at any level.

```mermaid
classDiagram
  class LayoutNode {
    <<interface>>
    +int seatCount()
    +List~SeatSlot~ seats()
  }
  class ScreenNode
  class SectionNode
  class RowNode
  class SeatSlot
  LayoutNode <|.. ScreenNode
  LayoutNode <|.. SectionNode
  LayoutNode <|.. RowNode
  LayoutNode <|.. SeatSlot
  ScreenNode o-- SectionNode
  SectionNode o-- RowNode
  RowNode o-- SeatSlot
```

**Flow.**
1. The owner submits a layout (JSON).
2. `ScreenLayoutBuilder` validates: no overlapping x/y, valid spans, unique seat labels.
3. The layout is saved as an immutable versioned Mongo document.
4. On publish, the tree is flattened to Postgres `seat` rows.
5. When a show is created, `show_seat` rows are snapshotted with each section's price.

**DSA hook: adjacent seats.** For a `RowNode`, slide a window of size `n` over the seats. A gap, an aisle, or a non-available seat **breaks** the window. Complexity is O(seats in row). Code it standalone before wiring it in.

---

## 6. Builder

- **`ScreenLayoutBuilder`**: `.section("Recliner", PREMIUM).row("A").seats(1..10).gap(2).coupleSeat().build()`. `build()` validates and throws on overlap.
- **`BookingBuilder`**: enforces 1 to 6 seats, same show, non-null idempotency key. A booking never exists in an invalid state.

---

## 7. Observer / domain events

**Problem.** The booking code should not know that notifications, analytics and the seat-map cache all care about a confirmed booking.

```mermaid
flowchart LR
  A[BookingService.confirm] -->|publish in same tx| O[(outbox)]
  O -->|relay| K{{Kafka}}
  K --> T[Ticket svc]
  K --> N[Notification]
  K --> S[Seat-map cache updater]
  K --> AN[Analytics]
```

**Two levels, and you should say both.**
1. **In-process:** Spring `ApplicationEventPublisher` + `@TransactionalEventListener(AFTER_COMMIT)` for same-JVM reactions.
2. **Cross-service:** outbox then Kafka. This is the durable one.

**TRAP.** Never publish to Kafka inside the transaction. If Kafka succeeds and the commit fails, you announced something that never happened.

---

## 8. Template Method: idempotent consumer

**Problem.** Every consumer needs: parse, dedupe, run in a transaction, handle errors, commit offset. Copy-pasting this breaks one of them.

```java
// PATTERN: Template Method - fixed skeleton, subclass supplies handle()
abstract class IdempotentConsumer<T> {
    @Transactional(rollbackFor = Exception.class)
    public final void onMessage(EventEnvelope<T> e) {
        if (!processedEventRepo.tryInsert(e.eventId())) return;  // unique constraint = dedupe
        handle(e.payload());                                       // side effect in SAME tx
    }
    protected abstract void handle(T payload);
}
```

Flow: receive, insert `processed_event` (unique), run `handle`, commit DB, then commit the Kafka offset. A redelivery hits the unique constraint and is skipped.

---

## 9. Chain of Responsibility: gateway filters

Order matters: trace-id, then rate limit, then JWT validation, then route, then circuit breaker. Each filter either passes the request on or short-circuits it (401, 429). Spring Cloud Gateway's `GlobalFilter` ordering is exactly this pattern.

---

## 10. Repository, Proxy, Singleton (Spring-provided, but interviewers ask)

- **Repository:** `BookingRepository` hides SQL. The domain talks to an interface.
- **Proxy:** `@Transactional` and `@Cacheable` work through a generated proxy. **Self-invocation** (`this.other()`) bypasses it, and `private` methods are not intercepted.
- **Singleton:** Spring beans are singletons per container, not per JVM classloader. Hand-written singletons are hard to test and rarely needed.

---

## 11. SOLID mapped to TicketHub

| Principle | Where you can point to it |
|---|---|
| **S** Single responsibility | Pricing, payment, notification, hold logic are separate classes |
| **O** Open/closed | New pricing rule, new payment provider, new notification channel = new class, no edits |
| **L** Liskov | Every `PaymentGateway` honours the same idempotency and timeout contract |
| **I** Interface segregation | `PricingStrategy` is one method. Readers do not depend on writers |
| **D** Dependency inversion | Services depend on `PaymentGateway`, not Razorpay. Constructor injection everywhere |

---

## 12. DSA hooks (we code these in the project, with complexities)

| Where | Structure / algorithm | Complexity | Day |
|---|---|---|---|
| Movie autocomplete | **Trie** | O(L) per query | 2 |
| Adjacent seats | **Sliding window** over a row | O(n) | 3 |
| Seat availability | **Bitset** (`long[]`, or Redis `SETBIT`) | O(1) per seat, ~25 B per show | 3 |
| Local cache | **LRU** (HashMap + doubly linked list) | O(1) get/put | 4 |
| Trending movies | **Min-heap Top-K** | O(n log k) | 4 |
| Rate limiter | **Token bucket / sliding window log** | O(1) / O(log n) | 6 |
| Cache sharding | **Consistent hashing ring** (`TreeMap`) | O(log n) lookup | 6 |
| Show scheduling conflicts | **Interval merge / sweep line** | O(n log n) | 8 |
| Dedupe | **HashSet**, then Bloom filter discussion | O(1) avg | 4 |
| Startup/job ordering | **Topological sort** | O(V+E) | optional |

---

## 13. What to practise saying (LLD interview script)
1. Clarify requirements and out-of-scope items.
2. Identify nouns (entities) and verbs (behaviour).
3. Draw the class diagram; mark the aggregate root.
4. Pick patterns **after** you name the pain.
5. Walk one story through the classes.
6. Break it: concurrency, failure, extension ("add a new payment method").
7. State the trade-offs you accepted.
