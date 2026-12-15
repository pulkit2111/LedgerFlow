// Fresh clones only. The exclusive write will never replace existing credentials.
import { randomBytes } from "node:crypto";
import { writeFileSync } from "node:fs";
const destination = new URL("../.env", import.meta.url);
try {
  writeFileSync(destination,
    "DB_PASSWORD=" + randomBytes(24).toString("hex") +
    "\nJWT_SECRET=" + randomBytes(32).toString("base64") + "\n",
    {flag:"wx",mode:0o600});
  console.log("Local .env created. Keep it private and outside Git.");
} catch (error) {
  if (error.code !== "EEXIST") throw error;
  console.log("Existing .env left unchanged.");
}
