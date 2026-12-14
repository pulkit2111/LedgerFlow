import { useState, type FormEvent } from "react";
import { motion } from "motion/react";
import { auth, message } from "./api";
import { Brand, Notice } from "./shared";

export function Login({
  enter,
  expired,
}: {
  enter: (s: string) => void;
  expired: boolean;
}) {
  const [signup, mode] = useState(false),
    [err, error] = useState(""),
    [busy, wait] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    wait(true);
    error("");
    const form = new FormData(e.currentTarget);
    const credentials = {
      email: String(form.get("email")).trim(),
      password: form.get("password"),
    };
    try {
      if (signup) {
        await auth.post("/auth/register", credentials);
        mode(false);
      }
      enter((await auth.post("/auth/login", credentials)).data.accessToken);
    } catch (ex) {
      error(message(ex));
    } finally {
      wait(false);
    }
  }
  return (
    <div className="login">
      <section className="intro">
        <Brand />
        <div className="introtext">
          <p className="eyebrow">INR · Practice account</p>
          <h1>
            Every transfer.
            <br />
            <em>Both sides.</em>
          </h1>
          <p>
            Send simulated money and follow each debit and credit through your
            ledger.
          </p>
        </div>
        <svg
          className="waves"
          viewBox="0 0 800 420"
          preserveAspectRatio="none"
          aria-hidden
        >
          {Array.from({ length: 54 }, (_, i) => (
            <path
              key={i}
              d={
                "M-10 " +
                (220 + i * 4) +
                " C270 " +
                (-160 + i * 10) +
                " 480 " +
                (640 - i * 8) +
                " 830 " +
                (30 + i * 4)
              }
              stroke="currentColor"
              fill="none"
              strokeWidth=".85"
            />
          ))}
        </svg>
      </section>
      <section className="authform">
        <motion.form
          key={String(signup)}
          initial={{ opacity: 0, y: 6 }}
          animate={{ opacity: 1, y: 0 }}
          onSubmit={submit}
        >
          <h1>{signup ? "Create account" : "Sign in"}</h1>
          <p className="muted">
            {expired
              ? "Your session expired. Please sign in again."
              : signup
                ? "Your INR wallet starts at ₹0.00."
                : "Welcome back to Ledger Flow."}
          </p>
          <label>
            Email address
            <input
              autoComplete="email"
              type="email"
              name="email"
              required
              placeholder="you@example.com"
            />
          </label>
          <label>
            Password
            <input
              type="password"
              autoComplete={signup ? "new-password" : "current-password"}
              name="password"
              minLength={12}
              maxLength={128}
              required
              placeholder="12–128 characters"
            />
          </label>
          <Notice text={err} />
          <button className="btn primary full" disabled={busy}>
            {busy ? "Please wait…" : signup ? "Create account" : "Sign in"}
          </button>
          <button
            className="inline"
            type="button"
            disabled={busy}
            onClick={() => {
              mode(!signup);
              error("");
            }}
          >
            {signup ? "Already registered? Sign in" : "Create an account"}
          </button>
        </motion.form>
      </section>
    </div>
  );
}
