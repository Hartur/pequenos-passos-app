"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { chooseActiveHabit } from "@/client/api/account-api";
import { ApiRequestError } from "@/client/api/api-error";
import type { ActiveHabitChoice, ActiveHabitChoiceCandidate } from "@/client/api/models";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { BrandLogo } from "@/shared/brand-logo/BrandLogo";
import { CategoryIcon } from "@/shared/category-icon/CategoryIcon";
import { formatLongDate, formatShortDate } from "@/shared/dates/pt-br-dates";
import { ConfirmDialog } from "@/shared/dialog/ConfirmDialog";
import { useReloadTriggers } from "@/shared/reload-triggers";
import styles from "./ActiveHabitPage.module.css";

/**
 * Escolha obrigatória do hábito que continua ativo após o fim do premium (porte do `ActiveHabitPage`
 * do Angular). Depois da escolha, avisa a mudança de plano (`notifyAccountChanged`) e leva a Hoje.
 */
export function ActiveHabitPage() {
  const api = useApi();
  const router = useRouter();
  const [choice, setChoice] = useState<ActiveHabitChoice | null>(null);
  const [selected, setSelected] = useState("");
  const [confirming, setConfirming] = useState<ActiveHabitChoiceCandidate | null>(null);
  const [saving, setSaving] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const loading = useRef<AbortController | null>(null);

  const candidate = choice?.candidates.find((item) => item.id === selected);

  const reload = useCallback(() => {
    loading.current?.abort();
    const controller = new AbortController();
    loading.current = controller;
    api.activeHabitChoice(controller.signal).then(
      (next) => {
        if (controller.signal.aborted) return;
        setLoadError("");
        setChoice(next);
        // A escolha pode ter sido resolvida em outro lugar, inclusive por uma nova assinatura.
        if (!next.pending) router.replace("/hoje");
      },
      () => {
        if (!controller.signal.aborted) setLoadError("Não foi possível consultar a escolha do hábito.");
      },
    );
  }, [api, router]);

  useEffect(() => {
    reload();
    return () => loading.current?.abort();
  }, [reload]);
  useReloadTriggers(reload);

  function confirmChoice(): void {
    if (!candidate || saving) return;
    setError("");
    setConfirming(candidate);
  }

  async function choose(id: string): Promise<void> {
    setConfirming(null);
    setSaving(true);
    try {
      await chooseActiveHabit(api, id);
      router.replace("/hoje");
    } catch (err) {
      setSaving(false);
      if (err instanceof ApiRequestError && err.code === "ACTIVE_HABIT_ALREADY_CHOSEN") {
        router.replace("/hoje");
        return;
      }
      setError("Não foi possível registrar a escolha. Tente novamente.");
      reload();
    }
  }

  async function logout(): Promise<void> {
    // `logout` encerra a sessão mesmo quando a API falha; a guarda leva ao login.
    try {
      await api.logout();
    } catch {
      // A sessão já foi encerrada no navegador.
    }
  }

  return (
    <div className={styles.page}>
      <div className={styles.brand}>
        <BrandLogo />
        <span>Pequenos Passos</span>
      </div>

      <header className={styles.header}>
        <h1>Escolha seu hábito ativo</h1>
        <p className={blocks.muted}>
          Seu período Premium terminou. Para continuar no plano gratuito, escolha um hábito para manter ativo.
        </p>
      </header>

      <p className={blocks.notice}>
        Os demais hábitos deixarão de aparecer e ficarão guardados por 3 meses
        {choice?.removalAt ? `, até ${formatLongDate(choice.removalAt)}` : ""}. Depois disso, serão removidos, a menos que
        você assine novamente.
      </p>

      {loadError && (
        <p className={blocks.error} role="alert">
          {loadError}{" "}
          <button type="button" className={blocks.text} onClick={reload}>
            Tentar novamente
          </button>
        </p>
      )}

      {choice ? (
        <>
          <fieldset className={styles.candidates}>
            <legend className="sr-only">Hábito que continua ativo</legend>
            {choice.candidates.map((item) => (
              <label key={item.id} className={`${styles.candidate} ${selected === item.id ? styles.selected : ""}`}>
                <CategoryIcon category={item.category} />
                <input
                  type="radio"
                  name="active-habit"
                  value={item.id}
                  checked={selected === item.id}
                  onChange={() => setSelected(item.id)}
                />
                <span className={styles.text}>
                  <span className={styles.name}>{item.name}</span>
                  <span className={styles.meta}>
                    {item.category || "Sem categoria"} ·{" "}
                    {item.lastLogDate ? `Último registro em ${formatShortDate(item.lastLogDate)}` : "Sem registro"}
                  </span>
                </span>
              </label>
            ))}
          </fieldset>
          {error && (
            <p className={blocks.error} role="alert">
              {error}
            </p>
          )}
          <button
            type="button"
            className={`${blocks.button} ${styles.confirm}`}
            disabled={!candidate || saving}
            onClick={confirmChoice}
          >
            Confirmar escolha
          </button>
        </>
      ) : (
        !loadError && (
          <p className={blocks.muted} role="status">
            Carregando…
          </p>
        )
      )}

      <section className={blocks.panel} aria-labelledby="options-title">
        <h2 id="options-title">Outras opções</h2>
        <p className={blocks.muted}>Você também pode voltar ao Premium ou receber uma cópia dos seus dados pela LGPD.</p>
        <div className={blocks.actions}>
          <Link className={blocks.stroked} href="/assinatura">
            Assinar novamente
          </Link>
          <Link className={blocks.stroked} href="/mais#meus-dados">
            Solicitar meus dados
          </Link>
          <button type="button" className={blocks.text} onClick={() => void logout()}>
            Sair da conta
          </button>
        </div>
      </section>

      <ConfirmDialog
        data={
          confirming
            ? {
                title: `Manter “${confirming.name}”?`,
                message:
                  "Essa escolha não poderá ser trocada enquanto sua conta estiver no plano gratuito. Os demais hábitos ficarão guardados por 3 meses e depois serão removidos, a menos que você assine novamente.",
                confirm: "Manter este hábito",
                destructive: false,
              }
            : null
        }
        onConfirm={() => confirming && void choose(confirming.id)}
        onClose={() => setConfirming(null)}
      />
    </div>
  );
}
