# Deploy LedgerFlow on Render

Use this setup for a portfolio demo with fictional accounts and simulated INR. A single Render web service serves the React build and Spring Boot API at the same HTTPS address. Neon PostgreSQL stores wallets, journal entries, sessions, the outbox and notifications. Upstash Redis caches receipt entries and limits repeated reads. Aiven Kafka carries transaction IDs to the notification consumer. The existing local Docker Compose setup still works.

## 1. Get the code ready

Use the repository root, where `render.yaml` and `Dockerfile.demo` appear together. Use Java 21, Maven 3.9 and Node 24. Run each line in PowerShell and stop on an error.

```powershell
mvn -B -ntp -f backend/pom.xml clean verify
Push-Location frontend
npm.cmd ci --no-audit --no-fund
node --test tests/amountWords.test.mjs
npm.cmd run build
Pop-Location
git diff --check
git status --short
git ls-files -- ".env" "*.pem" "*.cert" "*.key" "*.p12" "*.jks"
```

The last command should print nothing. Keep all credentials outside the repository. Review, commit and push the changes to the branch you will deploy. Render builds from GitHub and cannot see uncommitted changes.

## 2. Prepare the services

Select each provider's **Free** option. Review current usage, especially any other apps sharing your Upstash quota or Render workspace. Skip paid trials, billing upgrades and payment details for this setup. A public demo uses real provider resources even when payments are simulated.

### Neon PostgreSQL

