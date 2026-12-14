# PulseGrid system design

## 1. Architecture overview

PulseGrid splits responsibilities across three application services and supports both a single-laptop local mode (H2 + deterministic offline RAG) and a Docker Compose deployment (`PostgreSQL 16 + pgvector`, `Redis 7`, and `Apache Kafka 3.9`).

```text
+-----------------------------------------------------------------------+
|  CLIENT LAYER (Next.js 15 / React 19 / Tailwind CSS - Offline-First)  |
|  - Triage Intake Form + localStorage Offline Queue (auto-flush)       |
|  - SOP AI Assistant (Cited Q&A + Structured JSON Triage View)         |
|  - Live Hub Inventory & Supply Matching Dashboard                     |
+-----------------------------------------------------------------------+
                                   |
                         HTTP REST + JWT Bearer
                                   v
+-----------------------------------------------------------------------+
|  CORE API LAYER (Java 21 / Spring Boot 4.2 / Spring Security / JPA)   |
|  - AuthController (/api/auth/**)       -> BCrypt + Stateless JWT      |
|  - TriageController (/api/triage/**)   -> Idempotent Sync + @Valid    |
|  - HubController (/api/hubs/**)        -> Upsert & Supply Matcher     |
|  - SopController (/api/sops/**)        -> RAG Orchestrator + Fallback |
+-----------------------------------------------------------------------+
        |                                                |
        | JPA / Flyway                                   | RestClient HTTP
        v                                                v
+--------------------+                         +--------------------+
| H2 (dev) or        |                         | AI / PDF WORKER    |
| PostgreSQL 16      |                         | (Python FastAPI)   |
| - users            |                         | - pypdf extraction |
| - triage_cases     |                         | - Sentence chunker |
| - relief_hubs      |                         | - 256-dim vectors  |
| - sop_documents    |                         | - JSON triage view |
+--------------------+                         +--------------------+
```

Docker Compose (`docker-compose.yml`) also brings up `redis:7-alpine` and `apache/kafka:3.9.0` alongside PostgreSQL, the FastAPI worker, the Java backend, and the Next.js frontend.

## 2. Offline-first sync and idempotency

When a responder submits a triage case while offline (or when the API cannot be reached), the browser generates a unique `clientEventId`, saves the payload in `window.localStorage`, and flushes queued entries in order once connectivity returns.

```mermaid
sequenceDiagram
    participant U as Responder Browser
    participant Q as Local Offline Queue
    participant API as Spring Boot API
    participant DB as Database

    U->>Q: Submit triage form (offline)
    Note over Q: Assigns clientEventId
    Q-->>U: Saved locally (Pending Sync)
    U->>Q: Network restored (online event)
    loop For each pending item
        Q->>API: POST /api/triage (clientEventId, payload)
        API->>DB: SELECT by client_event_id
        alt Already exists
            DB-->>API: Existing TriageCase
            API-->>Q: 200 OK (idempotentReplay=true)
        else New event
            API->>DB: INSERT TriageCase (@Transactional)
            DB-->>API: Saved TriageCase
            API-->>Q: 201 Created
        end
        Q->>Q: Remove synced item from localStorage
    end
```

## 3. Database schema and indexes

Flyway manages the schema in `backend/src/main/resources/db/migration/V1__init_schema.sql`:

- `users`: `id` (identity PK), `name`, `email` (unique), `password_hash`, `role` (`RESPONDER`, `REVIEWER`, or `ADMIN`), and `created_at`.
- `triage_cases`: `id`, `client_event_id` (unique not null, used as the idempotency key), `patient_name`, `symptoms`, `severity` (`LOW`, `MEDIUM`, `HIGH`, or `CRITICAL`), `needed_item`, `quantity`, `location`, `status` (`PENDING`, `DISPATCHED`, or `RESOLVED`), `created_by_id` (FK to `users.id`), and `created_at`. Indexed on `(status, created_at DESC)` via `idx_triage_status_created` and `(severity)` via `idx_triage_severity`.
- `relief_hubs`: `id`, `name`, `city`, `item_name`, `available_qty`, `distance_km`, `contact_phone`, and `updated_at`. Indexed on `(item_name, city)` via `idx_hub_item_city`.
- `sop_documents`: `id`, `doc_key` (unique), `title`, `category`, `content`, `chunk_count`, `status`, and `created_at`.

