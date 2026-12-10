# PulseGrid — Software Development Life Cycle (SDLC) Plan

**Event:** Hacknovate 8.0 (*Build Beyond Collapse – Engineer the Future*)  
**Team:** Team Baki — Saiyam Jain (Lead / Backend & GenAI), Pallavi Singh (Frontend & UI/UX), Samyak Jain (FastAPI, QA & CI/CD)  
**Category:** Software | **Theme:** Open Innovation

---

## 1. Phase 1: Requirement Analysis & Scoping

### 1.1 Functional Requirements
1. **Authentication & Role-Based Access Control (FR-1):**
   - Users register and authenticate via `/api/auth/login` receiving a signed JWT token and role (`RESPONDER`, `REVIEWER`, `ADMIN`).
   - Only `REVIEWER` and `ADMIN` roles can approve, triage-escalate, or dispatch relief inventory.
2. **Offline-Capable Triage Intake & Idempotent Sync (FR-2):**
   - Field responders can record patient triage cases (`patientName`, `symptoms`, `severity`, `neededItem`, `quantity`, `location`, `clientEventId`) even when offline.
   - Records persist locally in the browser and automatically flush to the backend when connectivity resumes.
   - Backend enforces **idempotency** via unique `clientEventId` so retries or Kafka redeliveries never create duplicate records.
3. **SOP Document Ingestion & Cited RAG Q&A (FR-3):**
   - Staff can upload emergency SOPs, medical dosage manuals, or claim/intake PDFs.
   - Text is extracted, chunked, embedded, and stored in PostgreSQL (`pgvector` in production; embedded cosine fallback in local dev).
   - Reviewers query documents in natural language and receive **source-cited answers** plus **structured JSON triage extraction**.
4. **Live Hub Inventory & Nearest Stock Matching (FR-4):**
   - Clinics and warehouses register supply stock (`oxygen`, `insulin`, `blood_units`, `antibiotics`, `beds`).
   - Matching service pairs active shortages against stocked hubs ordered by availability and distance/priority.

### 1.2 Non-Functional Requirements
- **Resilience / Offline Survival (NFR-1):** Core UI works in offline/flaky browser states; heavy PDF processing runs asynchronously without blocking HTTP uploads.
- **Portability (NFR-2):** Entire multi-service stack boots via a single `docker compose up` command, with a lightweight local-dev profile requiring zero external cloud dependencies.
- **Security (NFR-3):** Passwords hashed with BCrypt; stateless JWT validation (`HS256`); `@Valid` input validation; zero secrets committed to Git.
- **Observability & Maintainability (NFR-4):** Structured SLF4J request logging, centralized `@RestControllerAdvice` error handling, Flyway SQL migrations, Swagger/OpenAPI docs, and automated CI test checks.

---

## 2. Phase 2: System Design & Architecture
Detailed in [02-SYSTEM-DESIGN.md](02-SYSTEM-DESIGN.md):
- Data model & Flyway SQL schema (`users`, `triage_cases`, `relief_hubs`, `sop_documents`, `sop_chunks`)
- Offline sync & Kafka idempotency sequence
- RAG chunking, embedding, and JSON extraction contract
- REST API specifications & role matrix

---

## 3. Phase 3: Implementation Plan (Incremental Milestones)

| Sprint / Milestone | Owner | Deliverables | Acceptance Gate |
| :--- | :--- | :--- | :--- |
| **M1: Foundation & Docs** | All | SDLC + System Design docs, GitHub repo, `.gitignore`, `.env.example`, Docker Compose | Repo initialized & CI workflow added |
| **M2: Java Backend Core** | Saiyam | Spring Boot 3 REST APIs, JWT + RBAC, Flyway schema, Idempotent Triage, Hub Matcher | `mvnw test` passes JUnit 5 + Mockito suite |
| **M3: AI PDF Worker** | Samyak | FastAPI `/ingest` & `/query`, sentence-aware chunker, cosine RAG + JSON extractor | `pytest` passes ingestion, search & citation tests |
| **M4: Offline-First Frontend** | Pallavi | Next.js + Tailwind UI, offline browser queue, Triage board, AI SOP Chat, Hub matcher | `npm run build` succeeds with zero TypeScript errors |
| **M5: Integration & Demo** | All | End-to-end local verification, Swagger docs, demo script & Hacknovate submission | Full pipeline verified & pushed to `main` |

---

## 4. Phase 4: Testing Strategy
- **Backend Unit & Web Layer Tests:** JUnit 5 + Mockito tests covering idempotent triage creation, JWT/RBAC authorization (`401`/`403`), hub matching sort order, and N+1-free query paths.
- **AI Worker Tests:** `pytest` + FastAPI `TestClient` verifying PDF/text chunking, similarity ranking, empty-context refusal (no hallucination), and structured JSON schema output.
- **Frontend Verification:** TypeScript type-check (`tsc --noEmit`) + production `next build`.
- **CI/CD Automation:** GitHub Actions workflow running backend, AI worker, and frontend checks on every push and pull request.

---

## 5. Phase 5: Risk Register & Mitigations

| Risk | Impact | Mitigation |
| :--- | :--- | :--- |
| Internet drops during field triage | High | Browser `localStorage`/IndexedDB queue + idempotent `clientEventId` sync |
| Duplicate records on retry / Kafka replay | High | Unique DB constraint on `client_event_id` + pre-insert idempotency check |
| LLM hallucinates medical dosage/coverage | High | Strict prompt grounding in top-K retrieved chunks + mandatory source citations |
| Heavy 50-page PDF blocks upload API | Medium | Offload PDF parsing/chunking to async Kafka + FastAPI worker + Redis status |
| Judge / evaluator lacks Docker or API keys | Medium | Built-in local dev profile (H2 + deterministic offline embeddings) works out of the box |
