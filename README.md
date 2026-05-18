# 🚀 BookingOS — High-Concurrency Booking System: The DSA Crucible

> **A production-grade Java monolith built to benchmark naive vs. optimized algorithms under extreme concurrent load.**  
> Stack: `Java 22` · `Spring Boot 3` · `PostgreSQL` · `WebSockets` · `JMH`  
> Team: 2 engineers · Learning-first · Clean code non-negotiable

---

## 📖 Table of Contents

1. [What We Are Building & Why](#1-what-we-are-building--why)
2. [Architecture Overview](#2-architecture-overview)
3. [DSA to Feature Mapping](#3-dsa-to-feature-mapping)
4. [Project Structure](#4-project-structure)
5. [Engineering Standards (Ground Rules)](#5-engineering-standards-ground-rules)
6. [Git Workflow & Branching Strategy](#6-git-workflow--branching-strategy)
7. [Execution Roadmap — Phase by Phase](#7-execution-roadmap--phase-by-phase)
8. [Setup & Running Locally](#8-setup--running-locally)
9. [Benchmarking with JMH](#9-benchmarking-with-jmh)
10. [Learning Goals](#10-learning-goals)

---

## 1. What We Are Building & Why

**BookingOS** is a high-concurrency venue/event booking system. On the surface it's a familiar CRUD app. Under the hood, it is a **DSA laboratory** — every major feature has two implementations:

| Implementation | Complexity | Purpose |
|---|---|---|
| **Naive** | O(N²), O(2ⁿ), etc. | Demonstrate real-world pain: cache misses, GC pressure, thread starvation |
| **Optimized** | O(log N), O(1), O(L) | Demonstrate the exact fix and measure the delta |

We will **benchmark both in production-like load** using JMH and Java 22 Virtual Threads (Project Loom), giving us real throughput numbers (ops/sec) and latency percentiles (p50, p95, p99).

### Why a monolith and not microservices?
Because we want to isolate algorithm performance — not network hops. The monolith removes distributed system noise so the JVM, GC, and our data structures are the bottleneck. That is the point.

---

## 2. Architecture Overview

```
┌─────────────────────────────────────────────────────────────────┐
│                        BookingOS Monolith                       │
│                                                                 │
│  ┌───────────────┐    ┌───────────────┐    ┌───────────────┐   │
│  │  REST Layer   │    │  WebSocket    │    │  JMH Bench-   │   │
│  │  (Spring MVC) │    │  (STOMP)      │    │  mark Suite   │   │
│  └──────┬────────┘    └──────┬────────┘    └──────┬────────┘   │
│         │                   │                     │            │
│  ┌──────▼───────────────────▼─────────────────────▼────────┐  │
│  │                     Service Layer                        │  │
│  │  ┌─────────────┐  ┌──────────────┐  ┌───────────────┐  │  │
│  │  │  Booking    │  │  Search      │  │  Payment /    │  │  │
│  │  │  Service    │  │  Service     │  │  RateLimiter  │  │  │
│  │  └──────┬──────┘  └──────┬───────┘  └──────┬────────┘  │  │
│  │         │                │                  │           │  │
│  │  ┌──────▼──────────────────────────────────▼────────┐  │  │
│  │  │           Strategy Layer (Algorithm Swap)         │  │  │
│  │  │  NaiveO2ConflictDetector  │  IntervalTreeDetector │  │  │
│  │  │  LinearSearchStrategy     │  TrieSearchStrategy   │  │  │
│  │  │  BruteForceDiscountCalc   │  KnapsackDiscountCalc │  │  │
│  │  └──────────────────────────────────────────────────┘  │  │
│  └──────────────────────────────────────────────────────────┘  │
│                                                                 │
│  ┌──────────────────────┐   ┌──────────────────────────────┐  │
│  │   PostgreSQL (Data)  │   │  In-Memory Structures        │  │
│  │   - 1M Users         │   │  - Trie (Autocomplete)       │  │
│  │   - 5M Bookings      │   │  - Interval Tree (Conflicts) │  │
│  │   - Minimal indexes  │   │  - Max-Heap (Waitlist)       │  │
│  └──────────────────────┘   │  - ConcurrentHashMap (Rates) │  │
│                              └──────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
```

### Key Technology Choices

| Concern | Tool | Reason |
|---|---|---|
| Concurrency | Java 22 Virtual Threads | Simulate 10K+ concurrent I/O-bound requests without OS thread exhaustion |
| Benchmarking | JMH | Industry-standard microbenchmarking; measures real JIT-warmed throughput |
| Database | PostgreSQL (minimal indexes) | Forces JVM-level algorithm work; surfaces cache misses and GC pauses |
| DTOs | Java `record` types | Immutable by design → inherently thread-safe → no `synchronized` needed |
| Thread-safe mutation | `ReentrantReadWriteLock`, `AtomicReference` | Lock-free reads, guarded writes on shared in-memory structures |
| Idempotency | UUID idempotent keys | Prevent double-booking on network retry |

---

## 3. DSA to Feature Mapping

Every feature below has a naive implementation you **must build first**, then an optimized one. We benchmark both. We learn from both.

---

### A. Autocomplete Search (Trie)

**Feature:** Real-time contact/venue suggestions as user types.

| | Naive | Optimized |
|---|---|---|
| Structure | `ArrayList<String>` | In-memory `Trie` (Prefix Tree) |
| Complexity | `O(N × M)` — scan all strings, compare each char | `O(L)` — traverse only the path matching the prefix |
| Pain point | CPU cache thrashing, massive GC on large lists | Cache-local node pointers; minimal allocations |

**What we build:**
```
SearchStrategy (interface)
├── LinearSearchStrategy      ← naive
└── TrieSearchStrategy        ← optimized (our custom Trie)
```

**JMH measures:** ops/sec at N = 10K, 100K, 1M strings; input lengths L = 2, 5, 10.

---

### B. Scheduling Conflict Detection (Interval Tree)

**Feature:** Reject a booking if its time slot overlaps any existing booking.

| | Naive | Optimized |
|---|---|---|
| Structure | `List<Booking>` | Augmented Interval Tree (Red-Black Tree backed) |
| Complexity | `O(N²)` — compare every pair | `O(log N + K)` — traverse only intersecting subtrees; K = overlap count |
| Pain point | Nested loops at 5M bookings = catastrophic | Tree prunes irrelevant branches immediately |

**What we build:**
```
ConflictDetectionStrategy (interface)
├── NaiveO2ConflictDetector         ← nested loop
└── IntervalTreeConflictDetector    ← our custom augmented tree
```

**JMH measures:** Conflict check latency (µs) at 10K, 1M booking intervals.

---

### C. Waitlist & VIP Management (Max-Heap / Priority Queue)

**Feature:** When a spot frees up, assign it to the highest-priority person on the waitlist (ranked by loyalty points, then timestamp).

| | Naive | Optimized |
|---|---|---|
| Structure | `ArrayList` + `Collections.sort()` | `PriorityQueue` (Binary Max-Heap, flat array backed) |
| Complexity | `O(N log N)` per extraction | `O(log N)` per insert/extract |
| Pain point | Sort the entire list every time a slot opens | Heap maintains order on every insert; flat array = spatial locality |

**What we build:**
```
WaitlistStrategy (interface)
├── SortedListWaitlist      ← sort on every dequeue
└── MaxHeapWaitlist         ← binary heap with composite comparator
```

---

### D. Chatbot Routing (Bipartite Graph + BFS / Max Flow)

**Feature:** Route support tickets to the best available agent based on skills and current load.

| | Naive | Optimized |
|---|---|---|
| Structure | DB polling + nested filter loops | Bipartite Graph (Users ↔ Agents) |
| Complexity | `O(N × M)` per routing decision | `O(V + E)` BFS for shortest path; Max Flow (Ford-Fulkerson) for load balance |
| Pain point | DB round-trips on every ticket; ignores global load | Graph traversal in-memory; BFS finds optimal agent in one pass |

**What we build:**
```
RoutingStrategy (interface)
├── DbPollingRouter           ← naive
└── BipartiteGraphRouter      ← BFS + optional Ford-Fulkerson extension
```

---

### E. Payment Rate Limiting (Sliding Window / Token Bucket)

**Feature:** Cap each user at 5 payment attempts per 60-second window.

| | Naive | Optimized |
|---|---|---|
| Structure | `SELECT COUNT(*) FROM payments WHERE ...` | `ConcurrentHashMap<UserId, Deque<Timestamp>>` |
| Complexity | `O(N)` DB query per check | `O(1)` amortized — evict stale timestamps, check size |
| Pain point | DB hit on every payment attempt under load | Fully in-memory; lock-free reads via concurrent map |

**What we build:**
```
RateLimitStrategy (interface)
├── DbCountRateLimiter          ← naive
└── SlidingWindowRateLimiter    ← ConcurrentHashMap + Deque
    (extend to TokenBucketRateLimiter as bonus)
```

---

### F. Dynamic Pricing / Discount Combination (0/1 Knapsack DP)

**Feature:** Find the maximum valid combination of promo codes within constraint rules.

| | Naive | Optimized |
|---|---|---|
| Structure | Recursive backtracking over all subsets | DP table (0/1 Knapsack) with memoization |
| Complexity | `O(2ⁿ)` — explodes past N=30 | `O(N × W)` — polynomial; W = discount budget cap |
| Pain point | Exponential blowup; unusable in prod | DP eliminates overlapping subproblems; scales to thousands of codes |

**What we build:**
```
PricingStrategy (interface)
├── BruteForceDiscountCalculator    ← recursive backtracking
└── KnapsackDiscountCalculator      ← bottom-up DP table
```

---

## 4. Project Structure

```
booking-os/
├── src/
│   ├── main/
│   │   ├── java/com/bookinigos/
│   │   │   ├── BookingOsApplication.java          # Entry point
│   │   │   │
│   │   │   ├── domain/                            # Core entities (Newspaper headline)
│   │   │   │   ├── Booking.java
│   │   │   │   ├── User.java
│   │   │   │   ├── Venue.java
│   │   │   │   └── WaitlistEntry.java
│   │   │   │
│   │   │   ├── dto/                               # Java records (immutable DTOs)
│   │   │   │   ├── BookingRequest.java            # record BookingRequest(...)
│   │   │   │   ├── BookingResponse.java
│   │   │   │   └── SearchRequest.java
│   │   │   │
│   │   │   ├── strategy/                          # All algorithm interfaces + impls
│   │   │   │   ├── search/
│   │   │   │   │   ├── SearchStrategy.java
│   │   │   │   │   ├── LinearSearchStrategy.java
│   │   │   │   │   └── TrieSearchStrategy.java
│   │   │   │   ├── conflict/
│   │   │   │   │   ├── ConflictDetectionStrategy.java
│   │   │   │   │   ├── NaiveO2ConflictDetector.java
│   │   │   │   │   └── IntervalTreeConflictDetector.java
│   │   │   │   ├── waitlist/
│   │   │   │   │   ├── WaitlistStrategy.java
│   │   │   │   │   ├── SortedListWaitlist.java
│   │   │   │   │   └── MaxHeapWaitlist.java
│   │   │   │   ├── routing/
│   │   │   │   │   ├── RoutingStrategy.java
│   │   │   │   │   ├── DbPollingRouter.java
│   │   │   │   │   └── BipartiteGraphRouter.java
│   │   │   │   ├── ratelimit/
│   │   │   │   │   ├── RateLimitStrategy.java
│   │   │   │   │   ├── DbCountRateLimiter.java
│   │   │   │   │   └── SlidingWindowRateLimiter.java
│   │   │   │   └── pricing/
│   │   │   │       ├── PricingStrategy.java
│   │   │   │       ├── BruteForceDiscountCalculator.java
│   │   │   │       └── KnapsackDiscountCalculator.java
│   │   │   │
│   │   │   ├── service/                           # Business logic (high-level orchestration)
│   │   │   │   ├── BookingService.java
│   │   │   │   ├── SearchService.java
│   │   │   │   ├── WaitlistService.java
│   │   │   │   ├── PaymentService.java
│   │   │   │   └── PricingService.java
│   │   │   │
│   │   │   ├── controller/                        # REST + WebSocket endpoints
│   │   │   │   ├── BookingController.java
│   │   │   │   ├── SearchController.java
│   │   │   │   └── PaymentController.java
│   │   │   │
│   │   │   ├── datastructure/                     # Our custom DSA implementations
│   │   │   │   ├── Trie.java
│   │   │   │   ├── IntervalTree.java
│   │   │   │   └── BipartiteGraph.java
│   │   │   │
│   │   │   └── seeder/                            # 1M user / 5M booking data seed
│   │   │       └── DataSeeder.java
│   │   │
│   │   └── resources/
│   │       ├── application.yml
│   │       └── application-naive.yml              # Spring Profile: enables naive strategies
│   │
│   └── test/
│       ├── java/com/bookinigos/
│       │   ├── unit/                              # Unit tests per strategy
│       │   ├── integration/                       # End-to-end API tests
│       │   └── benchmark/                         # JMH benchmark classes
│       │       ├── SearchBenchmark.java
│       │       ├── ConflictBenchmark.java
│       │       └── PricingBenchmark.java
│
├── docs/
│   ├── benchmarks/                                # JMH result JSON files (committed)
│   └── diagrams/                                  # Architecture & DSA diagrams
│
├── pom.xml
└── README.md
```

---

## 5. Engineering Standards (Ground Rules)

These are non-negotiable. Every PR is reviewed against them. We are learning and these habits compound.

---

### A. Newspaper Code Structure (Top-Down Narrative)

Every class reads like a newspaper article — headline first, details last.

```java
// ✅ CORRECT — public orchestrator at the top, private helpers scroll down
public class BookingService {

    // PUBLIC API — high-level, readable in plain English
    public BookingResponse createBooking(BookingRequest request) {
        validateRequest(request);
        checkIdempotency(request.idempotencyKey());
        detectConflicts(request);
        return persistAndNotify(request);
    }

    // PRIVATE HELPERS — implementation details, scroll down to find them
    private void validateRequest(BookingRequest request) { ... }
    private void checkIdempotency(UUID key) { ... }
    private void detectConflicts(BookingRequest request) { ... }
    private BookingResponse persistAndNotify(BookingRequest request) { ... }
}
```

```java
// ❌ WRONG — private helpers at the top, public method buried at the bottom
public class BookingService {
    private void validateRequest(...) { ... }
    private void detectConflicts(...) { ... }
    public BookingResponse createBooking(...) { ... }  // buried!
}
```

---

### B. SOLID — Strategy Pattern for Algorithm Swapping

Every feature with a naive vs. optimized algorithm **must** use a Strategy interface. The service layer never knows which algorithm it's running — it only talks to the interface.

```java
// The interface — the contract
public interface ConflictDetectionStrategy {
    List<Booking> findConflicts(TimeSlot requested, List<Booking> existing);
}

// Spring chooses the impl via Profile or feature flag
@Service
@Profile("naive")
public class NaiveO2ConflictDetector implements ConflictDetectionStrategy { ... }

@Service
@Profile("optimized")
public class IntervalTreeConflictDetector implements ConflictDetectionStrategy { ... }
```

**Why?** The `BookingService` is **closed for modification** (you never touch it to swap algorithms) but **open for extension** (you add a new `ConflictDetectionStrategy` impl). That is Open/Closed Principle.

---

### C. DTOs Must Be Java Records (Immutability)

```java
// ✅ Immutable DTO — thread-safe for free, no synchronized needed
public record BookingRequest(
    UUID idempotencyKey,
    UUID userId,
    UUID venueId,
    LocalDateTime start,
    LocalDateTime end
) {}

// ❌ Mutable DTO — a race condition waiting to happen under virtual threads
public class BookingRequest {
    private UUID idempotencyKey;  // mutable = dangerous
    public void setIdempotencyKey(UUID key) { this.idempotencyKey = key; }
}
```

---

### D. Idempotency on Every Mutating Endpoint

Every `POST` and `PUT` must accept an `Idempotency-Key` header (UUID). The service stores processed keys. If the same key arrives again, return the cached response — do **not** execute twice.

```
POST /bookings
Headers:
  Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000
```

```java
public BookingResponse createBooking(BookingRequest request) {
    // Check if we've processed this request before
    Optional<BookingResponse> cached = idempotencyStore.get(request.idempotencyKey());
    if (cached.isPresent()) return cached.get();  // return early, do nothing else

    BookingResponse response = executeBooking(request);
    idempotencyStore.put(request.idempotencyKey(), response);
    return response;
}
```

---

### E. Lock-Free Thread Safety on Shared Structures

Our Trie, Interval Tree, and graph structures are **read far more than written**. Use `ReentrantReadWriteLock`:

```java
private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

public List<String> search(String prefix) {
    lock.readLock().lock();       // multiple threads can read simultaneously
    try {
        return trie.findByPrefix(prefix);
    } finally {
        lock.readLock().unlock();
    }
}

public void insert(String word) {
    lock.writeLock().lock();      // exclusive — no reads during write
    try {
        trie.insert(word);
    } finally {
        lock.writeLock().unlock();
    }
}
```

---

### F. Javadoc on Every Public Class and Method

```java
/**
 * Detects booking time slot conflicts using an Augmented Interval Tree.
 *
 * <p>Time complexity: O(log N + K) where N is the number of existing bookings
 * and K is the number of reported overlaps. Significantly outperforms the
 * naive O(N²) approach at scale (see {@link NaiveO2ConflictDetector}).
 *
 * <p>Thread safety: guarded by a {@link ReentrantReadWriteLock}. Multiple
 * concurrent reads are allowed; writes are exclusive.
 */
@Service
@Profile("optimized")
public class IntervalTreeConflictDetector implements ConflictDetectionStrategy {
```

---

### G. No Magic Numbers — Named Constants Only

```java
// ❌ Magic number — what does 5 mean?
if (attempts > 5) throw new RateLimitException();

// ✅ Named constant — self-documenting
private static final int MAX_PAYMENT_ATTEMPTS_PER_WINDOW = 5;
if (attempts > MAX_PAYMENT_ATTEMPTS_PER_WINDOW) throw new RateLimitException();
```

---

## 6. Git Workflow & Branching Strategy

We use **GitHub Flow** — simple, effective for a 2-person team.

### Branch Naming Convention

```
main                          ← production-ready only, always green
│
├── feature/trie-search            ← new feature
├── feature/interval-tree          ← another feature
├── fix/heap-comparator-bug        ← bug fix
├── bench/search-jmh               ← benchmarking additions
└── refactor/booking-service       ← code quality improvement
```

**Format:** `type/short-kebab-description`  
**Types:** `feature/`, `fix/`, `bench/`, `refactor/`, `docs/`

### The Rules

1. **Never push directly to `main`.** Ever. No exceptions.
2. **Every piece of work is a branch.** Even a one-line fix.
3. **Open a Pull Request (PR) to merge into `main`.**
4. **The other person reviews every PR.** Even if it looks small — this is where we learn from each other.
5. **A PR must have at minimum:**
   - At least 1 unit test for new logic
   - Javadoc on any new public class or method
   - No failing tests on `main`
6. **PR titles follow this format:**
   ```
   [Phase 2] Add TrieSearchStrategy with ReentrantReadWriteLock
   [Fix] Correct MaxHeap comparator for equal loyalty points
   [Bench] JMH baseline for LinearSearch at 1M records
   ```

### Daily Sync Rule

Each morning (or start of session): **pull `main` before you start any work.**
```bash
git checkout main
git pull origin main
git checkout -b feature/your-new-branch
```

### Commit Message Format

We use [Conventional Commits](https://www.conventionalcommits.org/):
```
feat: implement TrieNode with 26-char array children
fix: resolve null pointer in IntervalTree overlap check  
bench: add JMH warmup iterations for SearchBenchmark
refactor: extract idempotency check into IdempotencyGuard class
docs: add Javadoc to ConflictDetectionStrategy interface
test: add edge case for zero-duration booking in NaiveDetector
```

---

## 7. Execution Roadmap — Phase by Phase

### ✅ Phase 1 — Foundation & Data Seeding

**Goal:** Running Spring Boot app with seeded database. Nothing fancy, just solid ground.

**Tasks:**
- [ ] Init Maven project: Spring Boot 3, Java 22, Virtual Threads enabled in `application.yml`
- [ ] Add dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `postgresql`, `jmh-core`, `jmh-generator-annprocess`
- [ ] Define `@Entity` classes: `User`, `Venue`, `Booking`, `WaitlistEntry` — Newspaper structure
- [ ] Define record DTOs: `BookingRequest`, `BookingResponse`, `SearchRequest`
- [ ] Build `DataSeeder.java` — parallelized with Virtual Threads: 1M users, 5M bookings
- [ ] Verify DB connection, seeder completes, rows visible in psql

**Branch:** `feature/phase-1-foundation`

**Definition of Done:** `./mvnw spring-boot:run` starts without errors. Seeder runs. PostgreSQL has data.

---

### 🔄 Phase 2 — Trie & Autocomplete

**Goal:** Implement and benchmark naive list search vs. Trie search.

**Tasks:**
- [ ] Define `SearchStrategy` interface
- [ ] Implement `LinearSearchStrategy` — load all strings, stream filter on prefix
- [ ] Implement `Trie.java` in `datastructure/` — insert, search, prefix match
- [ ] Implement `TrieSearchStrategy` — wraps `Trie`, guarded by `ReentrantReadWriteLock`
- [ ] Wire both into `SearchService` with Spring `@Profile`
- [ ] Expose `GET /search?q={prefix}&limit=10` endpoint
- [ ] Write `SearchBenchmark.java` with JMH — test at N = 10K, 100K, 1M
- [ ] Commit JMH results JSON to `docs/benchmarks/`

**Branch:** `feature/phase-2-trie-search`

**Definition of Done:** JMH report shows measurable improvement. Both implementations return correct results on the same input.

---

### 🔄 Phase 3 — Interval Tree & Conflict Detection

**Goal:** Implement and benchmark naive conflict detection vs. Interval Tree.

**Tasks:**
- [ ] Define `ConflictDetectionStrategy` interface
- [ ] Implement `NaiveO2ConflictDetector` — nested loop over `List<Booking>`
- [ ] Implement `IntervalTree.java` in `datastructure/` — insert, overlap query, augmented max-end field
- [ ] Implement `IntervalTreeConflictDetector` — wraps tree, thread-safe
- [ ] Wire into `BookingService` — reject booking if conflict detected
- [ ] Implement idempotency check in `BookingService`
- [ ] Expose `POST /bookings` endpoint with `Idempotency-Key` header
- [ ] Write `ConflictBenchmark.java` — test at N = 10K, 1M intervals
- [ ] Virtual Thread stress test: 10K concurrent booking requests via `ExecutorService.newVirtualThreadPerTaskExecutor()`

**Branch:** `feature/phase-3-interval-tree`

**Definition of Done:** Double-booking correctly rejected. JMH shows O(log N) vs O(N²) gap. No race conditions under stress test.

---

### 🔄 Phase 4 — Waitlist & Priority Queue

**Goal:** Implement and benchmark sorted list vs. max-heap for VIP waitlist.

**Tasks:**
- [ ] Define `WaitlistStrategy` interface
- [ ] Implement `SortedListWaitlist` — `ArrayList` + `Collections.sort()` on dequeue
- [ ] Implement `MaxHeapWaitlist` — `PriorityQueue` with composite comparator (loyalty points desc, timestamp asc)
- [ ] Wire into `WaitlistService`
- [ ] Expose `POST /waitlist/join` and `GET /waitlist/next` endpoints
- [ ] Benchmark: dequeue 1K entries from list of 100K

**Branch:** `feature/phase-4-waitlist-heap`

---

### 🔄 Phase 5 — WebSockets & Graph Routing

**Goal:** Real-time chatbot agent routing using Bipartite Graph + BFS.

**Tasks:**
- [ ] Configure Spring WebSocket (STOMP over SockJS)
- [ ] Define `RoutingStrategy` interface
- [ ] Implement `DbPollingRouter` — naive DB round-trips
- [ ] Implement `BipartiteGraph.java` — adjacency list, BFS traversal
- [ ] Implement `BipartiteGraphRouter` — BFS finds shortest available agent path
- [ ] Expose WebSocket topic `/topic/support` and endpoint `/app/route`
- [ ] (Stretch) Implement Ford-Fulkerson for load-balanced routing

**Branch:** `feature/phase-5-graph-routing`

---

### 🔄 Phase 6 — Payment Rate Limiting

**Goal:** Implement and benchmark DB-count rate limiting vs. Sliding Window.

**Tasks:**
- [ ] Define `RateLimitStrategy` interface
- [ ] Implement `DbCountRateLimiter` — `SELECT COUNT(*)` per user per window
- [ ] Implement `SlidingWindowRateLimiter` — `ConcurrentHashMap<UUID, Deque<Instant>>`; evict timestamps older than 60s
- [ ] Wire into `PaymentService`
- [ ] Expose `POST /payments` endpoint
- [ ] Benchmark: 10K concurrent payment attempts on 1K users

**Branch:** `feature/phase-6-rate-limiting`

---

### 🔄 Phase 7 — Dynamic Pricing (0/1 Knapsack)

**Goal:** Implement and benchmark brute-force vs. DP for promo code stacking.

**Tasks:**
- [ ] Define `PricingStrategy` interface
- [ ] Implement `BruteForceDiscountCalculator` — recursive backtracking over all subsets
- [ ] Implement `KnapsackDiscountCalculator` — bottom-up DP table, memoization
- [ ] Wire into `PricingService`
- [ ] Expose `POST /pricing/calculate` endpoint with list of promo codes
- [ ] Benchmark at N = 15, 20, 25, 30 codes — watch brute-force explode

**Branch:** `feature/phase-7-knapsack-pricing`

---

## 8. Setup & Running Locally

### Prerequisites

| Tool | Version |
|---|---|
| Java | 22+ (with `--enable-preview` for Virtual Threads) |
| Maven | 3.9+ |
| PostgreSQL | 15+ |
| Git | Any recent version |

### Initial Setup

```bash
# Clone
git clone https://github.com/your-org/booking-os.git
cd booking-os

# Create the database
psql -U postgres -c "CREATE DATABASE bookingos;"

# Configure credentials
cp src/main/resources/application.yml.example src/main/resources/application.yml
# Edit application.yml with your local postgres credentials

# Build
./mvnw clean install

# Run with OPTIMIZED strategies (default)
./mvnw spring-boot:run

# Run with NAIVE strategies (for benchmarking comparison)
./mvnw spring-boot:run -Dspring.profiles.active=naive
```

### Verify It's Running

```bash
# Health check
curl http://localhost:8080/actuator/health

# Seed data (runs automatically on first start, or call manually)
curl -X POST http://localhost:8080/internal/seed

# Test search
curl "http://localhost:8080/search?q=ali&limit=5"
```

---

## 9. Benchmarking with JMH

Every Phase has a companion benchmark. Run them after seeding.

```bash
# Build the benchmark JAR
./mvnw clean package -P benchmarks

# Run a specific benchmark
java -jar target/benchmarks.jar SearchBenchmark -f 1 -wi 3 -i 5

# Run all benchmarks and output JSON
java -jar target/benchmarks.jar -f 1 -wi 3 -i 5 -rf json -rff docs/benchmarks/results.json
```

### JMH Flags Explained

| Flag | Meaning |
|---|---|
| `-f 1` | 1 JVM fork (sufficient for learning; use 3+ for publication) |
| `-wi 3` | 3 warmup iterations (lets JIT compile before measuring) |
| `-i 5` | 5 measurement iterations |
| `-rf json` | Output format: JSON |
| `-rff` | Output file path |

### Reading Results

We care about:
- **Throughput** (`ops/sec`) — higher is better
- **p95 / p99 latency** — what the slowest 5% / 1% of requests experience
- **Score Error** — should be < 10% of the score; high error = not enough iterations

---

## 10. Learning Goals

By the end of this project, both engineers will have hands-on experience with:

**Data Structures**
- [ ] Trie (Prefix Tree) — build from scratch, understand node pointer locality
- [ ] Augmented Interval Tree — implement overlap queries, understand augmentation invariant
- [ ] Binary Max-Heap — implement with flat array, understand spatial locality advantage
- [ ] Bipartite Graph — adjacency list representation, BFS traversal

**Algorithms**
- [ ] 0/1 Knapsack Dynamic Programming — bottom-up table construction
- [ ] Sliding Window — amortized O(1) via pointer/deque
- [ ] Ford-Fulkerson Max Flow (stretch goal)

**Java & JVM**
- [ ] Virtual Threads (Project Loom) — how they differ from OS threads, when they help
- [ ] `ReentrantReadWriteLock` — why read/write separation matters under high concurrency
- [ ] Java `record` types — immutability, thread safety implications
- [ ] JMH — how to write a valid microbenchmark; why JIT warmup matters

**Software Engineering**
- [ ] Strategy Pattern — interface-driven design, runtime algorithm swapping
- [ ] Newspaper Code Structure — top-down readability
- [ ] Idempotency — what it is, why distributed systems require it
- [ ] SOLID principles — specifically Open/Closed and Dependency Inversion

**DevOps Habits**
- [ ] Never breaking `main`
- [ ] Writing PR descriptions that explain *why*, not just *what*
- [ ] Committing benchmark results alongside code
- [ ] Reading someone else's code carefully — the PR review discipline

---

## Quick Reference Card

```
Algorithm         | Naive           | Optimized         | Feature
──────────────────┼─────────────────┼───────────────────┼──────────────────────
Autocomplete      | O(N×M) scan     | O(L) Trie         | Search
Conflict detect   | O(N²) loops     | O(log N+K) tree   | Booking
Waitlist          | O(N log N) sort | O(log N) heap     | VIP queue
Chat routing      | DB polling      | O(V+E) BFS        | Support agents
Rate limiting     | O(N) DB count   | O(1) sliding win  | Payments
Discount stacking | O(2ⁿ) brute     | O(N×W) knapsack   | Pricing
```

---

> *"First make it work. Then make it right. Then make it fast — and measure the difference."*

**Let's build it. 🔨**


# 1. Start postgres (any way you like)
docker run -d --name bookingos-pg -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=bookingos -p 5432:5432 postgres:16

# 2. Run the app — DDL auto-creates tables, seeder auto-runs
.\mvnw.cmd spring-boot:run

# 3. In another terminal, verify
psql -h localhost -U postgres -d bookingos -c "SELECT 'users' t, COUNT(*) FROM users UNION ALL SELECT 'venues', COUNT(*) FROM venues UNION ALL SELECT 'bookings', COUNT(*) FROM bookings UNION ALL SELECT 'payments', COUNT(*) FROM payments UNION ALL SELECT 'waitlist_entries', COUNT(*) FROM waitlist_entries;"

# 4. Manual re-trigger (will skip — already populated)
curl -X POST http://localhost:8080/internal/seed
