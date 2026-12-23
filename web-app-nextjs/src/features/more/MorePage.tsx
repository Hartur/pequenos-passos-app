"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { getSubscription, updateProfile } from "@/client/api/account-api";
import type { PlanInfo, Profile, Subscription } from "@/client/api/models";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { formatLongDate } from "@/shared/dates/pt-br-dates";
import { useReloadTriggers } from "@/shared/reload-triggers";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { UserAvatar } from "@/shared/user-avatar/UserAvatar";
import { profileError } from "./account-errors";
import { DataExport } from "./DataExport";
import { DeleteAccountDialog } from "./DeleteAccountDialog";
import { PasswordDialog } from "./PasswordDialog";
import styles from "./MorePage.module.css";

type AccountDialog = "password" | "delete" | null;

/** Tela Mais: perfil, plano, segurança, meus dados (LGPD) e conta (porte do `MorePage` do Angular). */
export function MorePage() {
  const api = useApi();
  const [profile, setProfile] = useState<Profile | null>(null);
  const [plan, setPlan] = useState<PlanInfo | null>(null);
  const [subscription, setSubscription] = useState<Subscription | null>(null);
  const [choicePending, setChoicePending] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [status, setStatus] = useState("");

  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [timezone, setTimezone] = useState("");
  const [attempted, setAttempted] = useState(false);
  const [dialog, setDialog] = useState<AccountDialog>(null);

  const dataHeading = useRef<HTMLHeadingElement>(null);
  const nameInput = useRef<HTMLInputElement>(null);
  const editButton = useRef<HTMLButtonElement>(null);
  // O formulário e o botão se substituem na tela: sem isso o foco do teclado se perde.
  const focusAfterRender = useRef<"name" | "edit" | null>(null);
  const loading = useRef<AbortController | null>(null);

  const reload = useCallback(() => {
    loading.current?.abort();
    const controller = new AbortController();
    loading.current = controller;
    const { signal } = controller;
    void Promise.all([
      api.profile(signal).catch(() => null),
      api.plan(signal).catch(() => null),
      getSubscription(api, signal).catch(() => null),
      api.activeHabitChoice(signal).catch(() => null),
    ]).then(([nextProfile, nextPlan, nextSubscription, choice]) => {
      if (signal.aborted) return;
      // Uma falha ao recarregar mantém o que já estava na tela.
      if (nextProfile) setProfile(nextProfile);
      if (nextPlan) setPlan(nextPlan);
      if (nextSubscription) setSubscription(nextSubscription);
      if (choice) setChoicePending(choice.pending);
      setLoadError(nextProfile && nextPlan && nextSubscription ? "" : "Não foi possível carregar todas as informações da conta.");
    });
  }, [api]);

  useEffect(() => {
    reload();
    const stop = api.onAccountChanged(reload);
    return () => {
      stop();
      loading.current?.abort();
    };
  }, [api, reload]);
  useReloadTriggers(reload);
  // A tela fica guardada oculta ao sair dela; a confirmação de um salvamento anterior não deve reaparecer.
  useResetOnHide(() => setStatus(""));

  useEffect(() => {
    if (window.location.hash === "#meus-dados") dataHeading.current?.focus();
  }, []);

  useEffect(() => {
    if (focusAfterRender.current === "name") nameInput.current?.focus();
    if (focusAfterRender.current === "edit") editButton.current?.focus();
    focusAfterRender.current = null;
  }, [editing]);

  function edit(): void {
    if (!profile) return;
    setStatus("");
    setFormError("");
    setAttempted(false);
    setDisplayName(profile.displayName ?? "");
    setTimezone(profile.timezone);
    focusAfterRender.current = "name";
    setEditing(true);
  }

  function stopEditing(): void {
    focusAfterRender.current = "edit";
    setEditing(false);
  }

  const nameInvalid = displayName.trim().length === 0 || displayName.length > 80;
  const timezoneInvalid = timezone.trim().length === 0 || timezone.length > 64;

  async function saveProfile(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (saving) return;
    setAttempted(true);
    if (nameInvalid || timezoneInvalid) return;
    setSaving(true);
    setFormError("");
    try {
      const saved = await updateProfile(api, displayName.trim(), timezone.trim());
      setSaving(false);
      setProfile(saved);
      stopEditing();
      setStatus("Perfil atualizado.");
    } catch (err) {
      setSaving(false);
      setFormError(profileError(err));
    }
  }

  async function logout(): Promise<void> {
    // `logout` encerra a sessão mesmo quando a API falha; a guarda leva ao login com uma carga completa.
    try {
      await api.logout();
    } catch {
      // A sessão já foi encerrada no navegador.
    }
  }

  /** Alterar a senha e excluir a conta encerram a sessão quando concluídas. */
  function accountDialogDone(): void {
    setDialog(null);
    api.session.signOut("logout");
  }

  const name = profile?.displayName?.trim() || null;

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <h1>Mais</h1>
        <p className={blocks.muted}>Seu perfil, seu plano e seus dados.</p>
      </header>

      {choicePending && (
        <p className={blocks.notice}>
          Falta escolher o hábito que continua no plano gratuito. <Link href="/escolher-habito">Escolher hábito</Link>
        </p>
      )}
      {loadError && (
        <p className={blocks.error} role="alert">
          {loadError}{" "}
          <button type="button" className={blocks.text} onClick={reload}>
            Tentar novamente
          </button>
        </p>
      )}
      <p className={blocks.status} role="status">
        {status}
      </p>

      <div className={styles.columns}>
        <div className={`${styles.column} ${styles.side}`}>
          <section className={`${blocks.panel} ${styles.profile}`} aria-labelledby="profile-title">
            <h2 id="profile-title" className="sr-only">
              Perfil
            </h2>
            <UserAvatar name={name} className={styles.avatar} />
            {!editing ? (
              <>
                <div className={styles.profileText}>
                  <p className={styles.name}>{name ?? "Sua conta"}</p>
                  <p className={blocks.muted}>{profile?.email}</p>
                  {profile && <p className={`${blocks.muted} ${styles.meta}`}>Fuso horário: {profile.timezone}</p>}
                </div>
                <button ref={editButton} type="button" className={blocks.stroked} disabled={!profile} onClick={edit}>
                  Editar perfil
                </button>
                <p className={`${blocks.muted} ${styles.meta}`}>Foto de perfil ainda não está disponível.</p>
              </>
            ) : (
              <form className={styles.form} onSubmit={saveProfile} noValidate>
                <div className={blocks.field}>
                  <label htmlFor="profile-name">Nome de exibição</label>
                  <input
                    ref={nameInput}
                    id="profile-name"
                    className={blocks.input}
                    maxLength={80}
                    autoComplete="name"
                    value={displayName}
                    onChange={(event) => setDisplayName(event.target.value)}
                    aria-invalid={attempted && nameInvalid}
                    aria-describedby={attempted && nameInvalid ? "profile-name-error" : undefined}
                  />
                  {attempted && nameInvalid && (
                    <p id="profile-name-error" className={blocks.fieldError}>
                      Informe um nome.
                    </p>
                  )}
                </div>
                <div className={blocks.field}>
                  <label htmlFor="profile-timezone">Fuso horário</label>
                  <input
                    id="profile-timezone"
                    className={blocks.input}
                    maxLength={64}
                    value={timezone}
                    onChange={(event) => setTimezone(event.target.value)}
                    aria-invalid={attempted && timezoneInvalid}
                    aria-describedby={attempted && timezoneInvalid ? "profile-timezone-error" : undefined}
                  />
                  {attempted && timezoneInvalid && (
                    <p id="profile-timezone-error" className={blocks.fieldError}>
                      Informe o fuso horário.
                    </p>
                  )}
                </div>
                {formError && (
                  <p className={blocks.error} role="alert">
                    {formError}
                  </p>
                )}
                <div className={blocks.actions}>
                  <button type="submit" className={blocks.button} disabled={saving}>
                    Salvar perfil
                  </button>
                  <button type="button" className={blocks.stroked} disabled={saving} onClick={stopEditing}>
                    Cancelar
                  </button>
                </div>
              </form>
            )}
          </section>

          <PlanCard plan={plan} subscription={subscription} choicePending={choicePending} loadFailed={!!loadError} />
        </div>

        <div className={`${styles.column} ${styles.main}`}>
          <section className={blocks.panel} aria-labelledby="security-title">
            <h2 id="security-title">Segurança</h2>
            <p className={blocks.muted}>Troque a senha de acesso. As sessões abertas são encerradas.</p>
            <button type="button" className={blocks.stroked} onClick={() => setDialog("password")}>
              Alterar senha
            </button>
          </section>
          <section className={blocks.panel} aria-labelledby="meus-dados">
            <h2 ref={dataHeading} id="meus-dados" tabIndex={-1}>
              Meus dados
            </h2>
            <DataExport />
          </section>
          <section className={blocks.panel} aria-labelledby="account-title">
            <h2 id="account-title">Conta</h2>
            <div className={blocks.actions}>
              <button type="button" className={blocks.stroked} onClick={() => void logout()}>
                Sair da conta
              </button>
              <button type="button" className={`${blocks.text} ${blocks.danger}`} onClick={() => setDialog("delete")}>
                Excluir conta
              </button>
            </div>
          </section>
        </div>
      </div>

      <PasswordDialog open={dialog === "password"} onClose={() => setDialog(null)} onDone={accountDialogDone} />
      <DeleteAccountDialog open={dialog === "delete"} onClose={() => setDialog(null)} onDone={accountDialogDone} />
    </div>
  );
}

