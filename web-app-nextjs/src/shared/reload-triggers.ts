"use client";

import { useEffect, useRef } from "react";

/**
 * Recarrega ao voltar para a aba ou ao recuperar a conexão: os dados podem ter mudado em outro lugar
 * (porte do `reloadTriggers` do Angular).
 */
export function useReloadTriggers(reload: () => void): void {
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
