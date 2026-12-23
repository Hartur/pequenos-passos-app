"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { Habit, HabitReport } from "@/client/api/habit-models";
import { dailyReport, listHabits } from "@/client/api/habits-api";
import { useApi } from "@/client/auth/AppProviders";
import buttons from "@/shared/button-styles/buttons.module.css";
import { dateKey } from "@/shared/records/record-state";
import { useReloadOnReturn } from "@/shared/reload/useReloadOnReturn";
import { buildRecords, reportStart, type Period } from "./records-data";
import { RecordsChart } from "./RecordsChart";
import styles from "./RecordsPage.module.css";
import { RecordsRecent } from "./RecordsRecent";

interface Snapshot {
  period: Period;
  today: string;
  habits: Habit[];
  report: HabitReport[];
}

/** Acima disso, os chips ficam recolhidos para não tomar a tela (o premium permite 30 hábitos). */
const VISIBLE_CHIPS = 6;

const PERIODS: ReadonlyArray<{ value: Period; label: string }> = [
  { value: "week", label: "Semana" },
  { value: "month", label: "Mês" },
  { value: "year", label: "Ano" },
];

/** Relatório simples por semana, mês ou ano, de todos os hábitos ativos ou de um só. */
export function RecordsPage() {
  const api = useApi();
  const [period, setPeriod] = useState<Period>("week");
  const periodRef = useRef(period);
  const [snapshot, setSnapshot] = useState<Snapshot | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [selection, setSelection] = useState("");
  const [expanded, setExpanded] = useState(false);
  const controllerRef = useRef<AbortController | null>(null);

  const load = useCallback(() => {
    // Trocar de período descarta a resposta do período anterior.
    controllerRef.current?.abort();
    const controller = new AbortController();
    controllerRef.current = controller;
    const requested = periodRef.current;
    const today = dateKey(new Date());
    Promise.all([listHabits(api, controller.signal), dailyReport(api, reportStart(requested, today), today, controller.signal)]).then(
      ([habits, report]) => {
        if (controller.signal.aborted) return;
        setSnapshot({ period: requested, today, habits, report: report.habits });
        setLoading(false);
      },
      () => {
        if (controller.signal.aborted) return;
        setLoading(false);
        setError("Não foi possível carregar o relatório. Confira sua conexão.");
      },
    );
  }, [api]);

  useEffect(() => {
    load();
    return () => controllerRef.current?.abort();
  }, [load]);

  const reload = useCallback(() => {
    setLoading(true);
    setError("");
    load();
  }, [load]);
  useReloadOnReturn(reload);

  function changePeriod(next: Period): void {
    if (next === periodRef.current) return;
    periodRef.current = next;
    setPeriod(next);
    reload();
  }

  const habits = (snapshot?.report ?? []).filter((habit) => !habit.archived);
  // Um hábito que saiu da lista volta o filtro para "Todos".
  const selected = habits.some((habit) => habit.id === selection) ? selection : "";
  const collapsible = habits.length > VISIBLE_CHIPS + 1;
  const chips = !collapsible || expanded ? habits : habits.filter((habit, index) => index < VISIBLE_CHIPS || habit.id === selected);
  const hiddenCount = habits.length - chips.length;
  const empty = !!snapshot && !habits.length;

  // Sempre no período dos dados recebidos, que pode ainda não ser o escolhido.
  let content = null;
  if (snapshot && habits.length) {
    const view = buildRecords(snapshot.habits, snapshot.report, snapshot.period, snapshot.today, selected);
    const name = habits.find((habit) => habit.id === selected)?.name ?? "Todos os hábitos";
    const unit = snapshot.period === "year" ? "Mês" : "Dia";
    const summary =
      `${name}, ${view.range}: ${view.counts.done} concluídos, ${view.counts.partial} parciais, ` +
      `${view.counts["not-done"]} não realizados, ${view.counts.none} sem registro`;
    content = { ...view, unit, summary, title: `${name} · por ${unit.toLowerCase()}`, period: snapshot.period };
  }

  return (
    <div className={styles.page}>
      <h1>Registros</h1>

      <div className={styles.toolbar}>
        {habits.length > 0 && (
          <div className={styles.chips} role="group" aria-label="Filtrar por hábito">
            <button type="button" className={styles.chip} aria-pressed={!selected} onClick={() => setSelection("")}>
              Todos
            </button>
            {chips.map((habit) => (
              <button
                key={habit.id}
                type="button"
                className={styles.chip}
                aria-pressed={selected === habit.id}
                title={habit.name}
                onClick={() => setSelection(habit.id)}
              >
                {habit.name}
              </button>
            ))}
            {collapsible && (
              <button type="button" className={`${styles.chip} ${styles.more}`} aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>
                {expanded ? "Mostrar menos" : `Mais ${hiddenCount} hábitos`}
              </button>
            )}
          </div>
        )}
        <div className={styles.periods} role="group" aria-label="Período">
          {PERIODS.map((option) => (
            <button key={option.value} type="button" aria-pressed={period === option.value} onClick={() => changePeriod(option.value)}>
              {option.label}
            </button>
          ))}
        </div>
      </div>

      {error && (
        <div className={styles.loadError} role="alert">
          <p>{error}</p>
          <button type="button" className={buttons.outlined} onClick={reload}>
            Tentar novamente
          </button>
        </div>
      )}
      {loading && (
        <p className={styles.loading} role="status">
          Carregando relatório…
        </p>
      )}

      {empty ? (
        <section className={`${styles.card} ${styles.empty}`}>
          <h2>Seu histórico vai aparecer aqui</h2>
          <p>Os registros dos seus hábitos ativos são mostrados por semana, mês e ano.</p>
          <Link href="/habitos" className={buttons.filled}>
            Ver hábitos
          </Link>
        </section>
      ) : (
        content &&
        // Depois de uma falha, dados de outro período não são mostrados sob o período escolhido.
        (!error || content.period === period) && (
          <div className={`${styles.report} ${content.period !== period ? styles.stale : ""}`} aria-busy={loading} data-testid="report">
            <dl className={styles.stats}>
              <div className={`${styles.card} ${styles.done}`}>
                <dt>Concluídos</dt>
                <dd data-testid="stat-done">{content.counts.done}</dd>
              </div>
              <div className={`${styles.card} ${styles.partial}`}>
                <dt>Parciais</dt>
                <dd>{content.counts.partial}</dd>
              </div>
              <div className={styles.card}>
                <dt>Taxa de conclusão</dt>
                <dd>{content.rate === null ? "—" : `${content.rate}%`}</dd>
              </div>
            </dl>
            <p className={styles.note}>Taxa: concluídos entre os dias de hábito programados ou com registro, até hoje.</p>

            <div className={styles.panels}>
              <section className={`${styles.card} ${styles.chartCard}`} aria-labelledby="chart-title">
                <header className={styles.chartHeader}>
                  <h2 id="chart-title" title={content.title}>
                    {content.title}
                  </h2>
                  <p>{content.range}</p>
                </header>
                {content.counts.none === content.total && <p className={styles.note}>Nenhum registro neste período.</p>}
                <RecordsChart buckets={content.buckets} summary={content.summary} unit={content.unit} />
              </section>
              <RecordsRecent days={content.recent} />
            </div>
          </div>
        )
      )}
    </div>
  );
}
