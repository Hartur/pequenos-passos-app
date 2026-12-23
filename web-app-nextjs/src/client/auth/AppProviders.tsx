"use client";

import { useRouter } from "next/navigation";
import { createContext, useContext, useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import { createApiClient, type ApiClient } from "../api/api-client";
import { createSessionStore, UNKNOWN_SESSION, type SessionSnapshot } from "./session-store";

// Um só cliente por página do navegador: o token fica em memória e o refresh é compartilhado.
let browserClient: ApiClient | null = null;
let navigator: (path: string) => void = (path) => window.location.assign(path);

function getBrowserApiClient(): ApiClient {
  browserClient ??= createApiClient({ session: createSessionStore(), navigate: (path) => navigator(path) });
  return browserClient;
}

const ApiContext = createContext<ApiClient | null>(null);

/** Fornece o cliente da API às telas e liga a navegação do cliente ao roteador do Next.js. */
export function AppProviders({ children }: { children: ReactNode }) {
  const router = useRouter();
  const [api] = useState(getBrowserApiClient);
  useEffect(() => {
    navigator = (path) => router.replace(path);
  }, [router]);
  return <ApiContext.Provider value={api}>{children}</ApiContext.Provider>;
}

/** Fornece um cliente específico; usado pelos testes de componentes. */
export function ApiProvider({ client, children }: { client: ApiClient; children: ReactNode }) {
  return <ApiContext.Provider value={client}>{children}</ApiContext.Provider>;
}

/** Cliente da API (`/api/v1`) com o token em memória. Só para componentes cliente. */
export function useApi(): ApiClient {
  const api = useContext(ApiContext);
  if (!api) throw new Error("useApi precisa estar dentro de <AppProviders>.");
  return api;
}

const serverSnapshot = (): SessionSnapshot => UNKNOWN_SESSION;

/** Estado atual da sessão; no servidor e na hidratação é sempre `unknown`. */
export function useSession(): SessionSnapshot {
  const { session } = useApi();
  return useSyncExternalStore(session.subscribe, session.getSnapshot, serverSnapshot);
}
