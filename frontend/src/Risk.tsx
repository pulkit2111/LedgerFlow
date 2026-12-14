import { useQuery } from "@tanstack/react-query";
import { useContext } from "react";
import { date, money } from "./api";
import { Http, Retry } from "./shared";
import "./risk.css";

type Summary = {
  dailyPaise: number;
  largePaise: number;
  perMinute: number;
  usage: { sentPaise: number; lastMinute: number };
  flags: {
    reference: string;
    amountPaise: number;
    check: {
      transactionId: string;
      checkedAt: string;
      score: number;
      largeAmount: boolean;
      rapid: boolean;
      dailyLimit: boolean;
      frequencyLimit: boolean;
    };
  }[];
};
export function Risk({ open }: { open: (id: string) => void }) {
  const http = useContext(Http);
  const {
    data: d,
    isError,
    refetch,
  } = useQuery({
    queryKey: ["/risk/me"],
    refetchInterval: 15000,
    queryFn: async ({ signal }) =>
      (await http.get<Summary>("/risk/me", { signal })).data,
  });
  if (!d)
    return isError ? (
      <Retry retry={refetch} />
    ) : (
      <p>Loading transfer limits…</p>
    );
  const remaining = Math.max(0, d.dailyPaise - d.usage.sentPaise);
  return (
    <section className="panel lfRisk">
      <h2>Transfer limits</h2>
      <div className="riskLine">
        <span>Available today</span>
        <strong>{money(remaining)}</strong>
      </div>
      <progress
        aria-label="Daily allowance used"
        max={d.dailyPaise}
        value={d.usage.sentPaise}
      />
      <div className="riskLine">
        <small>{money(d.usage.sentPaise)} sent</small>
        <small>{money(d.dailyPaise)} limit</small>
      </div>
      <div className="riskLine">
        <span>Last 60 seconds</span>
        <span>
          {d.usage.lastMinute} of {d.perMinute} transfers
        </span>
      </div>
      <p>
        Resets daily at midnight IST. Only completed outgoing transfers count.
        Refunds don’t restore the allowance.
      </p>
      <h3>Recent risk flags</h3>
      <p>
        Practice score out of 100 · 40 for {money(d.largePaise)} or more, 30
        from the third transfer in a minute. Exceeding a limit scores 100 and
        blocks the transfer.
      </p>
      {!d.flags.length && <p>No flagged transfers yet.</p>}
      {d.flags.map(({ reference, amountPaise, check: c }) => {
        const blocked = c.dailyLimit || c.frequencyLimit;
        const reasons = [
          c.dailyLimit && "Daily limit",
          c.frequencyLimit && "Frequency limit",
          c.largeAmount && "Large amount",
          c.rapid && "Rapid transfers",
        ]
          .filter(Boolean)
          .join(" · ");
        return (
          <button
            className="riskEvent"
            key={c.transactionId}
            onClick={() => open(c.transactionId)}
          >
            <span>
              {reference} · {date(c.checkedAt)}
            </span>
            <span>{money(amountPaise)}</span>
            <small>{reasons}</small>
            <small style={{ color: blocked ? "var(--red)" : "var(--gold)" }}>
              {blocked ? "Blocked" : "Sent"} · {c.score}/100
            </small>
          </button>
        );
      })}
    </section>
  );
}
