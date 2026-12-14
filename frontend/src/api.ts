import axios from "axios";
export type Profile = {
  displayName: string | null;
  handle: string | null;
  walletId: string;
};
export type Wallet = { id: string; balancePaise: number; currency: string };
export type Entry = { accountRef: string; side: string; amountPaise: number };
export type Item = {
  transactionId: string;
  reference: string;
  type: "TRANSFER" | "DEPOSIT" | "REFUND";
  direction: "DEBIT" | "CREDIT";
  counterpartyName: string;
  amountPaise: number;
  status: "PENDING" | "FAILED" | "COMPLETED";
  failureCode?: string;
  createdAt: string;
  resolvedAt?: string;
  refundOf?: string;
  refundedBy?: string;
};
export type Page = {
  content: Item[];
  totalPages: number;
  totalElements: number;
};
export type Check = {
  storedPaise: number;
  ledgerPaise: number;
  differencePaise: number;
  matched: boolean;
};
export type Order = {
  key: string;
  path: string;
  body?: { amountPaise: number; recipientWalletId?: string };
  label: string;
  amount: number;
};
export const baseURL = "/api/v1";
export const auth = axios.create({ baseURL, timeout: 12000 });
export function session(token: string, expire: () => void) {
  const http = axios.create({
    baseURL,
    timeout: 12000,
    headers: { Authorization: "Bearer " + token },
  });
  http.interceptors.response.use(
    (r) => r,
    (e) => {
      if (e.response?.status === 401) expire();
      return Promise.reject(e);
    },
  );
  return http;
}
export function message(error: unknown) {
  if (!axios.isAxiosError(error))
    return "Could not complete this action. Please try again.";
  const response = error.response;
  if (!response || response.status >= 500)
    return "Unable to confirm the response. Check Spring Boot and your connection.";
  if (response.data?.message) return response.data.message;
  if (response.status === 401) return "Check your email and password.";
  if (response.status === 409)
    return "That email is already registered. Sign in instead.";
  return "Check your details and try again.";
}
export function parseMoney(value: string) {
  const s = value.trim();
  if (!/^\d{1,12}(?:\.\d{1,2})?$/.test(s)) return NaN;
  const [rupees, fraction = ""] = s.split(".");
  return Number(rupees) * 100 + Number(fraction.padEnd(2, "0"));
}
export function money(p: number) {
  if (!Number.isSafeInteger(p)) return "Outside display range";
  return (
    (p < 0 ? "−" : "") +
    "₹" +
    Math.floor(Math.abs(p) / 100).toLocaleString("en-IN") +
    "." +
    String(Math.abs(p) % 100).padStart(2, "0")
  );
}
export const date = (s: string) =>
  new Date(s).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
    timeZone: "Asia/Kolkata",
  });
export const title = (s: string) => s.charAt(0) + s.slice(1).toLowerCase();
