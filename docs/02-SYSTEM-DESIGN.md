# PulseGrid — System Design Document

## 1. High-Level Architecture

PulseGrid uses a **modular 3-service architecture** designed to run both in cloud/Docker environments (`PostgreSQL + pgvector`, `Redis`, `Apache Kafka`) and in lightweight single-node edge mode:

```text
+-----------------------------------------------------------------------+
|  CLIENT LAYER (Next.js 15 / React / Tailwind CSS - Offline-First)     |
|  - Triage Intake Form + Browser Offline Queue (auto-flush on online)  |
|  - SOP AI Assistant (Cited Q&A + Structured JSON Triage View)         |
|  - Live Hub Inventory & Supply Matching Dashboard                     |
+-----------------------------------------------------------------------+
                                   |
                         HTTPS REST + JWT Bearer
                                   v
+-----------------------------------------------------------------------+
|  CORE API LAYER (Java 21 / Spring Boot 3 / Spring Security / JPA)     |
|  - AuthController (/api/auth/**)       -> BCrypt + Stateless JWT      |
|  - TriageController (/api/triage/**)   -> Idempotent Sync + @Valid    |
|  - HubController (/api/hubs/**)        -> Stock Matching Engine       |
|  - SopController (/api/sops/**)        -> RAG Orchestrator            |
+-----------------------------------------------------------------------+
        |                           |                          |
        | JPA / Flyway              | Cache                    | Async Events
        v                           v                          v
+--------------------+     +-----------------+     +--------------------+
| PostgreSQL 16      |     | Redis 7         |     | Apache Kafka       |
| + pgvector         |     | - Job status    |     | - Topic:           |
| - users            |     | - Hot SOP query |     |   triage.ingest    |
| - triage_cases     |     |   cache         |     |   sop.index        |
| - relief_hubs      |     +-----------------+     +--------------------+
| - sop_documents    |                                         |
| - sop_chunks       |                                         v
+--------------------+                             +--------------------+
        ^                                          | AI / PDF WORKER    |
        | Store chunks & embeddings                | (Python FastAPI)   |
        +------------------------------------------| - PDF text extract |
                                                   | - Sentence chunker |
                                                   | - Vector search    |
                                                   | - JSON extractor   |
                                                   +--------------------+
```

---

## 2. Offline-First Sync & Idempotency Flow

To prevent lost triage entries or duplicate database rows during intermittent connectivity:

```mermaid
sequenceDiagram
    participant U as Responder Browser
    participant Q as Local Offline Queue
    participant API as Spring Boot API
    participant DB as PostgreSQL

    U->>Q: Submit triage form (offline)
    Note over Q: Assigns UUID clientEventId
    Q-->>U: Saved locally (Pending Sync)
    U->>Q: Network restored (online event)
    loop For each pending item
        Q->>API: POST /api/triage (clientEventId, payload)
        API->>DB: SELECT by client_event_id
        alt Already exists
            DB-->>API: Existing TriageCase
            API-->>Q: 200 OK (idempotent=true)
        else New event
            API->>DB: INSERT TriageCase (@Transactional)
            DB-->>API: Saved TriageCase
            API-->>Q: 201 Created
        end
        Q->>Q: Remove synced item from local queue
    end
```

---

## 3. Database Schema & Indexing Design

Managed via **Flyway** (`backend/src/main/resources/db/migration/V1__init_schema.sql`):

1. **`users`**
   - `id` (BIGSERIAL PK), `name`, `email` (UNIQUE), `password_hash`, `role` (`RESPONDER | REVIEWER | ADMIN`), `created_at`
2. **`triage_cases`**
   - `id` (BIGSERIAL PK), `client_event_id` (UNIQUE NOT NULL — idempotency key), `patient_name`, `symptoms`, `severity` (`LOW | MEDIUM | HIGH | CRITICAL`), `needed_item`, `quantity`, `location`, `status` (`PENDING | DISPATCHED | RESOLVED`), `created_by` (FK -> `users.id`), `created_at`
   - **Indexes:** `idx_triage_status_created (status, created_at DESC)`, `idx_triage_severity (severity)`
