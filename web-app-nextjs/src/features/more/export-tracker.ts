"use client";

import { useSyncExternalStore } from "react";
import type { ExportRequest } from "@/client/api/account-api";
import type { ApiClient } from "@/client/api/api-client";
import { useApi } from "@/client/auth/AppProviders";
import type { SessionStore } from "@/client/auth/session-store";

/**
 * Solicitação de dados em andamento (porte do `ExportTracker` do Angular). Fica só em memória, para
 * sobreviver à troca de tela; a API não lista solicitações anteriores. Some quando a sessão termina.
 */
export interface ExportTracker {
  get(): ExportRequest | null;
  set(request: ExportRequest | null): void;
  subscribe(listener: () => void): () => void;
}

export function createExportTracker(session: SessionStore): ExportTracker {
  let current: ExportRequest | null = null;
  const listeners = new Set<() => void>();

  function set(request: ExportRequest | null): void {
    if (request === current) return;
    current = request;
    for (const listener of listeners) listener();
  }

  session.subscribe(() => {
    if (session.getSnapshot().accessToken === null) set(null);
  });

  return {
    get: () => current,
    set,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

// Um rastreador por cliente da API (um por página do navegador; um por teste).
const trackers = new WeakMap<ApiClient, ExportTracker>();

export function exportTrackerFor(api: ApiClient): ExportTracker {
  let tracker = trackers.get(api);
  if (!tracker) {
    tracker = createExportTracker(api.session);
    trackers.set(api, tracker);
  }
  return tracker;
}

const noRequest = () => null;

/** Solicitação atual e o rastreador, para atualizá-la. */
export function useExportTracker(): [ExportRequest | null, ExportTracker] {
  const tracker = exportTrackerFor(useApi());
  const request = useSyncExternalStore(tracker.subscribe, tracker.get, noRequest);
  return [request, tracker];
}
