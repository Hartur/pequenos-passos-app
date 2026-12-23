"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { useAccountSummary } from "@/client/account/useAccountSummary";
import type { PlanInfo } from "@/client/api/models";
import type { Habit, HabitWrite } from "@/client/api/habit-models";
import { apiCode, archiveHabit, deleteHabit, listHabits, saveHabit, unarchiveHabit } from "@/client/api/habits-api";
import { useApi } from "@/client/auth/AppProviders";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { ConfirmDialog } from "@/shared/dialog/ConfirmDialog";
import { OfflineNotice } from "@/shared/online/OfflineNotice";
import { useReloadTriggers } from "@/shared/reload-triggers";
import { useResetOnHide } from "@/shared/reset-on-hide";
import { CategoryIcon } from "@/shared/category-icon/CategoryIcon";
import { HabitEditor } from "./HabitEditor";
import { activeDays, habitErrorMessage, limitMessage, scheduleOf, toHabitWrite, toggledDays, withGoal } from "./habit-form";
import { HabitListCard } from "./HabitListCard";
import styles from "./HabitsPage.module.css";

/** O que o painel está editando; `key` recria o formulário a cada abertura. */
interface EditorTarget {
  id: string | null;
  key: number;
}

/** Pedido vindo da URL (`?novo` ou `?editar=id`), atendido depois da carga. */
interface UrlRequest {
  create: boolean;
  edit: string | null;
}

function toggledSet(set: ReadonlySet<string>, value: string, present: boolean): ReadonlySet<string> {
  const next = new Set(set);
  if (present) next.add(value);
  else next.delete(value);
  return next;
}

