import { useState, type FormEvent } from "react";
import { money, parseMoney, title, message, date, type Page } from "./api";
import { useRead, Notice, Retry, tx } from "./shared";

export type Open = (id: string) => void;
export function History({
  recent = false,
  open,
}: {
  recent?: boolean;
  open: Open;
}) {
  const [filter, set] = useState(""),
    [page, change] = useState(0);
  const q = useRead<Page>(
    tx + "?size=" + (recent ? 5 : 10) + "&page=" + page + filter,
  );
  function apply(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const params = new URLSearchParams();
    new FormData(e.currentTarget).forEach((v, k) => {
      if (String(v).trim())
        params.set(
          k,
          k.endsWith("Paise")
            ? String(parseMoney(String(v)))
            : String(v).trim().toUpperCase(),
        );
    });
    change(0);
    set("&" + params.toString());
  }
  return (
    <>
      {!recent && (
        <>
          <h1>Activity</h1>
          <form
            className="tools"
            onSubmit={apply}
            onReset={() => {
              change(0);
              set("");
            }}
          >
            <input
              aria-label="Reference"
              name="reference"
              placeholder="LF-10001"
            />
            {Object.entries({
              type: ["DEPOSIT", "TRANSFER", "REFUND"],
              status: ["COMPLETED", "PENDING", "FAILED"],
              direction: ["CREDIT", "DEBIT"],
            }).map(([name, values]) => (
              <select key={name} name={name} aria-label={name}>
                <option value="">{title(name)}</option>
                {values.map((v) => (
                  <option key={v} value={v}>
                    {title(v)}
                  </option>
                ))}
              </select>
            ))}
            <label>
              From
              <input type="date" name="from" />
            </label>
            <label>
              To
              <input type="date" name="to" />
            </label>
            <label>
              Min ₹
              <input
                name="minAmountPaise"
                type="number"
                step="0.01"
                min="0"
                max="999999999999.99"
              />
            </label>
            <label>
              Max ₹
              <input
                name="maxAmountPaise"
                type="number"
                step="0.01"
                min="0"
                max="999999999999.99"
              />
            </label>
            <button className="btn outline">Apply</button>
            <button type="reset">Clear</button>
          </form>
        </>
      )}
      <section className={"panel recent " + (!recent ? "activity" : "")}>
        {recent && <h2>Recent transfers</h2>}
        {q.isPending ? (
          <p className="empty">Loading…</p>
        ) : q.isError ? (
          <>
            <Notice text={message(q.error)} />
            <Retry retry={q.refetch} />
          </>
        ) : (
          <>
            <div className="row head">
              <span>Name</span>
              <span>Reference</span>
              <span>Date · IST</span>
              <span>Status</span>
              <span className="amt">Amount</span>
            </div>
            {q.data.content.length === 0 && (
              <p className="empty">
                {recent
                  ? "Your first deposit or transfer will appear here."
                  : "No matching transactions"}
              </p>
            )}
            {q.data.content.map((p) => (
              <button
                className="row"
                key={p.transactionId}
                onClick={() => open(p.transactionId)}
              >
                <span>
                  {p.type === "DEPOSIT"
                    ? "Test funds"
                    : (p.type === "REFUND" ? "Refund · " : "") +
                      p.counterpartyName}
                </span>
                <span className="ref muted">{p.reference}</span>
                <span className="date muted">{date(p.createdAt)}</span>
                <span className={"state " + title(p.status)}>
                  {title(p.status)}
                  {p.refundedBy ? " · Refunded" : ""}
                </span>
                <span
                  className={
                    "amt " +
                    (p.status !== "COMPLETED"
                      ? "muted"
                      : p.direction === "CREDIT"
                        ? "in"
                        : "")
                  }
                >
                  {p.status === "COMPLETED"
                    ? p.direction === "CREDIT"
                      ? "+"
                      : "−"
                    : ""}
                  {money(p.amountPaise)}
                </span>
              </button>
            ))}
            {!recent && (
              <div className="kv">
                <button disabled={!page} onClick={() => change(page - 1)}>
                  Previous
                </button>
                <span>{q.data.totalElements} records</span>
                <button
                  disabled={page + 1 >= q.data.totalPages}
                  onClick={() => change(page + 1)}
                >
                  Next
                </button>
              </div>
            )}
          </>
        )}
      </section>
    </>
  );
}
