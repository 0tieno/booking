# Phase 1 — Schema Design (Foundations)

> Visual blueprint of the persistence layer for **BookingOS**.
> Goal of Phase 1: lock the data model so every later phase (Trie, Interval Tree, Heap, Rate Limiter, Knapsack) plugs into a stable foundation.

---

## 1. How to view these diagrams

| Format | Where it renders |
|---|---|
| **Mermaid ER** (sections 2 & 4) | GitHub, GitLab, IntelliJ Markdown preview, VS Code, Obsidian |
| **DBML** (section 5) | Paste at https://dbdiagram.io → instant interactive ERD with PK/FK arrows |
| **Live online editor** | https://mermaid.live → paste any block below to tweak visually |

---

## 2. Entity-Relationship Diagram (high-level)

```mermaid
erDiagram
    USER         ||--o{ BOOKING        : "places"
    USER         ||--o{ WAITLIST_ENTRY : "joins"
    VENUE        ||--o{ BOOKING        : "hosts"
    VENUE        ||--o{ WAITLIST_ENTRY : "queues for"
    BOOKING      }o--|| BOOKING_STATUS : "has"
    WAITLIST_ENTRY }o--|| WAITLIST_STATUS : "has"

    USER {
        UUID    id PK
        string  email          "UNIQUE, indexed"
        string  full_name      "feeds Trie autocomplete"
        int     loyalty_points "drives heap priority"
        instant created_at
    }

    VENUE {
        UUID    id PK
        string  name           "feeds Trie autocomplete"
        string  location
        int     capacity
        instant created_at
    }

    BOOKING {
        UUID    id PK
        UUID    idempotency_key "UNIQUE — blocks double-POST"
        UUID    user_id  FK
        UUID    venue_id FK
        instant start_time     "interval-tree key"
        instant end_time       "interval-tree key"
        string  status         "PENDING|CONFIRMED|CANCELLED"
        instant created_at
    }

    WAITLIST_ENTRY {
        UUID    id PK
        UUID    user_id  FK
        UUID    venue_id FK
        int     loyalty_snapshot "frozen at join time"
        instant requested_start
        instant requested_end
        instant joined_at        "tiebreaker in heap"
        string  status           "WAITING|PROMOTED|EXPIRED"
    }
```

---

## 3. Why this shape — the DSA justification

Every column earns its place by feeding a Phase 2-7 algorithm:

| Column | Phase | Algorithm using it |
|---|---|---|
| `User.full_name`, `Venue.name` | 2 | **Trie** insert keys (autocomplete) |
| `Booking.start_time`, `Booking.end_time` | 3 | **Interval Tree** intervals (overlap query) |
| `Booking.idempotency_key` | 3 | **Idempotency guard** (UUID lookup) |
| `WaitlistEntry.loyalty_snapshot`, `joined_at` | 4 | **Max-Heap** composite comparator |
| `Venue.capacity` | 4 | Promotion trigger (when bookings < capacity → pop heap) |
| *(none — purely in-memory)* | 5 | Bipartite Graph (built from `User` set at runtime) |
| *(none — purely in-memory)* | 6 | Sliding-window `ConcurrentHashMap` (keyed by `User.id`) |
| `Booking.start_time` (price tier) | 7 | Knapsack discount input |

**Observation:** zero columns exist for "framework compliance." If a column doesn't power an algorithm or guard correctness, it isn't here.

---

## 4. State machines (status enums)

### Booking lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING : POST /bookings (Idempotency-Key)
    PENDING --> CONFIRMED : payment success
    PENDING --> CANCELLED : payment fail / user cancel / conflict
    CONFIRMED --> CANCELLED : user cancel
    CANCELLED --> [*]
    CONFIRMED --> [*]
```

### Waitlist entry lifecycle

```mermaid
stateDiagram-v2
    [*] --> WAITING : join queue
    WAITING --> PROMOTED : slot opens, heap pop wins
    WAITING --> EXPIRED : window passed
    PROMOTED --> [*]
    EXPIRED --> [*]
```

---

## 5. DBML (paste into dbdiagram.io)

```dbml
Table users {
  id              uuid       [pk]
  email           varchar    [not null, unique]
  full_name       varchar    [not null, note: 'Trie source']
  loyalty_points  int        [not null, default: 0, note: 'Heap priority key']
  created_at      timestamp  [not null]

  Indexes {
    email                          [unique, name: 'idx_users_email']
    loyalty_points                 [name: 'idx_users_loyalty']
  }
}

