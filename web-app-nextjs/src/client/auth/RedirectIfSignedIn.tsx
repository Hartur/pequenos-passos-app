"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { returnPathOrDefault } from "./return-url";
import { useApi, useSession } from "./AppProviders";

/**
 * Nas telas Entrar, Cadastro e Recuperar senha, leva quem já está logado para dentro do aplicativo.
 * Também conclui o login: assim que a sessão começa, vai para o `returnUrl` validado ou para Hoje.
 * O formulário aparece enquanto isso, para não atrasar quem não tem sessão.
 */
export function RedirectIfSignedIn() {
  const api = useApi();
  const router = useRouter();
  const { status } = useSession();

  useEffect(() => {
    if (status === "unknown") {
      void api.restoreSession();
    } else if (status === "signed-in") {
      const returnUrl = new URLSearchParams(window.location.search).get("returnUrl");
      router.replace(returnPathOrDefault(returnUrl));
    }
  }, [api, router, status]);

  return null;
}
