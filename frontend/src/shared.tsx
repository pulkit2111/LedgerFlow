import { createContext, useContext } from "react";
import { QueryClient, useQuery } from "@tanstack/react-query";
import { type AxiosInstance } from "axios";
import { auth, type Order } from "./api";

export const client = new QueryClient({
  defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
});
export const Http = createContext<AxiosInstance>(auth);
export function useRead<T>(path: string, enabled = true) {
  const http = useContext(Http);
  return useQuery<T>({
    queryKey: [path],
    enabled,
    refetchInterval:
      path.startsWith("/transactions?") ||
      path === "/wallets/me" ||
      path.endsWith("reconciliation")
        ? 15000
        : false,
    queryFn: async ({ signal }) => (await http.get<T>(path, { signal })).data,
  });
}
export function Brand() {
  return (
    <span className="brand">
      <svg
        viewBox="0 0 36 36"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.9"
      >
        <rect x="1" y="1" width="34" height="34" />
        <path d="M8 14H26l-6-6M28 22H10l6 6" />
      </svg>
      Ledger Flow
    </span>
  );
}
export function Notice({ text }: { text: string }) {
  return text ? (
    <p role="alert" className="err">
      {text}
    </p>
  ) : null;
}
export function Retry({ retry }: { retry: () => void }) {
  return (
    <div className="empty">
      Couldn’t load this information.{" "}
      <button className="inline" onClick={retry}>
        Try again
      </button>
    </div>
  );
}
export const profilePath = "/accounts/me/profile",
  walletPath = "/wallets/me",
  tx = "/transactions";
export function KV({ name, value }: { name: string; value: string }) {
  return (
    <div className="kv">
      <span className="muted">{name}</span>
      <span>{value}</span>
    </div>
  );
}
export type Review = (o: Order) => void;
