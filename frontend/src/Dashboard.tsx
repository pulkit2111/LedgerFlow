import { Risk } from "./Risk";
import { amountWords } from "./amountWords";
import { Notifications } from "./Notifications";
import { useState, useEffect, useRef, useContext } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { money, message, type Order, type Profile, type Wallet } from "./api";
import {
  Http,
  useRead,
  Brand,
  Notice,
  Retry,
  KV,
  profilePath,
  walletPath,
} from "./shared";
import { History } from "./Activity";
import { Receipt } from "./Receipt";
import { Account } from "./Account";
import { PaymentForm } from "./PaymentForm";
import axios from "axios";

export type Screen =
  | "Overview"
  | "Send money"
  | "Activity"
  | "Account"
  | "Deposit"
  | "Review"
  | "Receipt";
export const tabs: Screen[] = ["Overview", "Send money", "Activity", "Account"];
export function Dashboard({ logout }: { logout: () => void }) {
  const http = useContext(Http),
    cache = useQueryClient();
  const wallet = useRead<Wallet>(walletPath),
    profile = useRead<Profile>(profilePath);
  const [screen, show] = useState<Screen>("Overview"),
    [order, setOrder] = useState<Order>(),
    [busy, wait] = useState(false),
    [err, error] = useState(""),
    [receipt, setReceipt] = useState(""),
    [fresh, animate] = useState(false);
  const [retry, setRetry] = useState<Order>(),
    running = useRef(false);
  // Only the original instruction and key survive a reload in this tab. JWTs stay in memory.
  const storage = "lf.pending." + wallet.data?.id;
  useEffect(() => {
    if (wallet.data) {
      const saved = sessionStorage.getItem(storage);
      if (saved) setRetry(JSON.parse(saved));
    }
  }, [storage]);
  function go(next: Screen) {
    if (running.current) return;
    show(next);
    error("");
    animate(false);
    window.scrollTo(0, 0);
  }
  function open(id: string, success = false) {
    setReceipt(id);
    go("Receipt");
    animate(success);
  }
  function review(draft: Order) {
    setOrder(draft);
    go("Review");
  }
  async function confirm(draft: Order) {
    if (running.current) return;
    if (
      !/^\/(transfers|wallets\/me\/deposits|transactions\/[0-9a-f-]{36}\/refund)$/.test(
        draft.path,
      )
    ) {
      error("Unexpected payment path");
      return;
    }
    if (
      sessionStorage.getItem(storage) &&
      JSON.parse(sessionStorage.getItem(storage)!).key !== draft.key
    ) {
      error("Resolve the previous payment before continuing.");
      return;
    }
    running.current = true;
    wait(true);
    error("");
    const clear = () => {
      sessionStorage.removeItem(storage);
      setRetry(undefined);
    };
    let id = "";
    try {
      sessionStorage.setItem(storage, JSON.stringify(draft));
      const res = await http.post(draft.path, draft.body, {
        headers: { "Idempotency-Key": draft.key },
      });
      id = res.data.transactionId;
      clear();
    } catch (e) {
      if (
        axios.isAxiosError(e) &&
        [400, 404, 409, 422].includes(e.response?.status ?? 0)
      ) {
        clear();
        setOrder(undefined);
        error(message(e));
      } else {
        setRetry(draft);
        error(
          "Confirmation unavailable. Retry the same request to check or finish it.",
        );
      }
    } finally {
      running.current = false;
      wait(false);
      void cache.invalidateQueries();
    }
    if (id) {
      setOrder(undefined);
      open(id, true);
    }
  }
  const nav = (small = false) =>
    tabs.map((name, i) => (
      <button
        disabled={busy}
        className={screen === name ? "active" : ""}
        key={name}
        onClick={() => go(name)}
      >
        {small ? ["Home", "Send", "Activity", "Account"][i] : name}
      </button>
    ));
  const w = wallet.data;
  const flow = ["Review", "Receipt", "Send money", "Deposit"].includes(screen);
  return (
    <>
      <aside className="side">
        <button className="logoBtn" onClick={() => go("Overview")}>
          <Brand />
        </button>
        <nav>{nav()}</nav>
        <small>
          Practice mode
          <br />
          All money is simulated.
          <br />
          <button disabled={busy} className="inline" onClick={logout}>
            Sign out
          </button>
        </small>
      </aside>
      <main className={flow ? "inflow" : ""}>
        {retry && (
          <section className="panel recover">
            <p>
              Unconfirmed · {retry.label} · {money(retry.amount)}
            </p>
            <button
              disabled={busy}
              className="inline"
              onClick={() => confirm(retry)}
            >
              Retry same request
            </button>
          </section>
        )}
        <Notice text={err} />
        {!w ? (
          wallet.isError ? (
            <Retry retry={wallet.refetch} />
          ) : (
            <p>Loading wallet…</p>
          )
        ) : (
          <>
            {screen === "Overview" && (
              <>
                <Notifications open={open} />
                <div className="hide-d">
                  <Brand />
                </div>
                <h1 className="hide-m">Overview</h1>
                <div className="top">
                  <section className="panel balance">
                    <div className="eyebrow">Available balance</div>
                    <div className="money">{money(w.balancePaise)}</div>
                    <div className="inWords balanceWords">
                      {amountWords(w.balancePaise)}
                    </div>
                    <div className="actions">
                      <button
                        className="btn primary"
                        onClick={() => go("Send money")}
                      >
                        Send money
                      </button>
                      <button className="btn" onClick={() => go("Deposit")}>
                        Add test funds
                      </button>
                    </div>
                    <div className="split">
                      <button onClick={() => go("Account")}>
                        <div className="muted">INR wallet</div>
                        <span>•• {w.id.slice(-4)}</span>
                      </button>
                      <button onClick={() => go("Account")}>
                        <div className="muted">Payment handle</div>
                        <span>
                          {profile.data?.handle
                            ? "@" + profile.data.handle
                            : "Set up handle →"}
                        </span>
                      </button>
                    </div>
                  </section>
                  <PaymentForm quick wallet={w} review={review} />
                </div>
                <History open={open} recent />
              </>
            )}
            {(screen === "Send money" || screen === "Deposit") && (
              <div className="flow">
                <button className="back" onClick={() => go("Overview")}>
                  ← Back
                </button>
                <h1>{screen === "Deposit" ? "Add test funds" : screen}</h1>
                <PaymentForm
                  wallet={w}
                  deposit={screen === "Deposit"}
                  review={review}
                />
              </div>
            )}
            {screen === "Activity" && <History open={open} />}
            {screen === "Account" && (
              <>
                <h1>Account</h1>
                {profile.data ? (
                  <Account profile={profile.data} wallet={w} />
                ) : profile.isError ? (
                  <Retry retry={profile.refetch} />
                ) : (
                  <p>Loading…</p>
                )}
                <Risk open={open} />
                <button disabled={busy} className="inline" onClick={logout}>
                  Sign out
                </button>
              </>
            )}
            {screen === "Review" && (
              <div className="flow">
                <button
                  disabled={busy}
                  className="back"
                  onClick={() => go("Overview")}
                >
                  ← Overview
                </button>
                {order && (
                  <>
                    <h1>Review payment</h1>
                    <section className="party panel">{order.label}</section>
                    <div className="to-send">
                      <div className="eyebrow">Amount</div>
                      <div className="money">{money(order.amount)}</div>
                      <div className="inWords">{amountWords(order.amount)}</div>
                    </div>
                    <KV name="Wallet" value={"INR •• " + w.id.slice(-4)} />
                    <KV
                      name="Balance after"
                      value={money(
                        w.balancePaise +
                          (order.path.includes("deposits")
                            ? order.amount
                            : -order.amount),
                      )}
                    />
                    <div className="end">
                      <button
                        className="btn primary"
                        disabled={busy || !!retry}
                        onClick={() => confirm(order)}
                      >
                        {busy
                          ? "Confirming…"
                          : "Confirm and " +
                            (order.path.includes("deposits")
                              ? "deposit"
                              : order.path.endsWith("refund")
                                ? "refund"
                                : "send")}
                      </button>
                    </div>
                  </>
                )}
              </div>
            )}
            {screen === "Receipt" && (
              <Receipt
                key={receipt}
                id={receipt}
                fresh={fresh}
                review={review}
                open={open}
                done={() => go("Overview")}
              />
            )}
          </>
        )}
      </main>
      {!flow && <nav className="foot">{nav(true)}</nav>}
    </>
  );
}
