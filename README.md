# LedgerFlow · Phase 1

Java 21 • Spring Boot • Spring Security • PostgreSQL • JPA • Flyway

This is a local learning project for simulated INR. The first milestone covers registration, login, profile lookup and wallet lookup. There is no money movement yet.

## Run on Windows

Install JDK 21 and Maven 3.9. Open PowerShell in the folder containing pom.xml. Run as a normal user. Tests start their own temporary PostgreSQL instance and need no Docker or environment variables.

```powershell
mvn clean verify
```

For the API, start Docker Desktop with Linux containers. Pick a local database password and keep it for future runs because the database volume persists. These commands create a fresh signing key each session, invalidating older tokens.

```powershell
$env:DB_PASSWORD = Read-Host 'Choose a local database password'
$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($key)
docker compose up -d --wait
java -jar target/ledgerflow-0.1.0.jar
```

Alternatively, use an existing PostgreSQL database. Set DB_URL to the JDBC URL, DB_USER and DB_PASSWORD to the database credentials, and JWT_SECRET as above. Skip the Docker command. The database user needs schema creation privileges for Flyway.

## Try the API

In a second PowerShell window, run the following with sample credentials. On later runs skip registration for an existing email.

```powershell
$base = 'http://127.0.0.1:8080/api/v1'
$body = @{email='pulkit@example.org'; password='demo-password-123'} | ConvertTo-Json
Invoke-RestMethod "$base/auth/register" -Method Post -ContentType application/json -Body $body
$login = Invoke-RestMethod "$base/auth/login" -Method Post -ContentType application/json -Body $body
$headers = @{Authorization="Bearer $($login.accessToken)"}
Invoke-RestMethod "$base/accounts/me" -Headers $headers
Invoke-RestMethod "$base/wallets/me" -Headers $headers
```

Expect an account ID, then a separate wallet ID, INR and balancePaise of 0. Tokens last 15 minutes. Repeat login to get another one. Stop Java with Ctrl+C and run `docker compose down` in the first window to stop PostgreSQL.

## Follow one registration

1. AccountController validates email and password length (12–128 characters).
2. AccountService normalizes the email and hashes the password with salted PBKDF2. PostgreSQL enforces uniqueness even when requests race. Duplicate emails return HTTP 409.
3. WalletService.open requires the existing registration transaction. If the wallet insert fails, PostgreSQL rolls back the account too. RegistrationTest demonstrates this with a temporary constraint.
4. Login returns a signed JWT. Both GET endpoints use its subject as the account ID. Missing or invalid tokens return HTTP 401.

## Next milestone

Introduce a journal with balanced debit and credit entries. Record each simulated deposit against a funding account. For a ₹500 transfer, debit Pulkit’s wallet liability and credit Rahul’s by 50,000 paise each. Commit both entries, balance changes and an outbox row together. Add retry protection and concurrent spending tests before exposing payments beyond local development.

Profile editing, password recovery, token revocation, rate limiting, refunds, reconciliation, Kafka, Redis, the dashboard and deployment remain future work. Use test credentials and simulated funds only.
