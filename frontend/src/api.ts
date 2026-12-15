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
export const auth = axios.create({ baseURL, timeout: 90000 });
export type Tokens = {
  accessToken: string;
  tab: string;
  expiresIn: number;
};
const slot = "ledgerflow.tab.v1";
const browser = { "X-LedgerFlow": "browser" };
export function savedTab() {
  try {
    const value = sessionStorage.getItem(slot);
    return value && /^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(value) ? value : null;
  } catch { return null; }
}
export function forget(tab: string) {
  if (savedTab() === tab) sessionStorage.removeItem(slot);
}
export async function login(credentials: {email: string; password: FormDataEntryValue | null}) {
  const {data} = await auth.post<Tokens>("/auth/login", credentials, {headers: browser});
  if (!data.tab) throw new Error("Update the LedgerFlow API before signing in");
  try { sessionStorage.setItem(slot, data.tab); } catch { /* in-memory session only */ }
  return data;
}
export async function restore(tab: string): Promise<Tokens> {
  async function rotate() {
    const {data} = await auth.post<Tokens>("/auth/refresh", {}, {
      headers: {...browser, "X-LF-Tab": tab}
    });
    if (data.tab !== tab) throw new Error("Unexpected session");
    return data;
  }
  return navigator.locks ? await navigator.locks.request("lf-refresh-" + tab, rotate) : rotate();
}
export function session(initial: Tokens, expire: () => void) {
  const http = axios.create({ baseURL, timeout: 15000 });
  let current = initial;
  let until = Date.now() + current.expiresIn * 1000;
  let refreshing: Promise<void> | undefined;
  let closed = false;

  function invalidate() {
    if (closed) return;
    closed = true;
    forget(current.tab);
    expire();
  }
  function renew() {
    if (!refreshing) {
      refreshing = restore(current.tab)
        .then((data) => {
          current = data;
          until = Date.now() + data.expiresIn * 1000;
        })
        .catch((error) => {
          if (error.response?.status === 401) invalidate();
          throw error;
        })
        .finally(() => {
          refreshing = undefined;
        });
    }
    return refreshing;
  }
  http.interceptors.request.use(async (config) => {
    if (closed) throw new Error("Session closed");
    if (Date.now() >= until - Math.min(30000, current.expiresIn * 250))
      await renew();
    if (closed) throw new Error("Session closed");
    config.headers.set("Authorization", "Bearer " + current.accessToken);
    return config;
  });
  http.interceptors.response.use(
    (r) => r,
    async (error) => {
      const config = error.config;
      if (error.response?.status === 401 && !closed && config) {
        if (config.renewed) {
          invalidate();
          throw error;
        }
        config.renewed = true;
        if (
          config.headers.get("Authorization") ===
          "Bearer " + current.accessToken
        )
          await renew();
        return http.request(config);
      }
      throw error;
    },
  );
  async function signOut() {
    try {
      await http.post("/auth/logout", {}, {headers: {...browser, "X-LF-Tab": current.tab}});
    } finally {
      forget(current.tab);
      closed = true;
    }
  }
  return { http, signOut };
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
