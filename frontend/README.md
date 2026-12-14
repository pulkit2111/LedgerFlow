# LedgerFlow · Phase 6

A local React and TypeScript interface for the Phase 5 Spring Boot server. Use simulated INR and test accounts. All balances, profiles, transactions, ledger entries and reconciliation results come from the API. The desktop and mobile layouts share one wallet per user.

## Windows setup

1. Check `node -v` and `npm.cmd -v`. This build was tested using Node 24.24.0. For a fresh installation, go to https://nodejs.org/en/download and choose Node 24 LTS for Windows, x64 for an Intel or AMD laptop, Windows Installer (.msi). Keep npm and Add to PATH selected. Close and reopen VS Code.
2. Extract this ZIP outside the repository. Move its frontend folder alongside backend, compose.yaml and the existing root .env. Confirm frontend/package.json exists. Do not extract over a frontend with local changes.
3. Open the repository root in VS Code. Start Docker Desktop. In PowerShell terminal 1 run the following and leave Spring Boot running.

```powershell
docker compose up -d --wait
cd backend
mvn spring-boot:run
```

4. In a second PowerShell terminal at the repository root, install the locked dependencies once and start the web UI.

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

5. Open http://127.0.0.1:5173 in Chrome or Edge. Keep both terminals open. On future starts, repeat the backend commands and run only npm.cmd run dev inside frontend. Ctrl+C stops each server. Use docker compose stop at the root to stop PostgreSQL while retaining data.

## Two-person walkthrough

- Open two separate tabs manually. Sign up with different test email addresses and passwords of 12–128 characters. Existing Phase 5 credentials also work.
- Under Account, set display names and permanent handles such as pulkit_12 and priya_12. Pick unique handles if those are taken. Handles start with a letter and use 3–30 letters, digits or underscores.
- As Pulkit add 1000 test rupees. Enter 1000, not 100000. The form converts the input to paise. Enter @priya_12 and 500 in Quick transfer. Confirm the resolved name and wallet suffix before sending.
- Check Activity on both sides. Active wallet and activity queries refresh every 15 seconds. The recipient opens the completed transfer and selects Review full refund. Confirm it and check each wallet under Account. Reconciliation should show ₹0.00 difference.
- Use Activity to filter by reference, type, direction, status, IST dates or amount. The reference is LF followed by a hyphen and digits. Historical receipts are static. Only newly confirmed actions trigger the completion animation. Reduced motion is supported.

## Sessions and interrupted requests

The access token lives in memory. A refresh signs you out. Sign in again when the 15-minute token expires. If a confirmation is interrupted, keep the original tab. The tab retains the unresolved instruction and its idempotency key in sessionStorage by wallet ID. Retry same request resubmits that exact instruction and can finish a pending payment. Do not start a second transfer with a new key. Check Activity before retrying elsewhere. Closing the tab can remove this recovery record.

## Project map

- src/main.tsx and Login.tsx manage session and access.
- src/api.ts and shared.tsx define the client, formatting and query defaults.
- src/Dashboard.tsx handles navigation and confirmation, including retries.
- src/PaymentForm.tsx resolves a recipient and converts rupee strings to whole paise.
- src/Receipt.tsx and Activity.tsx display both sides of the ledger and initiate refunds.
- src/Account.tsx manages profile and reconciliation.
- src/design.css contains the responsive theme and receipt animations. Motion for React handles form transitions.

## Troubleshooting and build

- An API connection error usually means the backend is unavailable. Check the Tomcat startup line and port 8080. Vite forwards /api to http://127.0.0.1:8080 in development and preview. If needed edit vite.config.ts and restart Vite. No CORS change or frontend .env is required. Never put DB_PASSWORD or JWT_SECRET in the frontend.
- If PowerShell blocks npm.ps1, use npm.cmd as shown. If port 5173 is occupied, stop the previous dev server or run npm.cmd run dev -- --port 5174 and use the printed URL.
- Run npm.cmd run build to type-check and create dist, then npm.cmd run preview for a local build check. A deployed static build requires its own same-origin /api reverse proxy. This is a practice app, with no production deployment or multi-account support.
- Commit frontend sources and package-lock.json. The included .gitignore excludes dependencies, generated output and local environment files.
