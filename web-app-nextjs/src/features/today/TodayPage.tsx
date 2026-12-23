"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { useAccountSummary } from "@/client/account/useAccountSummary";
import type { Habit, HabitLog } from "@/client/api/habit-models";
import { apiCode, deleteLog, saveLog } from "@/client/api/habits-api";
import { useApi } from "@/client/auth/AppProviders";
import buttons from "@/shared/button-styles/buttons.module.css";
import { addDays, capitalize, dateKey, parseDateKey, stateOf, weekOf } from "@/shared/records/record-state";
import { OfflineNotice } from "@/shared/reload/OfflineNotice";
import { useReloadOnReturn } from "@/shared/reload/useReloadOnReturn";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { HabitCard } from "./HabitCard";
import { LogDialog, type LogValues } from "./LogDialog";
import { logErrorMessage, shouldReloadAfter } from "./log-error";
import { loadToday, weekStates, type TodayItem, type TodaySnapshot } from "./today-data";
import styles from "./TodayPage.module.css";
import { WeekStrip } from "./WeekStrip";

/** O ano só aparece quando não é o atual. */
function longDate(key: string): string {
  const date = parseDateKey(key);
  const year = date.getFullYear() === new Date().getFullYear() ? undefined : "numeric";
  return capitalize(date.toLocaleDateString("pt-BR", { weekday: "long", day: "numeric", month: "long", year }));
}

function greetingFor(name: string | null): string {
  const hour = new Date().getHours();
  const greeting = hour < 12 ? "Bom dia" : hour < 18 ? "Boa tarde" : "Boa noite";
  const firstName = name?.split(/\s+/)[0];
  return firstName ? `${greeting}, ${firstName}` : greeting;
}

function summaryOf(items: readonly TodayItem[]) {
  const states = items.map((item) => stateOf(item.logs.at(-1)?.status));
  const count = (wanted: string) => states.filter((state) => state === wanted).length;
  const done = count("done");
  const partial = count("partial");
  const notDone = count("not-done");
  const none = count("none");
  return {
    states,
    title: `${done} de ${states.length} ${states.length === 1 ? "concluído" : "concluídos"}`,
    details: [
      partial ? `${partial} ${partial === 1 ? "parcial" : "parciais"}` : "",
      notDone ? `${notDone} ${notDone === 1 ? "não realizado" : "não realizados"}` : "",
      none ? `${none} sem registro` : "",
    ]
      .filter(Boolean)
      .join(" · "),
  };
}

const keyOf = (habit: Habit, date: string) => `${habit.id}:${date}`;

interface DetailTarget {
  item: TodayItem;
  date: string;
  /** Recria o diálogo a cada abertura. */
  key: number;
}