const plural = (count: number | undefined, one: string, many: string) => (count === 1 ? one : many);

function PlanCard({
  plan,
  subscription,
  choicePending,
  loadFailed,
}: {
  plan: PlanInfo | null;
  subscription: Subscription | null;
  choicePending: boolean;
  loadFailed: boolean;
}) {
  if (!plan) {
    return (
      <section className={styles.plan} aria-labelledby="plan-title">
        <h2 id="plan-title">Seu plano</h2>
        <p>{loadFailed ? "Plano indisponível." : "Carregando…"}</p>
      </section>
    );
  }
  const habits = plan.limits.activeHabits;
  const logs = plan.limits.dailyLogsPerHabit;
  const premium = plan.plan === "PREMIUM";
  const end = subscription?.periodEndAt;
  return (
    <section className={styles.plan} aria-labelledby="plan-title">
      <span className={styles.badge}>{premium ? "Premium" : "Gratuito"}</span>
      <h2 id="plan-title">
        {choicePending
          ? "Escolha de hábito pendente"
          : `${plan.usage.activeHabits} de ${habits} ${plural(habits, "hábito em uso", "hábitos em uso")}`}
      </h2>
      <p>
        Até {logs} {plural(logs, "registro", "registros")} por hábito por dia. Registros feitos hoje: {plan.usage.dailyLogs}.
      </p>
      {premium ? (
        <>
          {end && (
            <p>
              {subscription.cancelAtPeriodEnd
                ? `Assinatura cancelada. O Premium vale até ${formatLongDate(end)}.`
                : `Assinatura ativa até ${formatLongDate(end)}, com renovação automática.`}
            </p>
          )}
          <p>Pagamento simulado: nenhuma cobrança é feita.</p>
          <Link className={styles.planLink} href="/assinatura">
            Gerenciar assinatura
          </Link>
        </>
      ) : (
        <>
          {!!subscription?.hiddenHabitCount && (
            <p>
              {subscription.hiddenHabitCount}{" "}
              {plural(subscription.hiddenHabitCount, "hábito guardado", "hábitos guardados")} até{" "}
              {formatLongDate(subscription.removalAt)}.
            </p>
          )}
          <Link className={`${styles.planLink} ${styles.highlight}`} href="/assinatura">
            Conhecer o Premium
          </Link>
        </>
      )}
    </section>
  );
}