`TriageRepository.findAllFiltered` uses a `LEFT JOIN FETCH t.createdBy` query so listing triage cases does not trigger N+1 user lookups.

## 4. RAG and structured triage pipeline

Document ingestion (`POST /api/sops` forwarding to FastAPI `/ingest`, or direct PDF upload to `/ingest-pdf`):
1. `pypdf` extracts page text for PDF uploads; empty or unreadable files return HTTP `400`.
2. `chunk_text` splits content into sentence-aware chunks up to 450 characters with 1-sentence overlap, breaking unpunctuated long blocks on word boundaries so instructions stay within limits.
3. `embed_text` normalizes tokens (removing stopwords and mapping medical synonyms such as `spo2`/`hypoxia` to `oxygen` and `diabetic`/`glucose`/`ketoacidosis` to `insulin`) and builds an L2-normalized 256-dimensional vector from signed SHA-256 token hashes and signed MD5 character trigrams.

Querying (`POST /api/sops/query` forwarding to FastAPI `/query`):
1. Scores each chunk using `0.60 * cosine_similarity + 0.40 * token_overlap` across document title and chunk content.
2. Keeps up to `top_k` matches at or above `0.16` and formats them as citations (`documentId`, `documentTitle`, `chunkIndex`, `score`, `excerpt`).
3. Runs `infer_structured_triage`, selecting the sentence inside retrieved excerpts with the highest question overlap so multi-topic chunks do not bleed unrelated supply items into `suggestedSupplyItem` or `recommendedSeverity`.
4. Returns `"No matching protocol found in uploaded documents."` with `grounded: false`, `recommendedSeverity: "UNKNOWN"`, and `suggestedSupplyItem: "none"` whenever no chunk clears the score threshold.

If the FastAPI worker is unreachable, `SopRagService.localGroundedQuery` runs a matching stopword/synonym sentence scorer in Java over the rows stored in `sop_documents` (threshold `0.2`, `sourceMode: "local-edge-fallback"`).

## 5. Hub supply matching and upsert

`POST /api/hubs` performs an upsert by `(name, city, itemName)` ignoring case, updating `availableQty`, `distanceKm`, `contactPhone`, and `updatedAt` when an inventory record already exists instead of creating duplicate rows.

When matching a request via `GET /api/hubs/match` (e.g. `itemName=oxygen_cylinders`, `city=Delhi`, `qty=5`):
1. Queries stocked hubs (`available_qty > 0`) for that item, scoped to `city` when provided.
2. Sorts candidates by full-fill capability (`available_qty >= qty`) first, then `distance_km` ascending, then `available_qty` descending to break distance ties.

## 6. REST API summary

| Method | Endpoint | Auth / Role | Purpose |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register user (`RESPONDER` role) |
| `POST` | `/api/auth/login` | Public | Authenticate and issue JWT + role |
| `GET` | `/api/triage` | Authenticated | List triage cases (optional `status` and `severity` filters) |
| `POST` | `/api/triage` | Authenticated | Idempotent create or replay sync of a triage case |
| `PATCH` | `/api/triage/{id}/status` | `REVIEWER`, `ADMIN` | Move triage case to `PENDING`, `DISPATCHED`, or `RESOLVED` |
| `GET` | `/api/hubs` | Authenticated | List all relief hub inventory records |
| `POST` | `/api/hubs` | `REVIEWER`, `ADMIN` | Create or update hub inventory record |
| `GET` | `/api/hubs/match` | Authenticated | Rank stocked hubs for an item, optional city, and quantity |
| `GET` | `/api/sops` | Authenticated | List persisted SOP documents |
| `POST` | `/api/sops` | Authenticated | Persist and index SOP text |
| `POST` | `/api/sops/query` | Authenticated | Cited SOP search with structured triage output |
| `GET` | `/api/health` | Public | Report backend status and AI worker reachability |

## 7. Security and runtime profiles

`JwtAuthFilter` (`OncePerRequestFilter`) validates stateless `HS256` bearer tokens (24-hour default expiry) signed with `JWT_SECRET` from `pulsegrid.jwt.secret`.

The default Spring profile uses in-memory H2 (`MODE=PostgreSQL`) and `DataSeeder` demo data for local development and tests. Activating `SPRING_PROFILES_ACTIVE=docker` switches the datasource to PostgreSQL 16 via `POSTGRES_HOST`, `POSTGRES_DB`, `POSTGRES_USER`, and `POSTGRES_PASSWORD`.
