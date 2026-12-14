import { useContext, useRef } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Http } from "./shared";
import { money } from "./api";
import "./notifications.css";

type Item = {
  transactionId: string;
  reference: string;
  type: string;
  direction: "CREDIT" | "DEBIT";
  counterparty: string | null;
  amountPaise: number;
  unread: boolean;
};
const path = "/notifications";
export function Notifications({ open }: { open: (id: string) => void }) {
  const http = useContext(Http);
  const cache = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
  const { data, isError, refetch } = useQuery({
    queryKey: [path],
    refetchInterval: 4000,
    queryFn: async ({ signal }) =>
      (await http.get<{ enabled: boolean; items: Item[] }>(path, { signal }))
        .data,
  });
  const read = useMutation({
    mutationFn: async (id: string) => {
      await http.patch(path + "/" + id + "/read");
    },
    onSuccess: (_, id) => {
      void cache.invalidateQueries({ queryKey: [path] });
      if (dialog.current?.open) {
        dialog.current.close();
        open(id);
      }
    },
  });
  const count = data?.items.filter((n) => n.unread).length ?? 0;
  return (
    <>
      <button
        className="lfBell"
        aria-label={`Notifications, ${count} unread in recent payments`}
        aria-haspopup="dialog"
        onClick={() => dialog.current?.showModal()}
      >
        <svg
          aria-hidden="true"
          width="23"
          height="23"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="1.5"
          strokeLinecap="round"
        >
          <path d="M5 10a7 7 0 0 1 14 0c0 5 2 6 2 7H3c0-1 2-2 2-7ZM10 20q2 3 4 0M12 1v2" />
        </svg>
        {count > 0 && <span key={count}>{count}</span>}
      </button>
      <dialog ref={dialog} aria-labelledby="inbox-title" className="lfInbox">
        <header>
          <h2 id="inbox-title">Notifications</h2>
          <button
            aria-label="Close notifications"
            onClick={() => dialog.current?.close()}
          >
            ×
          </button>
        </header>
        {isError ? (
          <button className="btn" onClick={() => void refetch()}>
            Refresh notifications
          </button>
        ) : !data ? (
          <p>Loading…</p>
        ) : !data.enabled ? (
          <p>
            New alerts are paused. Start the backend with the Kafka profile.
          </p>
        ) : (
          <p>
            {data.items.length
              ? "Latest 30 payments · Select a receipt to mark it as read."
              : "Your first payment alert will appear here."}
          </p>
        )}
        {read.isError && (
          <p role="alert">Couldn’t mark this as read. Try again.</p>
        )}
        {data?.items.map((n) => {
          const incoming = n.direction === "CREDIT";
          const label =
            n.type === "DEPOSIT"
              ? "Test funds added"
              : n.type === "REFUND"
                ? incoming
                  ? "Refund received"
                  : "Refund sent"
                : incoming
                  ? "Money received"
                  : "Money sent";
          return (
            <button
              key={n.transactionId}
              className="lfItem"
              disabled={read.isPending}
              onClick={() => read.mutate(n.transactionId)}
            >
              <span>
                {n.unread && <b aria-label="Unread">● </b>}
                {label}
              </span>
              <span style={{ color: incoming ? "var(--green)" : "inherit" }}>
                {incoming ? "+" : "−"}
                {money(n.amountPaise)}
              </span>
              <small>{n.counterparty}</small>
              <small>{n.reference}</small>
            </button>
          );
        })}
      </dialog>
    </>
  );
}
