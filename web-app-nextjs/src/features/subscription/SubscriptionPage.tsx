"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { cancelSubscription, getSubscription, resumeSubscription } from "@/client/api/account-api";
import type { ActiveHabitChoice, PlanInfo, Subscription } from "@/client/api/models";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { formatLongDate } from "@/shared/dates/pt-br-dates";
import { ConfirmDialog, type ConfirmDialogData } from "@/shared/dialog/ConfirmDialog";
import { useReloadTriggers } from "@/shared/reload-triggers";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { SIMULATED_PAYMENT_NOTICE, SimulatedCheckout } from "./SimulatedCheckout";
import { subscriptionError } from "./subscription-errors";
import styles from "./SubscriptionPage.module.css";

/**
 * Limites para descrever o plano que a pessoa não tem, pois `/me/plan` só informa o atual.
 * Fonte: docs/produto/planos-e-limites.md.
 */
const PLAN_LIMITS = {
  FREE: { activeHabits: 1, dailyLogsPerHabit: 1 },
  PREMIUM: { activeHabits: 30, dailyLogsPerHabit: 5 },
} as const;

interface State {
  subscription: Subscription;
  plan: PlanInfo;
  choice: ActiveHabitChoice | null;
}

interface PendingAction {
  data: ConfirmDialogData;
  request: () => Promise<Subscription>;
  done: () => void;
}

