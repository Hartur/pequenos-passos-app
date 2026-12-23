"use client";

import { useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { LOGIN_PATH, loginPathFor } from "./return-url";
import { useApi, useSession } from "./AppProviders";

/**
 * Guarda das telas internas (porte do `authGuard` do Angular). Sem token em memória, tenta recuperar a
 * sessão pelo cookie; se não conseguir, leva ao login, que volta para esta página depois. Ao sair pela
 * própria conta, leva ao login sem retorno. Só mostra o conteúdo com a sessão ativa.
 *
 * É uma proteção de navegação: quem protege os dados é a API, que exige o token em cada pedido.
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const api = useApi();
  const router = useRouter();
  const { status, reason } = useSession();

  useEffect(() => {
    if (status === "unknown") {
      void api.restoreSession();
    } else if (status === "signed-out") {
      const current = `${window.location.pathname}${window.location.search}`;
      router.replace(reason === "logout" ? LOGIN_PATH : loginPathFor(current));
    }
  }, [api, router, status, reason]);

  if (status !== "signed-in") {
    return (
      <p role="status" className="sr-only">
        Carregando…
      </p>
    );
  }
  return children;
}
