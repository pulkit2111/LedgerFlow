import { amountWords } from "./amountWords";
import { money, title, date, type Item, type Entry } from "./api";
import { useRead, Notice, Retry, KV, tx, type Review } from "./shared";
import { type Open } from "./Activity";

export function Seal({ deposit }: { deposit: boolean }) {
  return (
    <svg
      aria-hidden="true"
      className="seal"
      viewBox="0 0 80 80"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <circle
        className="halo"
        opacity="0"
        cx="40"
        cy="40"
        r="38"
        strokeWidth="1"
      />
      <circle
        className="orbit"
        transform="rotate(-90 40 40)"
        pathLength="1"
        cx="40"
        cy="40"
        r="38"
      />
      <path
        opacity="0"
        className="direction"
        d={
          deposit
            ? "M40 24V51 M30 41L40 51L50 41M25 57H55"
            : "M27 53L53 27M32 27H53V48"
        }
      />
      <path className="check" pathLength="1" d="M23 42l11.5 11.5L58 28" />
    </svg>
  );
}
export function Receipt({
  id,
  fresh,
  review,
  open,
  done,
}: {
  id: string;
  fresh: boolean;
  review: Review;
  open: Open;
  done: () => void;
}) {
  const q = useRead<Item>(tx + "/" + id);
  const p = q.data,
    ok = p?.status === "COMPLETED",
    entries = useRead<Entry[]>(tx + "/" + id + "/entries", ok);
  if (!p)
    return (
      <div className="flow">
        <button className="back" onClick={done}>
          ← Overview
        </button>
        {q.isError ? <Retry retry={q.refetch} /> : <p>Loading receipt…</p>}
      </div>
    );
  const deposit = p.type === "DEPOSIT",
    linked = p.refundedBy || p.refundOf;
  return (
    <div
      className={
        "flow " +
        (fresh && ok ? "settled " : "") +
        (deposit ? "deposit" : "transfer")
      }
    >
      <section className="receipt" role="status">
        {ok && <Seal deposit={deposit} />}
        <h1>
          {ok && deposit
            ? "Funds added"
            : title(p.type) + " " + p.status.toLowerCase()}
        </h1>
        <div className="money">{money(p.amountPaise)}</div>
        <div className="inWords">{amountWords(p.amountPaise)}</div>
        <p className="muted">
          {p.direction === "CREDIT" ? "from " : "to "}
          {p.counterpartyName}
        </p>
      </section>
      {p.failureCode && (
        <Notice text={title(p.failureCode.replaceAll("_", " "))} />
      )}
      {p.status === "PENDING" && (
        <button className="inline" onClick={() => q.refetch()}>
          Refresh status
        </button>
      )}
      {ok && (
        <div className="panel entries">
          <h3>Ledger entries</h3>
          {entries.isError ? (
            <Retry retry={entries.refetch} />
          ) : (
            entries.data?.map((e) => (
              <KV
                key={e.side}
                name={
                  title(e.side) +
                  " · " +
                  (e.accountRef === "SIMULATED_CASH"
                    ? "Cash"
                    : "•• " + e.accountRef.slice(-4))
                }
                value={(e.side === "CREDIT" ? "+" : "−") + money(e.amountPaise)}
              />
            ))
          )}
        </div>
      )}
      <div className="times">
        <KV name="Requested · IST" value={date(p.createdAt)} />
        {p.resolvedAt && (
          <KV name="Resolved · IST" value={date(p.resolvedAt)} />
        )}
      </div>
      <div className="bottomline">
        <KV name="Reference" value={p.reference} />
      </div>
      {linked && (
        <button className="inline" onClick={() => open(linked)}>
          View {p.refundedBy ? "refund" : "original transfer"} →
        </button>
      )}
      {ok &&
        p.type === "TRANSFER" &&
        p.direction === "CREDIT" &&
        !p.refundedBy &&
        Number.isSafeInteger(p.amountPaise) && (
          <button
            className="inline"
            onClick={() =>
              review({
                key: crypto.randomUUID(),
                label: "Refund " + p.counterpartyName + " · " + p.reference,
                path: tx + "/" + id + "/refund",
                amount: p.amountPaise,
              })
            }
          >
            Review full refund
          </button>
        )}
      <div className="end">
        <button className="btn outline" onClick={done}>
          Done
        </button>
      </div>
    </div>
  );
}
