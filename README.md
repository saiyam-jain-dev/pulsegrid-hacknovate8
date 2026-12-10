# PulseGrid

**Resilient Offline-First Crisis Triage, Medical SOP Search & Relief Coordination**  
Built by **Team Baki** *(Saiyam Jain, Pallavi Singh, Samyak Jain)* for **Hacknovate 8.0** (*Software — Open Innovation*).

---

## Why PulseGrid?

During disasters, power outages, or hospital surges:
1. **Cloud-only portals stall** when mobile connectivity drops.
2. **Emergency SOPs and patient histories** sit buried inside 40–50 page PDFs.
3. **Supply shortages** get trapped in spreadsheets and chat threads.

**PulseGrid** fixes all three using an open, Docker-portable stack that runs cleanly on cloud infrastructure **or** on a single local laptop inside a field clinic.

---

## Architecture & Tech Stack

- **Frontend:** Next.js, React, TypeScript, Tailwind CSS (offline-ready browser sync queue)
- **Core Backend:** Java 21, Spring Boot 3 (Spring MVC, Spring Security + JWT/RBAC, Spring Data JPA, Flyway, Swagger/OpenAPI)
- **AI & PDF Worker:** Python 3.13, FastAPI (PDF extraction, sentence-aware chunking, cosine/vector RAG with citations & structured JSON output)
- **Data, Queue & Cache (Docker Profile):** PostgreSQL 16 (`pgvector`), Apache Kafka, Redis 7
- **Testing & CI:** JUnit 5, Mockito, pytest, GitHub Actions

See full planning & architecture docs:
- [SDLC Plan](docs/01-SDLC-PLAN.md)
- [System Design Document](docs/02-SYSTEM-DESIGN.md)

---

## Quick Start (Local Mode — Zero Docker Needed)

### 1. Start Python AI Worker
```bash
cd ai-worker
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8001
```

### 2. Start Java Spring Boot Backend
```bash
cd backend
./mvnw spring-boot:run   # On Windows PowerShell: .\mvnw.cmd spring-boot:run
```
API runs at `http://localhost:8080` (Swagger UI at `http://localhost:8080/swagger-ui.html`).

### 3. Start Next.js Frontend
```bash
cd frontend
npm install
npm run dev
```
Open `http://localhost:3000`.

### Demo Accounts (Seeded Automatically in `dev`)
- **Responder:** `responder@pulsegrid.org` / `Pulse@123`
- **Reviewer:** `reviewer@pulsegrid.org` / `Pulse@123`
- **Admin:** `admin@pulsegrid.org` / `Pulse@123`

---

## Full Stack via Docker Compose

```bash
cp .env.example .env
docker compose up --build
```

---

## Running Tests

```bash
# Java Backend
cd backend && ./mvnw test

# Python AI Worker
cd ai-worker && pytest

# Frontend Type-Check & Build
cd frontend && npm run build
```

---

## Team Baki Contributors
- **Saiyam Jain** (`saiyam-jain-dev`) — Team Lead, Java Backend & GenAI Architecture
- **Pallavi Singh** (`plvi-singh`) — Frontend & UI/UX (Next.js, Tailwind CSS, Offline PWA Sync)
- **Samyak Jain** — AI Worker, FastAPI, QA & CI/CD

---

## License
MIT
