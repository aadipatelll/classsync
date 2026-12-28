# ClassSync

[![CI](https://github.com/aadipatelll/classsync/actions/workflows/ci.yml/badge.svg)](https://github.com/aadipatelll/classsync/actions/workflows/ci.yml)

Students import their course schedule from a CSV file, see it on a weekly calendar, edit it, and get a warning when
two courses overlap. They can also paste a screenshot of a course they're thinking of taking to see if it fits. Admins
can see every student and the full import history.

The focus is the backend: transactional background jobs, optimistic locking, a cache that cannot serve stale data,
and tests that prove each of those against real PostgreSQL and Redis.

![Weekly calendar with a time conflict between two Monday courses](docs/screenshot.png)

**Import from image:** paste a screenshot of a course listing, review what was read, and see what it overlaps before
adding it.

![A course read from a screenshot, with a warning that it overlaps a Tuesday course](docs/import-from-image.png)

**Stack:** Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA, PostgreSQL, Flyway, Redis, React,
TypeScript, Vite, Tesseract.js, JUnit 5, Testcontainers, Playwright, Docker Compose, GitHub Actions.

## Architecture

```mermaid
flowchart LR
    Browser["React app"] -->|"HTTPS / JSON + JWT"| Nginx["nginx<br/>static files, reverse proxy"]
    Nginx -->|"/api"| Filters

    subgraph API["Spring Boot API"]
        Filters["Request ID and<br/>JWT security filters"] --> Controllers
        Controllers --> Services["Services<br/>rules and transactions"]
        Services -->|"after commit"| Pool["Import thread pool"]
    end

    Services -->|"courses, users, jobs"| PG[("PostgreSQL")]
    Pool -->|"one transaction per file"| PG
    Services -->|"schedule cache,<br/>login counters"| Redis[("Redis")]
    Flyway["Flyway migrations"] -->|"at startup"| PG
```

What happens during an import:

```mermaid
sequenceDiagram
    participant UI as React
    participant API
    participant DB as PostgreSQL
    participant W as Import worker

    UI->>API: POST /imports (CSV file)
    API->>DB: save job (QUEUED) with the file
    API-->>UI: 202 Accepted + job ID
    API->>W: job ID, after commit
    W->>DB: claim job (QUEUED to RUNNING)
    loop until DONE or FAILED
        UI->>API: GET /imports/{jobId}
        API-->>UI: status
    end
    alt every row is valid
        W->>DB: one transaction: insert courses + mark DONE
    else any row is invalid
        W->>DB: roll back, then save FAILED with row errors
    end
```

## Run it on Windows

You need [Docker Desktop](https://www.docker.com/products/docker-desktop/) (running) and
[Git](https://git-scm.com/download/win). In PowerShell:

```powershell
git clone https://github.com/aadipatelll/classsync.git
cd classsync
docker compose up -d --build --wait
```

| What | Where |
| --- | --- |
| App | http://localhost:5180 |
| Swagger UI | http://localhost:5180/swagger-ui.html |
| Health | http://localhost:5180/actuator/health |

Create a student account in the app, then import the sample file linked under the calendar. The local admin login is
in [`application-dev.yml`](backend/src/main/resources/application-dev.yml).

`docker compose down` stops everything. Add `-v` to delete the data as well.

### Develop without rebuilding containers

Also needs [JDK 21](https://adoptium.net/temurin/releases/?version=21) and [Node.js 24](https://nodejs.org/). Maven is
downloaded by the included wrapper. Use one PowerShell window for each:

```powershell
# 1. API on http://localhost:8080
docker compose up -d --wait postgres redis
docker compose stop backend frontend
cd backend
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

```powershell
# 2. UI on http://localhost:5181, with hot reload
cd frontend
npm install
npm run dev
```

### Behind antivirus or a proxy

Some antivirus programs (Norton, for example) and company proxies re-sign HTTPS traffic with their own root
certificate. Windows trusts it, but Java and Linux containers do not, so downloads fail with `PKIX path building
failed` or `certificate verify failed`. Trust that certificate instead of turning verification off:

- **Maven on Windows:** `$env:MAVEN_OPTS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"`
- **Docker builds:** export the root certificate from `certmgr.msc` as Base-64 to `certs\extra-ca.pem`, then create a
  file named `.env` containing `EXTRA_CA_FILE=./certs/extra-ca.pem`. Both files are ignored by Git, and the certificate
  is a build secret that never ends up in an image.

## Tests

| Command | What it runs |
| --- | --- |
| `cd backend; .\mvnw.cmd test` | Unit tests: CSV validation, conflict calculation, cache outage |
| `cd backend; .\mvnw.cmd verify` | The above plus integration tests on real PostgreSQL and Redis (Testcontainers) |
| `cd frontend; npm test` | Calendar layout and reading course details from OCR text |
| `cd e2e; npm install; npx playwright install chromium; npm test` | Browser tests against the running Compose stack |

CI runs all of them on every push. The tests worth reading first:

- [`ScheduleCacheIT`](backend/src/test/java/com/classsync/course/ScheduleCacheIT.java): stale data is never returned,
  including when a slow reader writes an old copy back into Redis.
- [`ImportIT`](backend/src/test/java/com/classsync/imports/ImportIT.java): a database failure on row 3 removes rows 1
  and 2, and a job cut off by a crash runs again.
- [`CourseIT`](backend/src/test/java/com/classsync/course/CourseIT.java): two editors, one 409.
- [`AccessControlIT`](backend/src/test/java/com/classsync/auth/AccessControlIT.java): 403 on another student's data.
- [`ConflictQueryIT`](backend/src/test/java/com/classsync/course/ConflictQueryIT.java): the SQL agrees with a
  brute-force check on random schedules, and uses its index.

## API

| Method and path | Who | Purpose |
| --- | --- | --- |
| `POST /api/auth/signup`, `POST /api/auth/login` | anyone | Get a JWT. Login allows 10 attempts per minute per IP |
| `GET /api/students/{id}/schedule` | that student, admin | Courses and conflicts |
| `POST /api/students/{id}/courses` | that student, admin | Add a course |
| `POST /api/students/{id}/courses/batch` | that student, admin | Add all meetings of a course, or none |
| `POST /api/students/{id}/conflict-check` | that student, admin | See what a course would overlap, without saving it |
| `PUT`, `DELETE /api/students/{id}/courses/{courseId}?version=` | that student, admin | Edit or delete. 409 if outdated |
| `POST /api/students/{id}/imports` | that student, admin | Upload a CSV. Returns 202 and a job ID |
| `GET /api/students/{id}/imports/{jobId}` | that student, admin | Job status and row errors |
| `GET /api/admin/students`, `GET /api/admin/imports` | admin | Paginated lists |

Every error has the same shape. `code` is stable for programs, `message` is for people, and `requestId` matches the
`X-Request-ID` response header and every log line of that request:

```json
{
  "timestamp": "2026-01-15T10:00:00Z",
  "status": 409,
  "code": "COURSE_CHANGED",
  "message": "This course was changed, please reload.",
  "path": "/api/students/7/courses/42",
  "requestId": "6f0d8a52-3a0e-4f43-9d5c-1f6f8f2f9f0e",
  "fieldErrors": []
}
```

### CSV format

```csv
code,title,day,start_time,end_time,location
CS101,Introduction to Computer Science,MON,09:00,10:30,Hall A
```

One row is one weekly meeting, so a Monday and Wednesday course is two rows. Days can be `MON` or `Monday`. Times use
the 24-hour clock. `location` is optional. The limits are 200 rows and 1 MB.

## Design decisions

**Transactions.** The importer checks every row first so you get all the errors at once, then inserts everything in one
transaction. The checks can't catch everything (the same course could be added in another tab mid-import), so if the
database rejects a row, the whole file rolls back. The job is marked `DONE` in that same transaction.

**Background jobs.** The `import_jobs` table is the queue, and a two-thread pool does the work. I skipped RabbitMQ and
Kafka because they'd be one more service to run for a small job. If the server dies mid-import, the job is still
`RUNNING` but nothing was committed, so it gets requeued on startup. This assumes a single API instance. With more than
one, I'd use `SELECT ... FOR UPDATE SKIP LOCKED` and expiring claims.

**Locking.** Two people rarely edit the same course at once, so I used optimistic locking. The client sends the version
it loaded, which catches edits made while the form was open. Hibernate's `@Version` catches two saves landing at the
same moment. Either way the second save gets a 409.

**Caching.** Deleting the Redis key on every write isn't enough: a slow request can read the old schedule, then write it
back after the delete. So each student has a `schedule_version` in Postgres that goes up in the same transaction as any
change, and a cached schedule is ignored if its version doesn't match. This costs one primary key lookup per read. If
Redis is down, the app reads from Postgres.

**Conflict index.** The conflict query is a self-join on `courses`, backed by an index on
`(student_id, day, start_time)`. Columns compared with `=` go first and the range column goes last. On about 100,000
courses it took the query from about 9 ms to 0.3 ms. Most of that is from `student_id`, since each student only has a
few rows to compare once they're found.

**Import from image.** The text is read in the browser with Tesseract, so there's no paid API and the image is never
uploaded. OCR gets things wrong, so the result is a form you can correct before checking it. It handles one course per
screenshot and ignores term dates, since the app only models one repeating week.

**Auth.** JWTs last an hour and can't be revoked early, so refresh tokens would be the next thing to add. The token is
in `sessionStorage`, which is exposed to XSS, so the app sets a strict Content Security Policy. If Redis is down, the
login rate limiter lets people through instead of locking everyone out.

## Project layout

```
backend/    Spring Boot API: auth, course, imports, admin, common, config
frontend/   React app and its nginx config
e2e/        Playwright tests
```
