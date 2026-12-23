"use client";

import { useEffect, type ReactNode } from "react";
import { reloadAt } from "./full-navigation";
import { LOGIN_PATH, loginPathFor } from "./return-url";
import { useApi, useSession } from "./AppProviders";

/**
 * Guarda das telas internas (porte do `authGuard` do Angular). Sem token em memória, tenta recuperar a
 * sessão pelo cookie; se não conseguir, leva ao login, que volta para esta página depois. Ao sair pela
 * própria conta, leva ao login sem retorno. Só mostra o conteúdo com a sessão ativa.
 *
 * A ida ao login é uma carga completa (`reloadAt`), não `router.replace`: com o `cacheComponents`, o App
 * Router guarda as rotas visitadas ocultas no `<Activity>`, e a próxima pessoa no mesmo navegador
 * encontraria o formulário de login preso em "Entrando…", com a senha anterior, e o estado das telas
 * internas da conta que saiu.
 *
 * É uma proteção de navegação: quem protege os dados é a API, que exige o token em cada pedido.
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const api = useApi();
  const { status, reason } = useSession();

  useEffect(() => {
    if (status === "unknown") {
      void api.restoreSession();
    } else if (status === "signed-out") {
      const current = `${window.location.pathname}${window.location.search}`;
      reloadAt(reason === "logout" ? LOGIN_PATH : loginPathFor(current));
    }
  }, [api, status, reason]);

  if (status !== "signed-in") {
    return (
      <p role="status" className="sr-only">
        Carregando…
      </p>
    );
  }
  return children;
}
