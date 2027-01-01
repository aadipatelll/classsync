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
TypeScript, Vite, Tesseract.js, JUnit 5, Testcontainers, Playwright, Docker Compose, GitHub Actions, Kubernetes, Helm,
Prometheus, Grafana, Terraform.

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
- **Kubernetes:** `up.ps1` uses the same file, so the cluster can download images. Norton also re-signs connections to
  the cluster itself, which makes `kubectl` and `helm` fail with `certificate signed by unknown authority`. The scripts
  then run both in a container instead. Use `.\scripts\kubectl.ps1` in place of `kubectl`.
- **Terraform:** `validate` fails with `Plugin did not respond` for the same reason. Run it in a container, or leave it
  to CI.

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
`RUNNING` but nothing was committed, so it can safely run again. With several API replicas, the problem is telling a dead
worker from a busy one. A worker keeps a row lock for as long as its import runs, and Postgres drops the lock if the
worker dies. Every 30 seconds each replica requeues `RUNNING` jobs it can lock, and `SKIP LOCKED` passes over the rest.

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

## Infrastructure

The same app on Kubernetes, with monitoring and alerts. Everything here runs on your own computer for free.

```mermaid
flowchart TB
    User["Browser"] -->|"localhost:8088"| Ingress["Traefik Ingress"]

    subgraph kind["kind cluster"]
        Ingress -->|"/"| FE["frontend<br/>1 pod"]
        Ingress -->|"/api"| BE["backend<br/>2 pods"]
        subgraph app["namespace: classsync"]
            FE
            BE --> PG[("PostgreSQL<br/>StatefulSet + disk")]
            BE --> RD[("Redis<br/>no disk")]
            CFG["ConfigMap + Secret"] -.->|"environment"| BE
        end
        subgraph mon["namespace: monitoring"]
            PR["Prometheus"] --> GR["Grafana"]
            PR --> AM["Alertmanager"]
        end
        PR -->|"reads /actuator/prometheus<br/>every 10 s"| BE
    end
```

<!-- Grafana screenshot goes here: docs/grafana.png -->

### Run it on Windows

About 4 GB of free memory is needed. In PowerShell:

```powershell
winget install Docker.DockerDesktop Git.Git Kubernetes.kind Kubernetes.kubectl Helm.Helm Hashicorp.Terraform
```

Start Docker Desktop, open a new PowerShell window in the project folder, then:

```powershell
.\scripts\up.ps1             # create the cluster and install or update everything
.\scripts\smoke-test.ps1     # check it from the outside
.\scripts\load-test.ps1 5m   # send traffic, so the dashboard has data
.\scripts\down.ps1           # delete the cluster and its data
```

If Windows says that running scripts is disabled, run `Set-ExecutionPolicy -Scope Process RemoteSigned` first. It only
affects that window. The `.ps1` files run the `.sh` files with the Bash that comes with Git, so WSL is not needed.

| What | Where |
| --- | --- |
| App | http://localhost:8088 |
| Dashboard | http://grafana.localhost:8088/d/classsync |
| Alerts | http://prometheus.localhost:8088/alerts |

To install or upgrade only the app, use Helm directly. `values.yaml` is for kind, and
[`values-prod.yaml`](deploy/helm/classsync/values-prod.yaml) is for a real cluster with a managed database:

```powershell
helm upgrade --install classsync deploy/helm/classsync -n classsync --create-namespace
```

### Probes

| Probe | Question | If it fails |
| --- | --- | --- |
| Startup | Has it finished booting? | Keep waiting, up to 2 minutes |
| Readiness | Should it get traffic? | Take the pod out of the Service, but leave it running |
| Liveness | Is it stuck? | Restart the container |

Liveness doesn't check Postgres or Redis. If it did, a database outage would restart every healthy pod, which fixes
nothing and makes recovery slower.

### Alerts

The rules are in [`alerts.yaml`](deploy/helm/classsync/files/alerts.yaml) and have
[unit tests](deploy/monitoring/tests/alerts.test.yaml). I picked the thresholds for a small app. With real traffic,
I'd adjust them to what is normal.

| Alert | Fires when | Why this threshold |
| --- | --- | --- |
| `ClassSyncHighErrorRate` | over 5% of requests are 5xx for 2 minutes | Normal is 0%. 5% means real users are affected, and 2 minutes skips a short blip. Ignored below 0.1 requests per second, where one failure is a big percentage |
| `ClassSyncHighLatency` | p95 is over 500 ms for 5 minutes | Reads normally take a few milliseconds, and half a second is where the calendar starts to feel slow. Slow is less urgent than broken, so it waits longer |
| `ClassSyncImportFailed` | any import fails in the last 10 minutes | Should never happen, so one is enough. Files with mistakes in them don't count, because only the user can fix those |
| `ClassSyncBackendRestarting` | more than 2 restarts in 15 minutes | One restart can be a one-off. Three is a loop |

[`docs/runbook.md`](docs/runbook.md) has three failure drills with what really happened.

### AWS

[`infra/terraform`](infra/terraform) describes how this would run on AWS: a VPC over two zones, EKS, RDS for PostgreSQL,
ElastiCache for Redis and ECR. It has **never been applied**, because that would cost money. CI checks it with
`terraform fmt`, `validate` and `tflint`.

### CI/CD

Every push also lints the chart, tests the alert rules, checks the Terraform, and installs everything on a new kind
cluster with the same `up.sh`. On `main`, if all of that passes, the images go to GitHub Container Registry tagged with
the commit.

## Project layout

```
backend/    Spring Boot API: auth, course, imports, admin, common, config
frontend/   React app and its nginx config
e2e/        Playwright tests
deploy/     Helm chart, kind and monitoring settings, alert tests
infra/      Terraform for AWS
scripts/    Create and delete the cluster, load test, failure drills
docs/       Runbook and screenshots
```
