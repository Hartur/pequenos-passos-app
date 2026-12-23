import type { PlanInfo, Profile } from "../api/models";

export interface AccountLabels {
  /** Nome para as iniciais do avatar; `null` sem nome. */
  name: string | null;
  nameLabel: string;
  planLabel: string;
  premium: boolean;
}

/** Textos da conta na navegação, iguais aos do `AccountSummary` do Angular. */
export function accountLabels(profile: Profile | null, plan: PlanInfo | null, loading: boolean): AccountLabels {
  const name = profile?.displayName?.trim() || null;
  let nameLabel: string;
  if (name) nameLabel = name;
  else if (profile) nameLabel = "Sua conta";
  else nameLabel = loading ? "Carregando…" : "Conta indisponível";

  let planLabel: string;
  if (plan) planLabel = plan.plan === "PREMIUM" ? "Plano Premium" : "Plano Gratuito";
  else planLabel = loading ? "" : "Plano indisponível";

  return { name, nameLabel, planLabel, premium: plan?.plan === "PREMIUM" };
}
