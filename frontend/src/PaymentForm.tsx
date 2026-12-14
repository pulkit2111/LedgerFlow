import { amountWords } from "./amountWords";
import { useState, useContext, type FormEvent } from "react";
import { parseMoney, message, type Profile, type Wallet } from "./api";
import { Http, Notice, walletPath, type Review } from "./shared";

export function PaymentForm({
  quick = false,
  deposit = false,
  wallet,
  review,
}: {
  quick?: boolean;
  deposit?: boolean;
  wallet: Wallet;
  review: Review;
}) {
  const [raw, setRaw] = useState("");
  const http = useContext(Http),
    [err, error] = useState(""),
    [busy, wait] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const amount = parseMoney(String(form.get("amount")));
    if (!(amount > 0))
      return error("Enter a positive amount with up to two decimal places.");
    if (!deposit && amount > wallet.balancePaise)
      return error("Insufficient funds");
    if (deposit && !Number.isSafeInteger(wallet.balancePaise + amount))
      return error("Outside display range");
    wait(true);
    error("");
    try {
      const person = deposit
        ? null
        : (
            await http.get<Profile>("/recipients/resolve", {
              params: {
                handle: String(form.get("handle")).trim().replace(/^@/, ""),
              },
            })
          ).data;
      if (!(e.target as HTMLFormElement).isConnected) return;
      review({
        key: crypto.randomUUID(),
        path: deposit ? walletPath + "/deposits" : "/transfers",
        amount,
        label: person
          ? "Send to " +
            person.displayName +
            " · @" +
            person.handle +
            " · •• " +
            person.walletId.slice(-4)
          : "Deposit simulated INR",
        body: { amountPaise: amount, recipientWalletId: person?.walletId },
      });
    } catch (ex) {
      error(message(ex));
    } finally {
      wait(false);
    }
  }
  return (
    <form
      onSubmit={submit}
      className={"panel " + (quick ? "quick" : "cardform")}
    >
      {quick && <h2>Quick transfer</h2>}
      {deposit ? (
        <p className="muted">Practice mode · Simulated INR only</p>
      ) : (
        <div className="field">
          <label htmlFor="handle">Recipient</label>
          <input
            id="handle"
            name="handle"
            placeholder="@payment_handle"
            required
            autoComplete="off"
          />
        </div>
      )}
      <div className="field">
        <label htmlFor="amount">Amount (₹)</label>
        <input
          id="amount"
          aria-describedby="amountWords"
          value={raw}
          onChange={(e) => setRaw(e.target.value)}
          inputMode="decimal"
          name="amount"
          placeholder="0.00"
          required
        />
        <div className="inWords" id="amountWords" aria-live="polite">
          {amountWords(parseMoney(raw))}
        </div>
      </div>
      <Notice text={err} />
      <button
        disabled={busy}
        className={"btn " + (quick ? "outline" : "primary")}
      >
        {busy ? "Checking…" : deposit ? "Review deposit" : "Review transfer"}
      </button>
    </form>
  );
}
