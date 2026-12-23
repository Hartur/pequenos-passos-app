"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";

/**
 * Chama `reload` ao voltar para a aba ou ao recuperar a conexão: os dados podem ter mudado em outra
 * aba ou em outro aparelho (porte do `reloadTriggers` do Angular).
 */
export function useReloadOnReturn(reload: () => void): void {
  const latest = useRef(reload);
  useEffect(() => {
    latest.current = reload;
  });
  useEffect(() => {
    const run = () => latest.current();
    const onVisibility = () => {
      if (document.visibilityState === "visible") run();
    };
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("online", run);
    return () => {
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("online", run);
    };
  }, []);
}

function subscribe(listener: () => void): () => void {
  window.addEventListener("online", listener);
  window.addEventListener("offline", listener);
  return () => {
    window.removeEventListener("online", listener);
    window.removeEventListener("offline", listener);
  };
}

/** Se o navegador informa conexão; no servidor e na hidratação, considera online. */
export function useOnline(): boolean {
  return useSyncExternalStore(
    subscribe,
    () => navigator.onLine,
    () => true,
  );
}
