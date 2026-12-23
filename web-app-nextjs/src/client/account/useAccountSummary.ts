"use client";

import { useEffect, useState } from "react";
import type { PlanInfo, Profile } from "../api/models";
import { useApi, useSession } from "../auth/AppProviders";
import { accountLabels, type AccountLabels } from "./account-labels";

/**
 * Nome e plano da pessoa logada, para a navegação (porte do `AccountSummary` do Angular). Recarrega ao
 * voltar para a aba, ao recuperar a conexão e quando uma tela avisa `api.notifyAccountChanged()`.
 * Uma falha ao recarregar mantém o que já estava na tela.
 */
export function useAccountSummary(): AccountLabels {
  const api = useApi();
  const signedIn = useSession().status === "signed-in";
  const [state, setState] = useState<{ profile: Profile | null; plan: PlanInfo | null; loading: boolean }>({
    profile: null,
    plan: null,
    loading: true,
  });

  useEffect(() => {
    if (!signedIn) return;
    let controller: AbortController | null = null;

    function load(): void {
      controller?.abort();
      const current = new AbortController();
      controller = current;
      void Promise.all([
        api.profile(current.signal).catch(() => null),
        api.plan(current.signal).catch(() => null),
      ]).then(([profile, plan]) => {
        if (current.signal.aborted) return;
        setState((previous) => ({
          profile: profile ?? previous.profile,
          plan: plan ?? previous.plan,
          loading: false,
        }));
      });
    }

    function onVisibility(): void {
      if (document.visibilityState === "visible") load();
    }

    load();
    const stopAccount = api.onAccountChanged(load);
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("online", load);
    return () => {
      controller?.abort();
      stopAccount();
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("online", load);
      // Ao sair, os dados da conta anterior não ficam na tela.
      setState({ profile: null, plan: null, loading: true });
    };
  }, [api, signedIn]);

  return accountLabels(state.profile, state.plan, state.loading);
}