/** Tela Hoje: semana, dia em foco, registro em um clique e complemento opcional. */
export function TodayPage() {
  const api = useApi();
  const account = useAccountSummary();

  const [today, setToday] = useState(() => dateKey(new Date()));
  const [selected, setSelected] = useState(today);
  const todayRef = useRef(today);
  const selectedRef = useRef(selected);
  const [snapshot, setSnapshot] = useState<TodaySnapshot | null>(null);
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");
  const [busy, setBusy] = useState<ReadonlySet<string>>(new Set());
  const [detail, setDetail] = useState<DetailTarget | null>(null);
  // Refs: dois cliques seguidos precisam ver o mesmo estado, antes da próxima renderização.
  const busyRef = useRef(new Set<string>());
  /** Ids de registros novos ainda não confirmados: repetir a ação não cria outro registro. */
  const draftIds = useRef(new Map<string, string>());
  const controllerRef = useRef<AbortController | null>(null);
  const detailKey = useRef(0);

  const load = useCallback(
    (day: string) => {
      // Trocar de dia cancela a carga anterior.
      controllerRef.current?.abort();
      const controller = new AbortController();
      controllerRef.current = controller;
      loadToday(api, day, controller.signal).then(
        (result) => {
          if (controller.signal.aborted) return;
          setLoadError("");
          setSnapshot(result);
        },
        () => {
          if (controller.signal.aborted) return;
          setLoadError("Não foi possível carregar os dados. Confira sua conexão.");
        },
      );
    },
    [api],
  );

  const reload = useCallback(() => {
    const now = dateKey(new Date());
    // Depois da meia-noite, quem estava em "hoje" continua em hoje.
    if (now !== todayRef.current) {
      if (selectedRef.current === todayRef.current) {
        selectedRef.current = now;
        setSelected(now);
      }
      todayRef.current = now;
      setToday(now);
    }
    load(selectedRef.current);
  }, [load]);

  useEffect(() => {
    load(selectedRef.current);
    return () => controllerRef.current?.abort();
  }, [load]);
  useReloadOnReturn(reload);

  function retry(): void {
    setLoadError("");
    reload();
  }

  function selectDay(day: string): void {
    setActionError("");
    selectedRef.current = day;
    setSelected(day);
    reload();
  }

  function setBusyKey(key: string, value: boolean): void {
    if (value) busyRef.current.add(key);
    else busyRef.current.delete(key);
    setBusy(new Set(busyRef.current));
  }

  /** Atualiza a tela de imediato e recarrega, para a semana acompanhar. */
  function updateLogs(habit: Habit, date: string, change: (logs: HabitLog[]) => HabitLog[]): void {
    setSnapshot((current) =>
      current?.date !== date
        ? current
        : { ...current, items: current.items.map((item) => (item.habit.id === habit.id ? { ...item, logs: change(item.logs) } : item)) },
    );
    reload();
  }

  async function write(habit: Habit, date: string, current: HabitLog | undefined, values: LogValues): Promise<HabitLog> {
    const key = keyOf(habit, date);
    const id = current?.id ?? draftIds.current.get(key) ?? crypto.randomUUID();
    if (!current) draftIds.current.set(key, id);
    setBusyKey(key, true);
    try {
      const log = await saveLog(api, habit.id, {
        ...values,
        id,
        date,
        occurredAt: current?.occurredAt,
        timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      });
      draftIds.current.delete(key);
      updateLogs(habit, date, (logs) =>
        logs.some((entry) => entry.id === log.id) ? logs.map((entry) => (entry.id === log.id ? log : entry)) : [...logs, log],
      );
      return log;
    } catch (error) {
      // A recusa indica que os dados mudaram em outro lugar.
      if (shouldReloadAfter(error)) reload();
      throw error;
    } finally {
      setBusyKey(key, false);
    }
  }

  async function remove(habit: Habit, log: HabitLog): Promise<void> {
    const key = keyOf(habit, log.date);
    const removed = () => updateLogs(habit, log.date, (logs) => logs.filter((entry) => entry.id !== log.id));
    setBusyKey(key, true);
    try {
      await deleteLog(api, habit.id, log.id);
      removed();
    } catch (error) {
      // Já excluído em outra aba: o resultado é o mesmo.
      if (apiCode(error) === "HABIT_LOG_NOT_FOUND") removed();
      else {
        setActionError(logErrorMessage(error));
        if (shouldReloadAfter(error)) reload();
      }
    } finally {
      setBusyKey(key, false);
    }
  }

  const future = selected > today;

  /** Conclui o hábito ou, se já concluído, exclui o registro. */
  function toggle({ habit, logs }: TodayItem): void {
    const date = selectedRef.current;
    if (date > todayRef.current || busyRef.current.has(keyOf(habit, date))) return;
    setActionError("");
    const last = logs.at(-1);
    if (last?.status === "DONE") {
      void remove(habit, last);
      return;
    }
    // A API substitui o registro inteiro: os detalhes já informados são reenviados.
    write(habit, date, last, {
      status: "DONE",
      quantity: habit.goal ? Math.max(last?.quantity ?? 0, habit.goal) : last?.quantity,
      durationMinutes: last?.durationMinutes,
      observation: last?.observation,
    }).catch((error: unknown) => setActionError(logErrorMessage(error)));
  }

  function openDetail(item: TodayItem): void {
    if (selectedRef.current > todayRef.current) return;
    setActionError("");
    detailKey.current += 1;
    setDetail({ item, date: selectedRef.current, key: detailKey.current });
  }

  // Só o que corresponde ao dia em foco, para nunca registrar na data errada.
  const view = snapshot?.date === selected ? snapshot : null;
  const week = weekOf(selected);
  const states = snapshot && week.includes(snapshot.date) ? weekStates(snapshot, week) : [];
  const weekLabel = new Intl.DateTimeFormat("pt-BR", { day: "numeric", month: "long", year: "numeric" }).formatRange(
    parseDateKey(week[0]),
    parseDateKey(week[6]),
  );
  const selectedLabel = longDate(selected).toLowerCase();
  const hasActiveHabits = !!view?.habits.some((habit) => !habit.archivedAt);
  const summary = summaryOf(view?.items ?? []);

  return (
    <div className={styles.page}>
      <header className={styles.heading}>
        <div className={styles.title}>
          <p>{longDate(today)}</p>
          <h1 title={account.name ?? ""}>{greetingFor(account.name)}</h1>
        </div>
        <Link href="/habitos?novo=1" className={buttons.outlined}>
          <span aria-hidden="true">＋&nbsp;</span>Novo hábito
        </Link>
      </header>

      <OfflineNotice message="Sem conexão. É preciso estar online para registrar." />

      <nav className={styles.weekNav} aria-label="Semana">
        <button type="button" className={buttons.outlined} aria-label="Semana anterior" onClick={() => selectDay(addDays(selected, -7))}>
          <span aria-hidden="true">‹</span>
        </button>
        <p aria-live="polite">{weekLabel}</p>
        <button type="button" className={buttons.outlined} aria-label="Próxima semana" onClick={() => selectDay(addDays(selected, 7))}>
          <span aria-hidden="true">›</span>
        </button>
      </nav>

      <WeekStrip days={week} states={states} selected={selected} today={today} onPick={selectDay} />

      {selected !== today && (
        <div className={styles.notice} role="status">
          <span>
            {future ? `Visualizando ${selectedLabel}. Dias futuros não podem ser registrados.` : `Registrando ${selectedLabel}`}
          </span>
          <button type="button" onClick={() => selectDay(todayRef.current)}>
            Voltar para hoje
          </button>
        </div>
      )}

      {actionError && (
        <p className={styles.error} role="alert">
          {actionError}
        </p>
      )}
      {loadError && (
        <div className={styles.error} role="alert">
          <span>{loadError}</span>
          <button type="button" className={buttons.outlined} onClick={retry}>
            Tentar novamente
          </button>
        </div>
      )}

      {view ? (
        view.items.length ? (
          <div className={styles.columns}>
            <section className={styles.list} aria-labelledby="habits-title">
              <h2 id="habits-title">Hábitos do dia</h2>
              {view.items.map((item) => (
                <HabitCard
                  key={item.habit.id}
                  item={item}
                  premium={account.premium}
                  busy={busy.has(keyOf(item.habit, selected))}
                  locked={future}
                  onToggle={() => toggle(item)}
                  onDetail={() => openDetail(item)}
                />
              ))}
            </section>
            <aside className={styles.summary} aria-label="Resumo do dia">
              <p className={styles.day}>{selected === today ? "Resumo de hoje" : `Resumo de ${selectedLabel}`}</p>
              <p className={styles.total} data-testid="summary-total">
                {summary.title}
              </p>
              {summary.details && <p>{summary.details}</p>}
              <div className={styles.segments} aria-hidden="true">
                {summary.states.map((state, index) => (
                  <span key={index} data-state={state}>
                    <i />
                    <LogStatusIcon state={state} />
                  </span>
                ))}
              </div>
              <p>Pequenos passos também contam.</p>
            </aside>
          </div>
        ) : (
          <div className={styles.empty}>
            {hasActiveHabits ? (
              <>
                <h2>Nenhum hábito neste dia</h2>
                <p>Não há hábitos programados para este dia.</p>
                <Link href="/habitos" className={buttons.outlined}>
                  Ver meus hábitos
                </Link>
              </>
            ) : (
              <>
                <h2>Comece com um hábito</h2>
                <p>Você ainda não tem hábitos ativos.</p>
                <Link href="/habitos?novo=1" className={buttons.filled}>
                  Criar hábito
                </Link>
              </>
            )}
          </div>
        )
      ) : (
        !loadError && (
          <p className={styles.loading} role="status">
            Carregando seus hábitos…
          </p>
        )
      )}

      {detail && (
        <LogDialog
          key={detail.key}
          habit={detail.item.habit}
          log={detail.item.logs.at(-1)}
          when={detail.date === today ? "Hoje" : longDate(detail.date)}
          save={(values) => write(detail.item.habit, detail.date, detail.item.logs.at(-1), values)}
          errorMessage={logErrorMessage}
          onClose={() => setDetail(null)}
        />
      )}
    </div>
  );
}
