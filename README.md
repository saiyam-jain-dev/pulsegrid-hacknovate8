# PulseGrid

Offline-first crisis triage, medical SOP search, and relief supply coordination built by Team Baki (Saiyam Jain, Pallavi Singh, and Samyak Jain) for Hacknovate 8.0 (Software, Open Innovation).

## What it solves

Field clinics and emergency responders run into three practical failures when connectivity drops: browser portals stall without mobile data, clinical protocols sit buried inside long PDF manuals, and supply stock is tracked in scattered spreadsheets. PulseGrid keeps triage intake working locally in the browser, syncs records idempotently once a connection returns, searches indexed SOPs with chunk-level citations, and matches supply requests to the nearest stocked hubs.

It runs either as a Docker Compose stack or directly on a single laptop with zero external API keys.

## Stack and repository layout

The web client in `frontend/` uses Next.js 15, React 19, TypeScript, and Tailwind CSS, backed by a `localStorage` queue for offline triage capture.

The core API in `backend/` runs on Java 21 and Spring Boot 4.2.0 with Spring Security (stateless HS256 JWT and role-based access control), Spring Data JPA, and Flyway migrations. In default local mode it starts with an embedded H2 database in PostgreSQL compatibility mode; under the `docker` profile it connects to PostgreSQL 16.

The document worker in `ai-worker/` uses Python 3.13 and FastAPI. It extracts text from PDFs with `pypdf`, splits text on sentence boundaries, builds 256-dimensional token and trigram vectors, and returns ranked citations alongside deterministic structured triage extraction. If the FastAPI worker is unreachable, the Java backend falls back to an in-process sentence scorer over persisted SOP records.

Docker Compose (`docker-compose.yml`) also provisions PostgreSQL 16 (`pgvector`), Redis 7, and Apache Kafka 3.9 alongside the three application services.

For planning and architecture notes, see [the SDLC plan](docs/01-SDLC-PLAN.md) and [the system design document](docs/02-SYSTEM-DESIGN.md).

## Running locally without Docker

Start the Python document worker:

```bash
cd ai-worker
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8001
```

Start the Java backend:

```bash
cd backend
./mvnw spring-boot:run   # On Windows PowerShell: .\mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080`.

Start the Next.js frontend:

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:3000`.

### Seeded demo accounts (`dev` startup)

On an empty database, `DataSeeder` creates three test accounts with password `Pulse@123`:

- `responder@pulsegrid.org` (`RESPONDER`)
- `reviewer@pulsegrid.org` (`REVIEWER`)
- `admin@pulsegrid.org` (`ADMIN`)

## Running with Docker Compose

```bash
cp .env.example .env
docker compose up --build
```

## Running tests and builds

```bash
# Java backend (JUnit 5 + Mockito + SpringBootTest)
cd backend && ./mvnw test

# Python worker (pytest + FastAPI TestClient)
cd ai-worker && python -m pytest -v

# Frontend type-check and production build
cd frontend && npm run typecheck && npm run build
```

## Team Baki contributors

- Saiyam Jain (`saiyam-jain-dev`): Team Lead, Java backend, and RAG architecture
- Pallavi Singh (`plvi-singh`): Frontend UI/UX, Next.js, Tailwind CSS, and offline queue sync
- Samyak Jain: FastAPI worker, testing, and CI/CD

## License

MIT