/** Tela Hábitos: lista, painel de criação e edição, edição rápida, arquivar e remover vários. */
export function HabitsPage() {
  const api = useApi();
  const router = useRouter();
  const params = useSearchParams();
  const account = useAccountSummary();

  const [habits, setHabits] = useState<Habit[] | null>(null);
  const [plan, setPlan] = useState<PlanInfo | null>(null);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [status, setStatus] = useState("");
  const [limitNotice, setLimitNotice] = useState("");
  const [bulk, setBulk] = useState(false);
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [deleting, setDeleting] = useState(false);
  const [busy, setBusy] = useState<ReadonlySet<string>>(new Set());
  const [target, setTargetState] = useState<EditorTarget | null>(null);
  const [saving, setSaving] = useState(false);
  const [editorError, setEditorError] = useState("");
  const [focusRequest, setFocusRequest] = useState(0);
  const [confirming, setConfirming] = useState<Habit[] | null>(null);

  const [initialRequest] = useState<UrlRequest | null>(() => {
    const create = params.has("novo");
    const edit = params.get("editar");
    return create || edit ? { create, edit } : null;
  });
  const pending = useRef(initialRequest);
  const busyRef = useRef(new Set<string>());
  const controllerRef = useRef<AbortController | null>(null);
  const nextKey = useRef(0);
  const opener = useRef<HTMLElement | null>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const createButton = useRef<HTMLButtonElement>(null);
  /** Foco a mover depois da próxima renderização (o elemento pode ainda não existir). */
  const focusAfterRender = useRef<(() => void) | null>(null);
  // Atualizado junto com o estado: uma carga que termina antes da renderização já vê o painel atual.
  const targetRef = useRef(target);
  const setTarget = (next: EditorTarget | null) => {
    targetRef.current = next;
    setTargetState(next);
  };
  const onLoaded = useRef<(list: Habit[], currentPlan: PlanInfo | null) => void>(() => {});

  // Recarregar a página não deve reabrir o painel.
  useEffect(() => {
    if (initialRequest) router.replace("/habitos");
  }, [initialRequest, router]);

  const active = (habits ?? []).filter((habit) => !habit.archivedAt);
  const archived = (habits ?? []).filter((habit) => !!habit.archivedAt);
  const editingHabit = active.find((habit) => habit.id === target?.id) ?? null;

  function clearMessages(): void {
    setError("");
    setStatus("");
    setLimitNotice("");
  }

  function open(id: string | null): void {
    opener.current = document.activeElement as HTMLElement | null;
    setBulk(false);
    setSelected(new Set());
    setEditorError("");
    setSaving(false);
    nextKey.current += 1;
    setTarget({ id, key: nextKey.current });
  }

  function openCreate(list: Habit[] = active, currentPlan: PlanInfo | null = plan): void {
    clearMessages();
    const limit = currentPlan?.limits.activeHabits;
    if (limit !== undefined && list.length >= limit) {
      setLimitNotice(limitMessage(limit));
      return;
    }
    open(null);
  }

  function openEdit(habit: Habit): void {
    clearMessages();
    if (targetRef.current?.id === habit.id) setFocusRequest((value) => value + 1);
    else open(habit.id);
  }

  const load = useCallback(() => {
    controllerRef.current?.abort();
    const controller = new AbortController();
    controllerRef.current = controller;
    Promise.all([listHabits(api, controller.signal), api.plan(controller.signal).catch(() => null)]).then(
      ([list, currentPlan]) => {
        if (controller.signal.aborted) return;
        setLoadError("");
        setHabits(list);
        if (currentPlan) setPlan(currentPlan);
        onLoaded.current(list, currentPlan);
      },
      () => {
        if (controller.signal.aborted) return;
        setLoadError("Não foi possível carregar seus hábitos. Confira sua conexão.");
      },
    );
  }, [api]);

  /** Depois de cada carga: confere o painel aberto e atende o pedido da URL. */
  function afterLoad(list: Habit[], currentPlan: PlanInfo | null): void {
    const activeList = list.filter((habit) => !habit.archivedAt);
    const editing = targetRef.current?.id;
    // O hábito em edição pode ter sido excluído ou arquivado em outro lugar.
    if (editing && !activeList.some((habit) => habit.id === editing)) {
      setTarget(null);
      setError("O hábito que estava em edição não está mais entre os ativos.");
    }
    const request = pending.current;
    pending.current = null;
    if (!request) return;
    if (request.create) {
      openCreate(activeList, currentPlan);
      return;
    }
    const habit = activeList.find((item) => item.id === request.edit);
    if (habit) {
      clearMessages();
      open(habit.id);
    }
  }

  useEffect(() => {
    onLoaded.current = afterLoad;
    const focus = focusAfterRender.current;
    focusAfterRender.current = null;
    focus?.();
  });

  useEffect(() => {
    load();
    return () => controllerRef.current?.abort();
  }, [load]);
  useReloadTriggers(load);
  // A tela fica guardada oculta ao sair dela; avisos e confirmações de ações anteriores não devem reaparecer.
  useResetOnHide(clearMessages);

  function retry(): void {
    setLoadError("");
    load();
  }

  function closeEditor(): void {
    setTarget(null);
    const previous = opener.current;
    focusAfterRender.current = () =>
      (previous?.isConnected && previous !== document.body ? previous : createButton.current)?.focus();
  }

  function replace(habit: Habit): void {
    setHabits((current) => {
      if (!current) return current;
      return current.some((item) => item.id === habit.id) ? current.map((item) => (item.id === habit.id ? habit : item)) : [...current, habit];
    });
  }

  function refusal(failure: unknown, fallback: string): string {
    // A recusa por limite indica que o plano ou o uso mudaram em outro lugar.
    if (apiCode(failure) === "PLAN_LIMIT_ACTIVE_HABITS" || apiCode(failure) === "VERSION_CONFLICT") {
      if (apiCode(failure) === "PLAN_LIMIT_ACTIVE_HABITS") api.notifyAccountChanged();
      load();
    }
    return habitErrorMessage(failure, fallback);
  }

  function save(write: HabitWrite): void {
    setSaving(true);
    setEditorError("");
    const key = target?.key;
    saveHabit(api, write).then(
      (habit) => {
        setSaving(false);
        replace(habit);
        setStatus(`Hábito “${habit.name}” salvo.`);
        if (targetRef.current?.key === key) closeEditor();
        load();
      },
      (failure: unknown) => {
        setSaving(false);
        setEditorError(refusal(failure, "Não foi possível salvar. Confira os dados e tente novamente."));
      },
    );
  }

  function act(habit: Habit, request: () => Promise<Habit>, done: string, fallback: string): void {
    if (busyRef.current.has(habit.id)) return;
    clearMessages();
    busyRef.current.add(habit.id);
    setBusy(new Set(busyRef.current));
    const release = () => {
      busyRef.current.delete(habit.id);
      setBusy(new Set(busyRef.current));
    };
    request().then(
      (updated) => {
        release();
        // O painel não edita arquivados: fecha antes, para nunca virar criação.
        if (updated.archivedAt && targetRef.current?.id === updated.id) {
          setTarget(null);
          focusAfterRender.current = () => heading.current?.focus();
        }
        replace(updated);
        setStatus(done);
        load();
      },
      (failure: unknown) => {
        release();
        const message = refusal(failure, fallback);
        if (apiCode(failure) === "PLAN_LIMIT_ACTIVE_HABITS") setLimitNotice(message);
        else setError(message);
        // Descarta o que a tela mostrava a mais que o salvo.
        setHabits((current) => current?.map((item) => (item.id === habit.id ? { ...item } : item)) ?? null);
        load();
      },
    );
  }

  function toggleDay(habit: Habit, day: number): void {
    const days = toggledDays(activeDays(habit), day);
    if (!days.length) {
      clearMessages();
      setError("Um hábito precisa de ao menos um dia da semana.");
      return;
    }
    act(habit, () => saveHabit(api, { ...toHabitWrite(habit), ...scheduleOf(days) }), `“${habit.name}” atualizado.`, "Não foi possível salvar a alteração.");
  }

  function changeGoal(habit: Habit, goal: number | undefined): void {
    act(habit, () => saveHabit(api, withGoal(habit, goal)), `“${habit.name}” atualizado.`, "Não foi possível salvar a alteração.");
  }

  function toggleBulk(): void {
    clearMessages();
    const next = !bulk;
    setBulk(next);
    setSelected(new Set());
    if (next) setTarget(null);
  }

  function confirmRemoval(list: Habit[]): void {
    if (!list.length || deleting) return;
    clearMessages();
    setConfirming(list);
  }

  async function remove(ids: string[]): Promise<void> {
    setDeleting(true);
    const removed = new Set<string>();
    // Um de cada vez: a API serializa as alterações da conta, e uma falha não interrompe as demais.
    for (const id of ids) {
      try {
        await deleteHabit(api, id);
        removed.add(id);
      } catch (failure) {
        if (apiCode(failure) === "HABIT_NOT_FOUND") removed.add(id);
      }
    }
    setDeleting(false);
    const failed = ids.length - removed.size;
    setHabits((current) => current?.filter((habit) => !removed.has(habit.id)) ?? null);
    setBulk(false);
    setSelected(new Set());
    if (targetRef.current?.id && removed.has(targetRef.current.id)) setTarget(null);
    if (failed) {
      setError(
        ids.length === 1
          ? "Não foi possível excluir o hábito. A lista foi atualizada."
          : `Não foi possível excluir ${failed} de ${ids.length} hábitos. A lista foi atualizada.`,
      );
    } else {
      setStatus(ids.length === 1 ? "Hábito excluído." : `${ids.length} hábitos excluídos.`);
    }
    focusAfterRender.current = () => heading.current?.focus();
    load();
  }

  const loaded = habits !== null;
  const count = active.length;
  const countLabel = [`${count} ${count === 1 ? "hábito ativo" : "hábitos ativos"}`, account.planLabel].filter(Boolean).join(" · ");
  const freeLimit = plan?.plan === "FREE" ? plan.limits.activeHabits : undefined;
  const one = confirming?.length === 1;

  return (
    <div className={styles.page}>
      <header className={styles.heading}>
        <div>
          <h1 ref={heading} tabIndex={-1}>
            Seus hábitos
          </h1>
          {loaded && <p>{countLabel}</p>}
        </div>
        <div className={styles.headingActions}>
          {(bulk || active.length > 0) && (
            <button type="button" className={blocks.stroked} disabled={deleting} onClick={toggleBulk}>
              {bulk ? "Cancelar seleção" : "Remover vários"}
            </button>
          )}
          <button type="button" ref={createButton} className={blocks.button} disabled={!loaded} onClick={() => openCreate()}>
            <span aria-hidden="true">＋&nbsp;</span>Novo hábito
          </button>
        </div>
      </header>

      <OfflineNotice message="Sem conexão. É preciso estar online para alterar seus hábitos." />
      <p className="sr-only" role="status">
        {status}
      </p>
      {limitNotice && (
        <div className={styles.notice} role="status">
          <span>{limitNotice}</span> <Link href="/mais">Ver planos</Link>
        </div>
      )}
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      {loadError && (
        <div className={styles.error} role="alert">
          <span>{loadError}</span>
          <button type="button" className={blocks.stroked} onClick={retry}>
            Tentar novamente
          </button>
        </div>
      )}

      {loaded ? (
        <div className={`${styles.columns} ${target ? styles.two : ""}`}>
          {/* O painel vem antes no DOM para ficar no topo quando há uma só coluna. */}
          {target && (
            <div className={styles.editor}>
              <HabitEditor
                key={target.key}
                habit={editingHabit}
                saving={saving}
                error={editorError}
                focusRequest={focusRequest}
                onSave={save}
                onCancel={closeEditor}
                onRemove={() => editingHabit && confirmRemoval([editingHabit])}
              />
            </div>
          )}

          <div className={styles.lists}>
            <section aria-labelledby="active-title">
              <h2 id="active-title" className="sr-only">
                Hábitos ativos
              </h2>
              {bulk && (
                <p className={styles.hint} role="status">
                  {selected.size} {selected.size === 1 ? "selecionado" : "selecionados"}. Toque ou clique nos hábitos para selecionar.
                </p>
              )}
              {active.length ? (
                <ul className={styles.cards}>
                  {active.map((habit) => (
                    <li key={habit.id}>
                      <HabitListCard
                        habit={habit}
                        bulk={bulk}
                        selected={selected.has(habit.id)}
                        editing={target?.id === habit.id}
                        busy={busy.has(habit.id)}
                        onPick={() => setSelected((current) => toggledSet(current, habit.id, !current.has(habit.id)))}
                        onDayToggle={(day) => toggleDay(habit, day)}
                        onGoalChange={(goal) => changeGoal(habit, goal)}
                        onEdit={() => openEdit(habit)}
                        onArchive={() =>
                          act(habit, () => archiveHabit(api, habit.id), `“${habit.name}” foi arquivado.`, "Não foi possível arquivar o hábito.")
                        }
                        onRemove={() => confirmRemoval([habit])}
                      />
                    </li>
                  ))}
                </ul>
              ) : (
                <p className={styles.empty}>Você ainda não tem hábitos ativos.</p>
              )}
              {freeLimit !== undefined && (
                <p className={styles.planNote}>
                  No plano Gratuito você mantém {freeLimit} {freeLimit === 1 ? "hábito ativo" : "hábitos ativos"}. O Premium permite até 30.
                </p>
              )}
            </section>

            {bulk && selected.size > 0 && (
              <div className={styles.bulkBar}>
                <button
                  type="button"
                  className={`${blocks.button} ${blocks.danger}`}
                  disabled={deleting}
                  onClick={() => confirmRemoval(active.filter((habit) => selected.has(habit.id)))}
                >
                  Excluir {selected.size} {selected.size === 1 ? "hábito" : "hábitos"}
                </button>
              </div>
            )}

            {!bulk && archived.length > 0 && (
              <section aria-labelledby="archived-title">
                <h2 id="archived-title">Arquivados</h2>
                <ul className={styles.archived}>
                  {archived.map((habit) => (
                    <li key={habit.id}>
                      <CategoryIcon category={habit.category} />
                      <Link href={`/habitos/${encodeURIComponent(habit.id)}`} aria-label={`Ver detalhes e histórico de ${habit.name}`}>
                        {habit.name}
                      </Link>
                      <button
                        type="button"
                        className={blocks.stroked}
                        aria-label={`Reativar ${habit.name}`}
                        aria-disabled={busy.has(habit.id)}
                        onClick={() =>
                          act(habit, () => unarchiveHabit(api, habit.id), `“${habit.name}” foi reativado.`, "Não foi possível reativar o hábito.")
                        }
                      >
                        Reativar
                      </button>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </div>
        </div>
      ) : (
        !loadError && (
          <p className={styles.loading} role="status">
            Carregando seus hábitos…
          </p>
        )
      )}

      <ConfirmDialog
        data={
          confirming && {
            title: one ? `Excluir “${confirming[0].name}”?` : `Excluir ${confirming.length} hábitos?`,
            message: `${one ? "O hábito e os registros dele" : "Os hábitos e os registros deles"} serão removidos. Não é possível desfazer.`,
            confirm: one ? "Excluir hábito" : `Excluir ${confirming.length} hábitos`,
          }
        }
        onClose={() => setConfirming(null)}
        onConfirm={() => {
          const list = confirming ?? [];
          setConfirming(null);
          void remove(list.map((habit) => habit.id));
        }}
      />
    </div>
  );
}
