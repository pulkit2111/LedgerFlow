import { useState, useRef, useEffect } from "react";
import { createRoot } from "react-dom/client";
import { QueryClientProvider } from "@tanstack/react-query";
import { MotionConfig } from "motion/react";
import { session, savedTab, restore, forget, type Tokens } from "./api";
import { Http, client } from "./shared";
import { Login } from "./Login";
import { Dashboard } from "./Dashboard";
import "@fontsource/inter/400.css";
import "@fontsource/inter/500.css";
import "@fontsource/inter/600.css";
import "./design.css";

function App() {
  const [active, setActive] = useState<ReturnType<typeof session>>();
  const [notice, setNotice] = useState("");
  const leaving = useRef(false);
  function clear(message: string) {
    client.clear();
    setActive(undefined);
    setNotice(message);
  }
  async function logout() {
    if (!active || leaving.current) return;
    leaving.current = true;
    try {
      await active.signOut();
      clear("");
    } catch {
      clear("Signed Out Locally. Server Revocation Could Not Be Confirmed.");
    } finally {
      leaving.current = false;
    }
  }
  function enter(tokens: Tokens) {
    client.clear();
    setNotice("");
    setActive(
      session(tokens, () => clear("Your session ended. Please sign in again.")),
    );
  }
  const [tab] = useState(savedTab);
  const [status, setStatus] = useState(tab ? "loading" : "ready");
  useEffect(() => {
    if (!tab || status !== "loading") return;
    let live = true;
    restore(tab).then(tokens => {
      if (!live) return;
      enter(tokens);
      setStatus("ready");
    }).catch(error => {
      if (!live) return;
      if (error.response?.status === 401) {
        forget(tab);
        clear("Your session ended. Please sign in again.");
        setStatus("ready");
      } else {
        setStatus("retry");
      }
    });
    return () => { live = false; };
  }, [tab, status]);
  if (status !== "ready") return (
    <main style={{minHeight:"100dvh", display:"grid", placeContent:"center", textAlign:"center"}}>
      {status === "loading" ? <p role="status">Restoring your session…</p> : (
        <section>
          <p role="alert">Couldn’t reach your session.</p>
          <button className="primary" onClick={() => setStatus("loading")}>Try again</button>
          <button className="inline" onClick={() => {
            if (tab) forget(tab);
            setStatus("ready");
          }}>Return to sign in</button>
        </section>
      )}
    </main>
  );
  return active ? (
    <Http.Provider value={active.http}>
      <Dashboard logout={logout} />
    </Http.Provider>
  ) : (
    <Login expired={notice} enter={enter} />
  );
}
createRoot(document.getElementById("app")!).render(
  <QueryClientProvider client={client}>
    <MotionConfig reducedMotion="user">
      <App />
    </MotionConfig>
  </QueryClientProvider>,
);
