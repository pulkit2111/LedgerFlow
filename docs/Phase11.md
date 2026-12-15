# LedgerFlow • Run the full application

## Existing Phase 10 users

Keep the original checkout directory, Compose project name and .env. The original compose.yaml defines PostgreSQL. The new compose.full.yaml extends that same service and uses the same data volume under the same project name. The other services run under this project with separate Kafka and metrics volumes. Your old monitoring and broker data stay in their previous projects. PostgreSQL still holds accounts, journal entries and notifications.

Stop Spring Boot and Vite with Ctrl+C. Stop only the three extra Phase 10 projects from the original project root. PostgreSQL can stay up.

    docker compose -f compose.kafka.yaml stop
    docker compose -f compose.redis.yaml stop
    docker compose -f compose.monitoring.yaml stop

If you originally specified a custom project name with -p, supply the same -p value on every full-stack command. Check docker compose ls first. For a normal installation no project-name argument is required.

## First run from a fresh clone only

Use a current Docker Desktop installation running Linux containers with Compose v2. On a fresh clone with no existing database, create a private .env once. Run this from the project root if Node 24 is installed.

    node scripts/init-env.mjs

Alternatively, use PowerShell and Docker Desktop alone.

    docker run --rm --mount "type=bind,source=$PWD,target=/work" -w /work node:24-alpine node scripts/init-env.mjs

Both options leave an existing file untouched. Do not regenerate credentials for an existing database. Recover the original .env if it is missing. Check git check-ignore .env before committing. Never commit .env or paste its contents into a support request.

## Start, verify and stop

All PowerShell commands run from the folder containing compose.full.yaml.

    docker compose -f compose.full.yaml config --quiet
    docker compose -f compose.full.yaml up -d --build --wait --wait-timeout 300
    docker compose -f compose.full.yaml ps

The first build downloads base images and dependencies. On later launches the up command alone is sufficient. No host Java, Maven or npm process is required. After editing code, rerun the same up command to rebuild. For hot reload use the Phase 10 setup instead.

| Service | Location |
| --- | --- |
| React through Nginx | http://127.0.0.1:5173 |
| Postman API base | http://127.0.0.1:8080/api/v1 |
| Actuator health | http://127.0.0.1:9091/actuator/health |
| Prometheus target | http://127.0.0.1:9090/targets |
| Grafana | http://127.0.0.1:3000 |
| PostgreSQL, Redis, Kafka | 127.0.0.1 on ports 5432, 6379 and 9092 respectively |

Wait for the first two Prometheus scrapes. With Node 24 installed, the following optional check makes read-only requests. It checks the web page, authentication boundary, health, dashboard and Prometheus target.

    node scripts/smoke.mjs

The optional --simulate flag creates a new random account and deposits simulated money. Use it only on a disposable database. It verifies idempotency, ledger entries, Redis MISS/HIT and a Kafka notification. The CI job uses a temporary database for this test.

To stop the full stack while retaining data, run the following.

    docker compose -f compose.full.yaml stop

Avoid down -v on your local project. It deletes persistent volumes. To return to Phase 10, stop the full stack, restart PostgreSQL with docker compose up -d --wait, then follow the existing Kafka, Redis, monitoring, Maven and Vite instructions. If Compose reports unused containers when switching modes, leave the volumes intact.

## What changed

- Multi-stage Dockerfiles build the application and serve it using unprivileged processes. Nginx serves the compiled React site and forwards /api/ requests to Spring Boot. The browser keeps its existing relative URLs.
- Compose connects services using their internal names. The backend connects to postgres, redis and kafka. Kafka advertises a separate internal listener on 29092. Prometheus collects backend:9091 without relying on host.docker.internal.
- Host ports are restricted to loopback. Use only simulated data on a trusted local laptop. This setup provides no public hosting or TLS.
- The only existing Java edit makes the Redis host configurable. The original local default remains 127.0.0.1. No security configuration, payment logic, database migrations or frontend styling changed.

## GitHub Actions

The workflow runs on pushes to main or master, pull requests and manual dispatch in public repositories. It uses standard Ubuntu runners with read-only repository access. To avoid consuming private-repository runner minutes, it skips private repositories. Keep your current repository visibility. Local verification remains available for either visibility.

The job runs Java 21 integration tests, Node 24 tests, a frontend build and a temporary seven-service deployment. It exercises the running application and removes the disposable deployment afterwards. It does not publish images, deploy to a public server or use your local .env. Open GitHub → Actions → LedgerFlow verification after pushing. Enable Actions for the repository if needed.

Equivalent local build checks from the root with the existing developer tools are below.

    mvn -f backend/pom.xml clean verify
    npm.cmd --prefix frontend ci
    node --test frontend/tests/amountWords.test.mjs
    npm.cmd --prefix frontend run build

## Troubleshooting

- Port already allocated — stop any original Phase 10 process on that port and check docker ps. Do not start both modes simultaneously.
- Unexpected empty database — stop and check the original Compose project name and volume before registering or depositing. Use docker volume ls and docker compose ls -a. Never delete or reset the volume to fix a name mismatch.
- Health check timeout — inspect docker compose -f compose.full.yaml ps -a and docker compose -f compose.full.yaml logs --tail 80 backend kafka. Wait for startup and rerun the up command.
- Missing files on a fresh clone — confirm frontend/package-lock.json, public/fonts, the monitoring configuration and all original Compose files are committed. Include the .github and .dockerignore files in the update.
- Missing DB_PASSWORD or JWT_SECRET — check that the original .env is beside compose.full.yaml. Use config --quiet for validation because plain config can print secrets.
