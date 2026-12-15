# Publish a simulated portfolio demo

Use a separate Neon Free database and one Render Free web service. Dockerfile.demo builds React into the Spring Boot JAR. The site and API share the same HTTPS origin. The original seven-container Compose setup remains available for local development and interviews.

## Billing checkpoints

Use only a free workspace with no payment method or paid add-ons. Check existing Render services and usage before continuing. Free web service hours are shared within a workspace. If your existing workspace already has a payment method, or any step requires a card, upgrade or paid instance, stop and keep the demo local. Do not assume a low usage alert prevents charges. Use the generated onrender.com URL. Provider terms can change.

## 1. Prepare the code

Apply the patch and run the local tests. Verify git check-ignore .env and make sure git ls-files .env returns nothing. Review git status --short. Commit the Phase 12 changes including Dockerfile.demo and Dockerfile.demo.dockerignore. Keep secrets, node_modules, target and dist out of Git. Push your reviewed changes before connecting Render.

## 2. Create a separate Neon project

Open https://console.neon.tech and select the Free plan. Choose a region close to the Render service, preferably Singapore if both services offer it. Create a fresh database for simulated users only. In Connect, select the direct connection without pooling for this small deployment. Copy the host, database name, role and password separately. Do not upload the local database or reuse local secrets.

## 3. Configure Render

Open https://dashboard.render.com and choose New → Web Service. Connect your repository. Select Docker, leave the root directory blank, use the repository root as build context and enter ./Dockerfile.demo as the Dockerfile path. Choose the Free instance. Keep the generated URL and disable automatic deployments if you prefer to control build usage. Use / as the HTTP health check path to avoid waking PostgreSQL just for a platform probe. The application also has an overview-only /actuator/health endpoint for manual checks.

Set these values in the Render environment panel. Replace the placeholders and never commit the actual values.

| Key | Value |
| --- | --- |
| DB_URL | jdbc:postgresql://HOST:5432/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory |
| DB_USER | Neon role name |
| DB_PASSWORD | Neon role password |
| JWT_SECRET | A newly generated Base64 value encoding exactly 32 random bytes |
| SPRING_PROFILES_ACTIVE | demo |

Generate the JWT secret locally with Node. Copy the output directly to the secret field and clear the terminal afterwards.

    node -e "console.log(require('node:crypto').randomBytes(32).toString('base64'))"

Use the full Neon hostname in DB_URL. Leave PORT to Render. Do not paste the postgres:// URL in DB_URL. The driver uses a JDBC URL and separate credentials. The demo binds to the platform port. Use only the demo profile. Never expose a management port or enable docs, monitoring, redis or kafka on this service.

## 4. Verify

After deploy, visit the HTTPS URL. Expect a possible cold start. Check /actuator/health for UP, then register a new fictional account with a unique test password. Add ₹100, check its receipt and notification, and sign out. Confirm the private API and Swagger cannot be accessed anonymously. Review usage periodically. Do not run an uptime bot. Pause or delete the demo when no longer needed. Keep local test data separate.

## Tradeoffs

The demo still uses the PostgreSQL ledger, idempotency, risk checks, session controls and inbox. In demo mode, loading notifications processes up to 25 queued events directly from the database. Kafka and the Redis receipt cache and its rate limit are disabled. Login throttling still uses PostgreSQL. The full local stack runs Kafka, Redis, Grafana and Prometheus. A sleeping service can delay the first login. Cloud resource limits may suspend a service. A publicly reachable demo can receive unwanted registrations and bogus simulated transactions. This is a learning project without email verification or production financial controls.

Provider references: https://render.com/docs/free · https://render.com/docs/web-services · https://neon.com/pricing
