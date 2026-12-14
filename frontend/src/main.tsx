import { useState, useMemo } from "react";
import { createRoot } from "react-dom/client";
import { QueryClientProvider } from "@tanstack/react-query";
import { MotionConfig } from "motion/react";
import { session } from "./api";
import { Http, client } from "./shared";
import { Login } from "./Login";
import { Dashboard } from "./Dashboard";
import "@fontsource/inter/400.css";
import "@fontsource/inter/500.css";
import "@fontsource/inter/600.css";
import "./design.css";

function App() {
  const [token, setToken] = useState(""),
    [expired, setExpired] = useState(false);
  function logout() {
    client.clear();
    setToken("");
    setExpired(false);
  }
  const http = useMemo(
    () =>
      session(token, () => {
        setToken((current) => (current === token ? "" : current));
        setExpired(true);
      }),
    [token],
  );
  return token ? (
    <Http.Provider value={http}>
      <Dashboard logout={logout} />
    </Http.Provider>
  ) : (
    <Login
      expired={expired}
      enter={(t) => {
        client.clear();
        setToken(t);
        setExpired(false);
      }}
    />
  );
}
createRoot(document.getElementById("app")!).render(
  <QueryClientProvider client={client}>
    <MotionConfig reducedMotion="user">
      <App />
    </MotionConfig>
  </QueryClientProvider>,
);
