# ClassSync

[![CI](https://github.com/aadipatelll/classsync/actions/workflows/ci.yml/badge.svg)](https://github.com/aadipatelll/classsync/actions/workflows/ci.yml)

Students import their course schedule from a CSV file, see it on a weekly calendar, edit it, and get a warning when
two courses overlap. Admins can see every student and the full import history.

The focus is the backend: transactional background jobs, optimistic locking, a cache that cannot serve stale data,
and tests that prove each of those against real PostgreSQL and Redis.

<!-- Screenshot: replace docs/screenshot.png to update this image. -->
![Weekly calendar with a time conflict between two Monday courses](docs/screenshot.png)

**Stack:** Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA, PostgreSQL, Flyway, Redis, React,
TypeScript, Vite, JUnit 5, Testcontainers, Playwright, Docker Compose, GitHub Actions.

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
| `cd frontend; npm test` | Calendar layout |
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

### Transactions: a bad file changes nothing

The importer checks every row first, so the student gets all problems in one report instead of one per attempt. Then
all inserts run in **one transaction**. The checks alone are not enough, because the database can still refuse a row
that looked fine, for example if the same course was added in another tab a moment earlier. The transaction covers that.

The job's `DONE` status is saved **in the same transaction** as the courses, so the two can never disagree. A failure is
saved in a second transaction, because the first has just been rolled back.

### Background jobs: a database table and a small thread pool

An upload saves the file and a `QUEUED` row, then returns `202`. A pool of two threads does the work.

- **The table is the queue.** The pool only holds job IDs, so a restart loses nothing.
- **Work starts after commit.** Otherwise a worker could look for a row that is not visible yet.
- **Claiming is one atomic update** (`... SET status = 'RUNNING' WHERE id = ? AND status = 'QUEUED'`), so handing the
  same job over twice is harmless.
- **Crash recovery is safe.** A job still `RUNNING` at startup has committed nothing, since `DONE` commits with its
  data. It goes back to `QUEUED`.

*Alternative:* RabbitMQ or Kafka. They suit many workers or many consumers, but here they would add a service to run
and a new problem: keeping a message and a database row consistent.

*Limit:* recovery assumes one API instance, because a starting instance would requeue jobs that another is running.
With several instances I would give each claim an expiry time, or claim with `SELECT ... FOR UPDATE SKIP LOCKED`.

### Locking: optimistic, with a version number

Two people rarely edit the same course at the same moment, so making everybody wait for a lock would cost more than it
saves. A pessimistic lock would also have to stay open while somebody thinks about a form. Instead each course has a
version, and there are two checks:

1. **The client sends the version it loaded**, and the service compares it. This catches an edit made while the form was
   open. `@Version` cannot, because the server has only just read the newest row.
2. **Hibernate's `@Version`** adds `AND version = ?` to the `UPDATE`. This catches two saves that both pass the first
   check at the same instant.

Both return `409`, and the UI asks the user to reload. It never retries by itself, since that would silently overwrite
the other person's change.

### Caching: Redis, checked against a version in PostgreSQL

Clearing a cache entry on every write is not enough:

1. A slow reader loads the old schedule from the database.
2. A writer commits a change and clears the cache.
3. The slow reader saves its old copy. Everyone now sees stale data until it expires.

So each student has a `schedule_version` that increases **in the same transaction** as any change to their courses.
Cached schedules carry the version they were read at, and one with a different version is ignored. The key is still
deleted after each commit, but that only frees memory. Correctness does not depend on it, or on Redis being up: if
Redis fails, the app reads from PostgreSQL.

*Cost:* each read does one primary-key lookup to get the version. In return, a hit skips loading the courses and the
conflict query.

### The conflict query and its index

Of two overlapping courses, one starts first, and the other starts before it ends. That is the join:

```sql
SELECT a.id, b.id
FROM courses a
JOIN courses b
  ON b.student_id = a.student_id
 AND b.day = a.day
 AND b.start_time >= a.start_time
 AND b.start_time < a.end_time
 AND (b.start_time > a.start_time OR b.id > a.id)  -- tie-break, so each pair appears once
WHERE a.student_id = ?
```

The index is `(student_id, day, start_time)`. Column order matters in a B-tree: the columns compared with `=` come
first, and the one compared with a range comes last. All rows for one student and day are then next to each other,
sorted by start time.

I measured it with `EXPLAIN ANALYZE` on about 100,000 courses, for a student with 20:

| | Plan | Time |
| --- | --- | --- |
| Without an index | Reads the whole table twice | about 9 ms |
| With the index | Reads only that student's rows | about 0.3 ms |

Nearly all of that gain comes from the first column. With so few rows per student, PostgreSQL prefers to fetch them all
and join them in memory rather than use `day` and `start_time` to search. Those two columns match the join and would
matter more for much denser schedules, but at this size they are not what makes it fast.

### Security

- **Ownership is checked twice.** [`@CanAccessStudent`](backend/src/main/java/com/classsync/auth/CanAccessStudent.java)
  compares the URL with the token and returns 403. Queries also filter by student, so another student's course ID under
  your own URL is a 404.
- **Endpoints need a login by default.** Public ones are listed explicitly.
- **Tokens last one hour and cannot be revoked early.** That is the price of not looking up a session on each request.
  Refresh tokens would be the next step.
- **The token is in `sessionStorage`**, which a script injected into the page could read. A strict Content Security
  Policy reduces that risk. An `HttpOnly` cookie would remove it, but then needs CSRF protection.
- **Login limiting counts attempts per IP in Redis**, shared by all instances. If Redis is down, logins are still
  allowed: I chose availability there, and BCrypt keeps guessing slow.

## Project layout

```
backend/    Spring Boot API: auth, course, imports, admin, common, config
frontend/   React app and its nginx config
e2e/        Playwright tests
```
