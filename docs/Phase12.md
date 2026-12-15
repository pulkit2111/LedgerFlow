# Session security and developer tools

## Session lifecycle

Each login returns accessToken, tokenType, expiresIn and refreshToken. The signed access token lasts 15 minutes. The random refresh token rotates after every use. The original session expires after eight hours regardless of activity. PostgreSQL holds keyed token digests, session status and expiry. A reused refresh token revokes its session. Protected API requests check session status in PostgreSQL, which adds a database lookup even on a Redis receipt cache hit.

The React client keeps its access token in memory and a random tab identifier in sessionStorage. A Secure, HttpOnly, SameSite=Strict cookie scoped to the authentication endpoints carries the rotating refresh token. Reloading the same tab restores the dashboard within the existing eight-hour session. Browser requests use X-LedgerFlow: browser and refresh and logout include X-LF-Tab. Keep the browser and API on one HTTPS origin. Postman retains the original JSON token flow. Sign Out revokes this session on the server. It leaves other devices signed in. If the network fails, the local credentials are cleared and the UI indicates that revocation was unconfirmed. Closing a tab alone does not revoke server credentials.

## Postman exercise

1. POST /api/v1/auth/login using a simulated user's email and password. Record both returned tokens in private local variables. Do not share them or commit an environment export.
2. GET /api/v1/accounts/me using the access token as a Bearer token. Expect 200.
3. POST /api/v1/auth/refresh with No Auth and a JSON body containing {"refreshToken":"{{refreshToken}}"}. Replace both stored tokens with the response. Do not send two concurrent refreshes.
4. POST /api/v1/auth/logout with the latest Bearer token and no body. Expect 204. Retry the profile and refresh calls. Both must return 401.
5. Sign in again to test replay. Use a refresh token once, then send that same old value again. Expect 401. The new pair should now also be rejected.
6. Test throttling on your own local simulated account. The sixth validly formatted login attempt for one email in a minute returns 429 and Retry-After. Wait one minute.

Login and registration have separate fixed windows. Each allows five attempts per normalized email and 120 attempts across the service per minute. Successful requests also count. This is a demonstration control. It can temporarily block legitimate users when a shared threshold is exhausted. Validation failures are handled separately. Refresh and payment APIs have different behavior.

The auth_events table records registration, login, failed login, throttling, refresh, token reuse and logout. It excludes passwords, email addresses and raw credentials. Events older than 30 days and expired sessions are pruned opportunistically on subsequent authentication activity. Expiry is checked independently of cleanup. The activity table is a learning aid, not a tamper-proof audit trail. Use a local database client for inspection.

    SELECT occurred_at,event FROM auth_events ORDER BY id DESC LIMIT 20;

## Swagger UI on the laptop

To avoid conflicting ports, stop only the containerized backend. Keep PostgreSQL running. From the repository root run one line at a time.

    docker compose -f compose.full.yaml stop backend
    cd backend
    mvn spring-boot:run "-Dspring-boot.run.profiles=kafka,redis,monitoring,docs"

Open http://127.0.0.1:8080/swagger-ui/index.html or http://127.0.0.1:8080/v3/api-docs. Log in with the login endpoint, then use Authorize with the access token alone. Use this profile only with a loopback-bound backend. The demo and default profiles keep Swagger disabled. To return to Docker, stop Maven with Ctrl+C, go back to the root and run docker compose -f compose.full.yaml up -d --wait.

This project uses simulated funds. Do not collect real banking credentials, personal documents or payment details.