/** Tela Assinatura: planos, assinatura, cancelamento e retomada (porte do `SubscriptionPage` do Angular). */
export function SubscriptionPage() {
  const api = useApi();
  const router = useRouter();
  const [state, setState] = useState<State | null>(null);
  const [busy, setBusy] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [status, setStatus] = useState("");
  const [restored, setRestored] = useState(false);
  const [pending, setPending] = useState<PendingAction | null>(null);
  const loading = useRef<AbortController | null>(null);

  const reload = useCallback(() => {
    loading.current?.abort();
    const controller = new AbortController();
    loading.current = controller;
    const { signal } = controller;
    Promise.all([
      getSubscription(api, signal),
      api.plan(signal),
      api.activeHabitChoice(signal).catch(() => null),
    ]).then(
      ([subscription, plan, choice]) => {
        if (signal.aborted) return;
        setLoadError("");
        setState({ subscription, plan, choice });
      },
      () => {
        if (!signal.aborted) setLoadError("Não foi possível carregar sua assinatura. Confira sua conexão.");
      },
    );
  }, [api]);

  useEffect(() => {
    reload();
    return () => loading.current?.abort();
  }, [reload]);
  useReloadTriggers(reload);
  // A tela fica guardada oculta ao sair dela; a confirmação de uma ação anterior não deve reaparecer.
  useResetOnHide(() => {
    setStatus("");
    setRestored(false);
  });

  const premium = state?.plan.plan === "PREMIUM";
  const choicePending = !!state?.choice?.pending;
  const plans = (["FREE", "PREMIUM"] as const).map((id) => {
    const current = state?.plan.plan === id;
    const limits = current && state ? state.plan.limits : PLAN_LIMITS[id];
    return {
      id,
      current,
      name: id === "FREE" ? "Gratuito" : "Premium",
      habits: limits.activeHabits,
      logs: limits.dailyLogsPerHabit,
    };
  });

  function clearMessages(): void {
    setError("");
    setStatus("");
  }

  function failed(err: unknown): void {
    setBusy(false);
    setError(subscriptionError(err));
    // A recusa costuma indicar que a assinatura mudou em outro lugar.
    api.notifyAccountChanged();
    reload();
  }

  async function runPending(action: PendingAction): Promise<void> {
    setPending(null);
    setBusy(true);
    try {
      await action.request();
      setBusy(false);
      action.done();
      reload();
    } catch (err) {
      failed(err);
    }
  }

  // Estado anterior à assinatura, guardado ao confirmar (antes do pedido), para decidir o que mostrar depois.
  const beforeSubscribe = useRef({ wasPending: false, hadHidden: false });

  function subscribed(): void {
    setBusy(false);
    // Quem estava preso na escolha do hábito volta direto para o app.
    if (beforeSubscribe.current.wasPending) {
      router.replace("/hoje");
      return;
    }
    setRestored(beforeSubscribe.current.hadHidden);
    setStatus("Premium ativado. Nenhuma cobrança foi feita.");
    reload();
  }

  function cancel(): void {
    if (busy) return;
    clearMessages();
    setPending({
      data: {
        title: "Cancelar a assinatura?",
        message:
          "O Premium continua até o fim do período. Depois, você passa ao plano gratuito e escolhe 1 hábito para seguir; os demais ficam guardados por 3 meses e então são removidos, a menos que você assine novamente.",
        confirm: "Cancelar assinatura",
      },
      request: () => cancelSubscription(api),
      done: () => setStatus("Assinatura cancelada. O Premium segue ativo até o fim do período."),
    });
  }

  function resume(): void {
    if (busy) return;
    clearMessages();
    setPending({
      data: {
        title: "Desfazer o cancelamento?",
        message: "A assinatura volta a ser renovada ao fim do período. O pagamento é simulado e nada é cobrado.",
        confirm: "Desfazer cancelamento",
        destructive: false,
      },
      request: () => resumeSubscription(api),
      done: () => setStatus("Cancelamento desfeito."),
    });
  }

  const subscription = state?.subscription;
  const end = subscription?.periodEndAt;

  return (
    <div className={styles.page}>
      <Link className={styles.back} href={choicePending ? "/escolher-habito" : "/mais"}>
        <span aria-hidden="true">‹</span> {choicePending ? "Voltar à escolha do hábito" : "Mais"}
      </Link>

      <header className={styles.header}>
        <h1>{premium ? "Sua assinatura" : "Dê o próximo passo"}</h1>
        {state && <p className={blocks.muted}>Você está no plano {premium ? "Premium" : "gratuito"}.</p>}
      </header>

      {loadError && (
        <p className={blocks.error} role="alert">
          {loadError}{" "}
          <button type="button" className={blocks.text} onClick={reload}>
            Tentar novamente
          </button>
        </p>
      )}

      {state && subscription ? (
        <>
          <p className={blocks.notice}>{SIMULATED_PAYMENT_NOTICE}</p>

          <p className={blocks.status} role="status">
            {status}
          </p>
          {restored && (
            <p className={blocks.status}>
              Os hábitos guardados voltaram como arquivados. <Link href="/habitos">Reative-os em Hábitos</Link>.
            </p>
          )}
          {error && (
            <p className={blocks.error} role="alert">
              {error}
            </p>
          )}

          {choicePending ? (
            <p className={blocks.notice}>
              Você ainda não escolheu o hábito do plano gratuito. Assinando agora, seus hábitos continuam ativos.
            </p>
          ) : (
            !premium &&
            !!subscription.hiddenHabitCount && (
              <p className={blocks.notice}>
                {subscription.hiddenHabitCount}{" "}
                {subscription.hiddenHabitCount === 1 ? "hábito guardado" : "hábitos guardados"} até{" "}
                {formatLongDate(subscription.removalAt)}. Assinando antes dessa data, eles voltam como arquivados.
              </p>
            )
          )}

          <div className={styles.plans}>
            {plans.map((plan) => (
              <section
                key={plan.id}
                className={`${blocks.panel} ${styles.plan} ${plan.id === "PREMIUM" ? styles.premium : ""}`}
                aria-labelledby={`plan-${plan.id}`}
              >
                <div className={styles.planHeading}>
                  <h2 id={`plan-${plan.id}`}>{plan.name}</h2>
                  {plan.current && <span className={styles.badge}>Seu plano</span>}
                </div>
                <ul className={styles.features}>
                  <li>{plan.habits === 1 ? "1 hábito ativo" : `Até ${plan.habits} hábitos ativos`}</li>
                  <li>
                    {plan.logs === 1 ? "1 registro por hábito por dia" : `Até ${plan.logs} registros por hábito por dia`}
                  </li>
                </ul>
                {plan.id === "PREMIUM" &&
                  (!premium ? (
                    <SimulatedCheckout
                      className={styles.planButton}
                      busy={busy}
                      onStart={() => {
                        clearMessages();
                        beforeSubscribe.current = { wasPending: choicePending, hadHidden: !!subscription.hiddenHabitCount };
                        setBusy(true);
                      }}
                      onSubscribed={subscribed}
                      onFailed={failed}
                    />
                  ) : (
                    <>
                      {end && (
                        <p>
                          {subscription.cancelAtPeriodEnd
                            ? `Cancelada. O Premium vale até ${formatLongDate(end)}.`
                            : `Válida até ${formatLongDate(end)}, com renovação automática.`}
                        </p>
                      )}
                      {subscription.cancelAtPeriodEnd ? (
                        <button type="button" className={`${blocks.button} ${styles.planButton}`} disabled={busy} onClick={resume}>
                          Desfazer cancelamento
                        </button>
                      ) : (
                        <button type="button" className={`${blocks.stroked} ${styles.planButton}`} disabled={busy} onClick={cancel}>
                          Cancelar assinatura
                        </button>
                      )}
                    </>
                  ))}
              </section>
            ))}
          </div>

          <p className={`${blocks.muted} ${styles.footnote}`}>
            Os dois planos têm o relatório simples e a solicitação dos seus dados. Você pode cancelar o Premium quando quiser.
          </p>
        </>
      ) : (
        !loadError && (
          <p className={blocks.muted} role="status">
            Carregando…
          </p>
        )
      )}

      <ConfirmDialog
        data={pending?.data ?? null}
        onConfirm={() => pending && void runPending(pending)}
        onClose={() => setPending(null)}
      />
    </div>
  );
}
