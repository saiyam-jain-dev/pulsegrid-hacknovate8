# PulseGrid SDLC plan

This document tracks the requirements, implementation milestones, testing approach, and technical risks for PulseGrid at Hacknovate 8.0 (Software, Open Innovation) by Team Baki: Saiyam Jain (Lead, Backend and RAG), Pallavi Singh (Frontend and UI/UX), and Samyak Jain (FastAPI, QA, and CI/CD).

## 1. Requirements and scope

### Functional requirements

1. Authentication and role-based access (`FR-1`): users register or sign in via `/api/auth/login` to obtain a signed HS256 JWT and role (`RESPONDER`, `REVIEWER`, or `ADMIN`). Public signups always receive `RESPONDER`. Only `REVIEWER` and `ADMIN` can update triage dispatch status or add/update hub stock.
2. Offline triage intake and idempotent sync (`FR-2`): field responders log `patientName`, `symptoms`, `severity`, `neededItem`, `quantity`, `location`, and a client-generated `clientEventId`. When offline or when the backend cannot be reached, entries stay in `window.localStorage` and flush automatically once connectivity returns. The backend enforces uniqueness on `client_event_id` so retries return the existing record (`200 OK` with `idempotentReplay: true`) instead of inserting duplicates.
3. SOP ingestion and cited RAG queries (`FR-3`): staff upload emergency protocols as text or PDF. The FastAPI worker extracts text, chunks on sentence boundaries, computes 256-dimensional vectors, and returns the top matching chunks with document title, chunk index, score, and a structured triage summary. Queries with no match above threshold return `"No matching protocol found in uploaded documents."` and `grounded: false`.
4. Relief hub inventory matching (`FR-4`): hubs store stock counts and distances for items such as `oxygen_cylinders`, `insulin_vials`, `oral_rehydration_salts`, `blood_units`, and `antibiotics`. The matcher filters positive stock and sorts full-fill hubs ahead of partial-fill hubs by shortest distance.

### Non-functional requirements

- Offline survival (`NFR-1`): triage capture and queuing work in the browser while offline, and SOP queries fall back to local Java sentence scoring if the Python worker is down.
- Portability (`NFR-2`): `docker compose up --build` starts the full multi-container setup, while the default local `dev` profile runs with embedded H2 and deterministic offline embeddings requiring no external keys.
- Security (`NFR-3`): passwords are hashed with BCrypt, JWTs use HMAC-SHA256 from `JWT_SECRET`, DTO inputs are validated with Jakarta Bean Validation, and no secrets are committed to Git.
- Maintainability (`NFR-4`): Flyway manages SQL schema migrations, `@RestControllerAdvice` formats validation and authorization errors as JSON, and GitHub Actions runs tests on every push and pull request.

## 2. System design reference

Database tables (`users`, `triage_cases`, `relief_hubs`, `sop_documents`), offline sync sequence, RAG scoring rules, and REST endpoints are specified in [02-SYSTEM-DESIGN.md](02-SYSTEM-DESIGN.md).

## 3. Implementation milestones

| Milestone | Owner | Deliverables | Verification gate |
| :--- | :--- | :--- | :--- |
| M1: Foundation and docs | All | SDLC and system design docs, `.gitignore`, `.env.example`, Docker Compose | Repository initialized with CI workflow |
| M2: Java backend core | Saiyam | Spring Boot 4.2 REST APIs, JWT + RBAC, Flyway schema, idempotent triage, hub matcher | `./mvnw test` passes JUnit 5, Mockito, and MockMvc tests |
| M3: Python PDF worker | Samyak | FastAPI `/ingest`, `/ingest-pdf`, and `/query`, sentence chunker, cosine RAG, JSON triage extractor | `pytest` passes ingestion, ranking, and refusal tests |
| M4: Offline-first frontend | Pallavi | Next.js + Tailwind UI, `localStorage` queue, triage board, SOP assistant, hub matcher | `tsc --noEmit` and `npm run build` pass cleanly |
| M5: Integration and demo | All | End-to-end verification across services and Hacknovate submission | Pipeline green on `main` |

## 4. Testing strategy

Backend unit and integration tests use JUnit 5, Mockito, and Spring MockMvc to verify idempotent triage creation, JWT authentication and role checks (`401` and `403`), hub upsert and ranking order, local RAG fallback behavior, and N+1-free `JOIN FETCH` triage queries.

AI worker tests use `pytest` and FastAPI `TestClient` to verify sentence-boundary and unpunctuated block chunking, PDF error handling, document re-indexing, structured triage extraction, and refusal on ungrounded queries.

Frontend verification runs TypeScript type-checking (`tsc --noEmit`) and production compilation (`next build`).

GitHub Actions (`.github/workflows/ci.yml`) runs all three checks on every push and pull request to `main`.

## 5. Risk register

| Risk | Impact | Mitigation |
| :--- | :--- | :--- |
| Connection drops during field triage | High | Browser `localStorage` queue (`pulsegrid_offline_triage_queue`) with automatic flush and unique `clientEventId` sync |
| Duplicate triage rows on client retry | High | Pre-insert lookup plus `UNIQUE` constraint on `triage_cases.client_event_id` |
| Hallucinated medical dosage or severity | High | Strict retrieval threshold (`0.16` in FastAPI, `0.2` in Java fallback), explicit refusal when ungrounded, and sentence-level citation excerpts |
| Large or malformed PDF upload fails | Medium | Offloaded parsing to FastAPI `pypdf` worker with HTTP `400` handling on empty or unreadable PDFs |
| Evaluator lacks Docker or LLM API keys | Medium | Default local mode uses embedded H2 and deterministic offline vector embeddings out of the box |