1. Create a separate Free project in the [Neon console](https://console.neon.tech). Use Singapore if available to match the Render region. Use an empty database. Flyway creates the tables at startup.
2. In **Connect**, turn pooling off. Copy the direct hostname, database name, role and password separately. Use the full host without a URL scheme. The role must be able to create tables in the database.
3. Build the JDBC value in the table below. Replace HOST and DATABASE. Keep the password in its own field. Do not import your local test database.

### Upstash Redis

Open the [Upstash console](https://console.upstash.com). If your free Redis slot is already occupied, reuse that database only when it is appropriate for both apps to share capacity. [Upstash terms](https://upstash.com/trust/terms) allow one free account per person or legal entity and require individual logins. A different email does not provide another allowance for the same person. If an eligible collaborator owns the database, the owner can configure app access without sharing a console login.

In **Connect → TCP**, find the TLS hostname, port, username and write-capable password. The Java client uses Redis over TLS. Keep HTTP REST URLs and read-only credentials out of these fields.

The application uses `ledgerflow:demo:v1:*` for both cache entries and read counters. A prefix prevents accidental collisions. Both apps still share quotas, and a prefix alone provides no access control. For a shared database use a dedicated [Redis ACL user](https://upstash.com/docs/redis/features/security) restricted to this prefix. The client uses GET, SETEX, EVAL, INCR, EXPIRE, TTL and PING. Leave the other project's users and keys untouched. If separate credentials are unavailable and sharing is inappropriate, use the Redis-free profile below until you have an authorized database.

### Aiven Apache Kafka

1. Open the [Aiven console](https://console.aiven.io). In your project select **Services → Create service → Apache Kafka → Free**. Review the monthly price of $0. Pick the closest available region group. The provider determines the exact location.
2. Once running, create the topic **ledgerflow.payments.v1** in **Topics**. Keep the free tier's two partitions and service defaults. This project needs one topic. Use a dedicated user with read and write access to the topic and access to consumer group `ledgerflow-inbox-v1`.
3. In the service connection details select **Client certificate**. Copy the Kafka TLS host and port in the form `HOST:PORT`. Download the CA certificate, service certificate and private key. Store them outside the repository. The application reads PEM text and verifies the broker hostname.
4. Ensure the private key starts with `-----BEGIN PRIVATE KEY-----` (PKCS#8). If it starts with `-----BEGIN RSA PRIVATE KEY-----` or `-----BEGIN EC PRIVATE KEY-----`, convert it locally in the private download directory. Use the contents of the converted file as the Render secret named `service.key`. Keep the original and converted key private.

```powershell
openssl pkcs8 -topk8 -nocrypt -in service.key -out service-pkcs8.key
```

Aiven may turn off an idle free cluster, including a new cluster with no initial traffic. Check its status and power it on in the console before a demo. Verify the integration soon after creating it.

## 3. Set the Render secrets

In the [Render dashboard](https://dashboard.render.com), open **Environment Groups** and create a new group called **ledgerflow-cloud** in the target workspace. Keep this group exclusive to LedgerFlow. Enter these values directly in Render. Never paste credentials into chat, Git, frontend settings, screenshots or build arguments.

| Environment variable | Value |
| --- | --- |
| DB_URL | `jdbc:postgresql://HOST:5432/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` |
| DB_USER | Neon role |
| DB_PASSWORD | Neon password as shown by Neon |
| UPSTASH_HOST | Redis TCP hostname only |
| UPSTASH_PORT | Redis TCP port shown in the console |
| UPSTASH_USER | Redis ACL username, or `default` for a dedicated database using its standard credentials |
| UPSTASH_PASSWORD | Redis TCP password for that user |
| AIVEN_BOOTSTRAP | Kafka TLS endpoint in `HOST:PORT` format |

In the same group, add the following three **Secret Files**. Paste the complete PEM text including headers, line breaks and footers. Preserve the filenames exactly.

| Render filename | Contents |
| --- | --- |
| ca.pem | Aiven CA certificate |
| service.cert | Aiven client certificate |
| service.key | Matching unencrypted PKCS#8 client key |

Render mounts these under `/etc/secrets/`. The Blueprint sets the Spring profiles, generates a 32-byte Base64 JWT signing key and uses the platform port. Omit JWT_SECRET, PORT and SPRING_PROFILES_ACTIVE from the group.

## 4. Deploy one service

In Render select **New → Blueprint**, authorize the LedgerFlow repository and choose the branch with your changes. Keep `render.yaml` at the repository root. Review the preview before deploying. Expect one Free Docker web service in Singapore, no paid database and no separate worker. If the service name is already in use, change `name` in the YAML to a unique name and commit that change first. If you already have a Render service for this app, update it instead of creating a duplicate.

For an existing service, use the repository root, Docker runtime, `./Dockerfile.demo`, Free instance and health path `/`. Link the environment group and set `SPRING_PROFILES_ACTIVE=demo,kafka,aiven,upstash` directly on the service. For manual configuration, generate a new JWT_SECRET locally with the following command and copy it straight to Render. The Blueprint already generates this value for new deployments.

```powershell
node -e "console.log(require('node:crypto').randomBytes(32).toString('base64'))"
```

Use the assigned HTTPS URL. The Blueprint disables automatic code deployments. After later pushes, deploy the reviewed commit manually. Keep the docs and monitoring profiles local.

## 5. Verify the deployed app

From the repository root replace the example URL with your Render URL. The first command checks the page, a protected endpoint and application health. The second creates a fictional account and a simulated ₹100 deposit. That test account and its records remain in the demo database. It signs out after testing.

```powershell
node scripts/check-cloud.mjs https://YOUR-SERVICE.onrender.com
node scripts/check-cloud.mjs https://YOUR-SERVICE.onrender.com --simulate
```

Expect one deposit after replaying the same request, a balance of 10,000 paise, a Redis MISS followed by HIT, and one Kafka notification for the same transaction. Health alone cannot confirm Kafka or Redis. The simulated check expects the complete four-provider setup.

| Observation | What to check |
| --- | --- |
| Cold start or transient loading page | Allow Render to start, then rerun the first command. |
| Flyway or database connection error | Check the full direct Neon hostname, JDBC syntax, role and password. Keep certificate validation on. |
| Cache BYPASS | Check the Upstash TCP credentials, ACL permissions and remaining quota. PostgreSQL still serves authorized reads. The Redis read limit pauses during an outage. |
| Alert missing | Check Aiven power, the exact topic name, TLS port, three PEM files and group permissions. Look for a partition assignment in Render logs. Avoid repeating a payment to obtain an alert. |
| Application fails before startup | Confirm the environment group is linked and the three secret files have the exact names above. |

The authenticated inbox response identifies its configured delivery path in `delivery`. With Kafka enabled, the producer checks the PostgreSQL outbox every five seconds while the process runs. A broker outage delays alerts. Committed payments remain in PostgreSQL and pending events retry when the app and broker are running. Duplicate events cannot post funds.

### Optional reduced configurations

Change the profile value in the Blueprint and sync the change, or edit the service setting for a manual deployment. Keep the order shown. Omit unused provider settings.

| Spring profiles | Behavior |
| --- | --- |
| `demo,kafka,aiven,upstash` | Full setup |
| `demo,kafka,aiven` | PostgreSQL receipts and Kafka notifications |
| `demo,upstash` | Redis caching and direct inbox delivery from PostgreSQL |
| `demo` | Only Render and Neon. Opening the inbox processes pending rows directly. |

## Free plan limits

Render can sleep after 15 minutes without incoming traffic. Its free hours, build minutes and bandwidth are shared or metered by workspace. While the app runs, outbox polling can keep Neon active. Watch database compute and Redis command usage, avoid uptime bots, and suspend the demo when you finish testing. Kafka's short retention is for message delivery. PostgreSQL holds the ledger.

Check the current [Render Free limits](https://render.com/docs/free), [Render secret files](https://render.com/docs/configure-environment-variables), [Neon pricing](https://neon.com/pricing), [Upstash pricing](https://upstash.com/pricing/redis), [Aiven Free limits](https://aiven.io/docs/products/kafka/free-tier/kafka-free-tier) and [Java client connection instructions](https://aiven.io/docs/products/kafka/howto/connect-with-java).
