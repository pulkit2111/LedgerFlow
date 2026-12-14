import { useState, useContext, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { money, message, type Profile, type Wallet, type Check } from "./api";
import { Http, useRead, Notice, KV, profilePath, walletPath } from "./shared";

export function Account({
  profile,
  wallet,
}: {
  profile: Profile;
  wallet: Wallet;
}) {
  const http = useContext(Http),
    cache = useQueryClient(),
    check = useRead<Check>(walletPath + "/reconciliation");
  const [err, error] = useState(""),
    [saved, save] = useState(false),
    [busy, wait] = useState(false);
  async function update(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    wait(true);
    error("");
    try {
      const r = await http.put(
        profilePath,
        Object.fromEntries(new FormData(e.currentTarget)),
      );
      cache.setQueryData([profilePath], r.data);
      save(true);
    } catch (ex) {
      error(message(ex));
    } finally {
      wait(false);
    }
  }
  return (
    <div className="settings">
      <form
        onSubmit={update}
        onChange={() => save(false)}
        className="panel cardform"
      >
        <h2>Public profile</h2>
        <label>
          Display name
          <input
            name="displayName"
            required
            maxLength={60}
            defaultValue={profile.displayName ?? ""}
          />
        </label>
        <label>
          Payment handle
          <input
            name="handle"
            required
            pattern="[A-Za-z][A-Za-z0-9_]{2,29}"
            readOnly={!!profile.handle}
            defaultValue={profile.handle ?? ""}
            placeholder="priya_12"
          />
        </label>
        <p className="muted">
          {profile.handle
            ? "Your payment handle is permanent."
            : "Choose carefully. Your handle is permanent. Use 3–30 letters, numbers or underscores, starting with a letter."}
        </p>
        <Notice text={err} />
        <button className="btn primary" disabled={busy}>
          {saved ? "Profile saved" : "Save profile"}
        </button>
      </form>
      <section className="panel">
        <h2>Wallet reconciliation</h2>
        <KV name="INR wallet" value={"•• " + wallet.id.slice(-4)} />
        {check.data && (
          <>
            <KV name="Stored balance" value={money(check.data.storedPaise)} />
            <KV name="Ledger balance" value={money(check.data.ledgerPaise)} />
            <KV name="Difference" value={money(check.data.differencePaise)} />
            <p className={check.data.matched ? "Completed" : "Failed"}>
              {check.data.matched ? "Balances match" : "Discrepancy detected"}
            </p>
          </>
        )}
        {check.isError && <Notice text="Check unavailable" />}
        <button className="inline" onClick={() => check.refetch()}>
          {check.isFetching ? "Checking…" : "Check again"}
        </button>
      </section>
    </div>
  );
}