Table venues {
  id          uuid       [pk]
  name        varchar    [not null, note: 'Trie source']
  location    varchar
  capacity    int        [not null]
  created_at  timestamp  [not null]

  Indexes {
    name [name: 'idx_venues_name']
  }
}

Table bookings {
  id               uuid       [pk]
  idempotency_key  uuid       [not null, unique, note: 'Phase 3 idempotency guard']
  user_id          uuid       [not null, ref: > users.id]
  venue_id         uuid       [not null, ref: > venues.id]
  start_time       timestamp  [not null]
  end_time         timestamp  [not null]
  status           varchar    [not null, note: 'PENDING|CONFIRMED|CANCELLED']
  created_at       timestamp  [not null]

  Indexes {
    (venue_id, start_time, end_time) [name: 'idx_bookings_venue_window']
    user_id                          [name: 'idx_bookings_user']
    idempotency_key                  [unique, name: 'idx_bookings_idem']
  }
}

Table waitlist_entries {
  id                uuid       [pk]
  user_id           uuid       [not null, ref: > users.id]
  venue_id          uuid       [not null, ref: > venues.id]
  loyalty_snapshot  int        [not null, note: 'Frozen at join — heap stability']
  requested_start   timestamp  [not null]
  requested_end     timestamp  [not null]
  joined_at         timestamp  [not null, note: 'Heap tiebreaker']
  status            varchar    [not null, note: 'WAITING|PROMOTED|EXPIRED']

  Indexes {
    (venue_id, status)                  [name: 'idx_wl_venue_status']
    (venue_id, loyalty_snapshot, joined_at) [name: 'idx_wl_priority']
  }
}
```

---

## 6. DTO contracts (record shape, not classes)

DTOs are **not** stored — they are the API surface. Drawn here so the data model and request/response are visually consistent.

```mermaid
classDiagram
    class BookingRequest {
        <<record>>
        +UUID idempotencyKey
        +UUID userId
        +UUID venueId
        +Instant start
        +Instant end
    }
    class BookingResponse {
        <<record>>
        +UUID id
        +UUID userId
        +UUID venueId
        +Instant start
        +Instant end
        +String status
        +Instant createdAt
    }
    class SearchRequest {
        <<record>>
        +String query
        +int limit
    }
    class SearchResult {
        <<record>>
        +String label
        +UUID refId
        +String type
    }

    BookingRequest  ..>  BookingResponse : produces
    SearchRequest   ..>  SearchResult    : produces (List)
```

---

## 7. Index strategy (deliberate sparseness)

Per README §2, we use **minimal indexes** to surface JVM-level algorithm work. The README's words: *"Minimal indexes — Forces JVM-level algorithm work; surfaces cache misses and GC pauses."*

| Table | Index | Why it stays | Why we *don't* over-index |
|---|---|---|---|
| `users` | `email` (unique) | Login correctness | Don't index `full_name` — naive Trie alternative must feel pain on linear scan during JMH |
| `users` | `loyalty_points` | Initial heap seed query | — |
| `venues` | `name` | Venue lookup | Don't add full-text — Trie is the comparison target |
| `bookings` | `idempotency_key` (unique) | Hard correctness guard | — |
| `bookings` | `(venue_id, start_time, end_time)` | Interval-tree seed query | Don't add range index — Interval Tree is the optimization being measured |
| `waitlist_entries` | `(venue_id, loyalty_snapshot, joined_at)` | Heap rebuild on restart | — |

---

## 8. Cardinality summary at target seed

| Entity | Phase 1 seed target | Notes |
|---|---|---|
| User              | 1,000,000 | Generated in parallel with Virtual Threads |
| Venue             | 5,000     | Names crafted to exercise Trie branching |
| Booking           | 5,000,000 | ~5,000 per venue → interval tree stress at 1K avg per venue |
| WaitlistEntry     | 200,000   | ~40 per venue → meaningful heap depth |

---

## 9. Open questions to answer before Phase 2 starts

- [ ] **Soft delete vs hard delete** for cancelled bookings? (Affects Interval Tree rebuild cost)
- [ ] **Time zone storage**: store `Instant` UTC only, format at API edge — confirm both engineers agree.
- [ ] **`loyalty_points` mutation cadence**: live mutation vs batch — affects whether snapshot column is truly needed.
- [ ] **Idempotency TTL**: do we expire keys after 24h? (Affects table growth.)

---

> Once these diagrams are reviewed and the four open questions are answered, Phase 1 implementation (entities + DTOs + seeder) becomes a mechanical translation of this document.