3. **`relief_hubs`**
   - `id` (BIGSERIAL PK), `name`, `city`, `item_name`, `available_qty`, `distance_km`, `contact_phone`, `updated_at`
   - **Indexes:** `idx_hub_item_city (item_name, city)`
4. **`sop_documents`** & **`sop_chunks`**
   - `sop_documents`: `id`, `title`, `category`, `status` (`PROCESSING | READY | FAILED`), `uploaded_by`, `created_at`
   - `sop_chunks`: `id`, `document_id` (FK), `chunk_index`, `content`, `embedding_json` (or `vector(384)` in `pgvector` mode)

---

## 4. RAG & Grounded JSON Extraction Pipeline

1. **Ingestion (`POST /api/sops` -> FastAPI `/ingest`):**
   - Extracts clean text from PDF/text files.
   - Splits into overlapping sentence-aware chunks (~450 chars, 60-char overlap) so dosage/protocol rules are never sliced mid-sentence.
   - Computes embeddings (OpenAI/Gemini API when key provided, or deterministic local TF/hash vector fallback for offline edge mode).
2. **Retrieval & Grounded Answer (`POST /api/sops/query` -> FastAPI `/query`):**
   - Embeds the user question and ranks chunks via cosine similarity.
   - Returns top 3 chunks as **explicit citations** (`documentTitle`, `chunkIndex`, `score`, `excerpt`).
   - Produces **structured JSON triage extraction** (`recommendedSeverity`, `suggestedAction`, `matchedProtocols`, `confidence`).
   - If similarity score falls below threshold, explicitly returns `"No matching protocol found in uploaded documents"` instead of guessing.

---

## 5. Hub Supply Matching Algorithm

When a triage case needs e.g. `oxygen_cylinders` (`qty = 4`) in `Delhi`:
1. Filter hubs where `item_name` matches and `available_qty > 0`.
2. Partition into:
   - **Full-fill hubs** (`available_qty >= neededQty`) sorted by `distance_km ASC`.
   - **Partial-fill hubs** (`available_qty < neededQty`) sorted by `available_qty DESC, distance_km ASC`.
3. Return ranked allocation candidates so responders dispatch from the nearest clinic capable of fulfilling the request immediately.

---

## 6. REST API Contract

| Method | Endpoint | Auth / Role | Purpose |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register account (`RESPONDER` default) |
| `POST` | `/api/auth/login` | Public | Authenticate & issue JWT + role |
| `GET` | `/api/triage` | Authenticated | Paginated triage list (filter by `status`/`severity`) |
| `POST` | `/api/triage` | Authenticated | Idempotent create/sync triage record |
| `PATCH` | `/api/triage/{id}/status` | `REVIEWER`, `ADMIN` | Approve / dispatch / resolve triage case |
| `GET` | `/api/hubs/match` | Authenticated | Match supply need to nearest stocked hubs |
| `POST` | `/api/hubs` | `REVIEWER`, `ADMIN` | Add or update hub inventory |
| `POST` | `/api/sops` | Authenticated | Upload & index emergency SOP text/PDF |
| `POST` | `/api/sops/query` | Authenticated | Cited RAG Q&A + structured JSON extraction |
| `GET` | `/api/health` | Public | Health check for backend & AI worker |

---

## 7. Security & Profile Strategy

- **Stateless JWT (`HS256`):** 24h expiry, verified in `JwtAuthFilter` (`OncePerRequestFilter`). Secret loaded from `JWT_SECRET` env var (never committed).
- **Local Dev vs. Docker Prod Profiles:**
  - `dev` (default): Runs out-of-the-box with embedded H2 (PostgreSQL compatibility mode) and local RAG fallback—ideal for rapid local development and automated unit tests.
  - `docker` / `prod`: Connects to PostgreSQL 16 + `pgvector`, Redis 7, Apache Kafka, and the Python FastAPI container.
