# PulseGrid

A field desk can record a supply request while the connection is down. The reviewer sees it after the browser reconnects. Team Baki built this prototype for Hacknovate 8.0, Software, Open Innovation.

Use fictional cases only. The sample procedures are training data. The browser stores pending records as plain text, and the demo includes shared accounts. Keep the services on a trusted development machine.

## Try an outage

1. Start the services below. Sign in as **Demo Responder** and keep the tab open. Select **Simulate outage** or disable the network in browser developer tools.
2. Enter a case ID and field notes. Ask for five units of the default item in Delhi. Save and check the pending list.
3. Restore connectivity. The server acknowledges the original event ID. If the service is still unreachable, the record stays in the queue. Select **Retry sync** when it returns.
4. Sign out and choose **Demo Reviewer**. A hub 4.2 km away has 18 units. It ranks ahead of the closer hub with only three. Look up the sample procedure and mark the case dispatched, then resolved. These actions change case status only.

![A request saved during an outage](docs/images/offline.png)

## Start locally

In separate terminals from the repository root, use Python 3.13, Java 21 and Node.js 22.18 or newer.

```sh
cd ai-worker
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8001
```

```sh
cd backend
./mvnw spring-boot:run
```

In Windows PowerShell use `.\mvnw.cmd spring-boot:run`. The API defaults to port 8080. H2 resets when the API restarts. The document worker holds its search index in memory. If the worker is offline the API can search stored sentences and labels the result as a fallback.

```sh
cd frontend
npm ci
npm run dev
```

Open http://localhost:3000. If that port is occupied, use `npx next dev -p 3105`. Set `NEXT_PUBLIC_API_URL` before starting the frontend to use a different API address.

## Storage and access

A responder sees their own submitted cases. Reviewers and administrators see the shared queue. The API accepts an exact repeat of a request and rejects the same ID with different data or a different user. A queue created by an older build without an account stays untouched. Never clear site storage before pending items have synced.

The optional Compose setup has a PostgreSQL profile. Redis and Kafka are provisioned separately. The demo sends requests over HTTP and ranks passages in memory. It has no offline page reload, stock reservation or clinical validation.

## Checks

Run `python -m pytest -q` in ai-worker, `./mvnw test` in backend and `npm test`, `npm run typecheck` and `npm run build` in frontend.

Saiyam Jain worked on the API and retrieval design, Pallavi Singh on the web interface and offline queue, and Samyak Jain on the worker and tests.

[MIT license](LICENSE)
