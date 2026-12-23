"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { Habit, HabitLog } from "@/client/api/habit-models";
import { listHabits, listLogs } from "@/client/api/habits-api";
import { useApi } from "@/client/auth/AppProviders";
import buttons from "@/shared/button-styles/buttons.module.css";
import { dateKey, formatNumber, parseDateKey, STATE_LABELS, stateOf } from "@/shared/records/record-state";
import { useReloadOnReturn } from "@/shared/reload/useReloadOnReturn";
import { CategoryIcon } from "@/shared/status-icons/CategoryIcon";
import { LogStatusIcon } from "@/shared/status-icons/LogStatusIcon";
import { daysLabel, goalLabel } from "./habit-form";
import styles from "./HabitDetailPage.module.css";

/** A data de início pode mudar: o histórico não se limita a ela. */
const HISTORY_START = "2000-01-01";

function factsOf(habit: Habit): Array<{ label: string; value: string }> {
  return [
    { label: "Tipo", value: habit.category ?? "" },
    { label: "Frequência", value: daysLabel(habit) },
    { label: "Meta diária", value: goalLabel(habit).replace("Meta: ", "") },
    { label: "Horário", value: habit.preferredTime?.slice(0, 5) ?? "" },
    { label: "Início", value: habit.startDate.split("-").reverse().join("/") },
    { label: "Contexto", value: habit.context ?? "" },
  ].filter((fact) => fact.value);
}

function logDate(key: string): string {
  return parseDateKey(key).toLocaleDateString("pt-BR", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
}

/**
 * Detalhes e histórico de um hábito, inclusive arquivado. O id da rota só serve para achar o hábito na
 * lista da própria conta; o histórico é pedido com o id que a API devolveu.
 */
export function HabitDetailPage({ id }: { id: string }) {
  const api = useApi();
  const [habit, setHabit] = useState<Habit | null>(null);
  const [logs, setLogs] = useState<HabitLog[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const controllerRef = useRef<AbortController | null>(null);

  const load = useCallback(() => {
    controllerRef.current?.abort();
    const controller = new AbortController();
    controllerRef.current = controller;
    void (async () => {
      try {
        const found = (await listHabits(api, controller.signal)).find((item) => item.id === id);
        if (!found) {
          if (controller.signal.aborted) return;
          setHabit(null);
          setLoading(false);
          setError("Este hábito não foi encontrado.");
          return;
        }
        const history = await listLogs(api, found.id, HISTORY_START, dateKey(new Date()), controller.signal);
        if (controller.signal.aborted) return;
        setHabit(found);
        setLogs([...history].reverse());
        setError("");
        setLoading(false);
      } catch {
        if (controller.signal.aborted) return;
        // Uma falha ao recarregar mantém o que já estava na tela.
        setLoading(false);
        setError("Não foi possível carregar o hábito e o histórico. Confira sua conexão.");
      }
    })();
  }, [api, id]);

  useEffect(() => {
    load();
    return () => controllerRef.current?.abort();
  }, [load]);
  useReloadOnReturn(load);

  return (
    <div className={styles.page}>
      <Link className={`${buttons.text} ${styles.back}`} href="/habitos">
        <span aria-hidden="true">‹&nbsp;</span>Voltar para Hábitos
      </Link>

      {loading && (
        <p className={styles.box} role="status">
          Carregando detalhes e histórico…
        </p>
      )}
      {error && (
        <div className={styles.error} role="alert">
          <span>{error}</span>
          <button type="button" className={buttons.outlined} onClick={load}>
            Tentar novamente
          </button>
        </div>
      )}

      {habit && (
        <>
          <header className={styles.header}>
            <CategoryIcon category={habit.category} />
            <div className={styles.title}>
              <h1>{habit.name}</h1>
              {habit.description && <p>{habit.description}</p>}
            </div>
            {habit.archivedAt ? (
              <span className={styles.tag}>Arquivado</span>
            ) : (
              <Link className={buttons.outlined} href={`/habitos?${new URLSearchParams({ editar: habit.id }).toString()}`}>
                Editar hábito
              </Link>
            )}
          </header>

          <dl className={styles.facts}>
            {factsOf(habit).map((fact) => (
              <div key={fact.label}>
                <dt>{fact.label}</dt>
                <dd>{fact.value}</dd>
              </div>
            ))}
          </dl>

          <section aria-labelledby="history-title">
            <div className={styles.historyTitle}>
              <h2 id="history-title">Histórico de registros</h2>
              <span>
                {logs.length} {logs.length === 1 ? "registro" : "registros"}
              </span>
            </div>
            {!logs.length ? (
              <p className={styles.box}>Ainda não há registros para este hábito.</p>
            ) : (
              <ul className={styles.logs}>
                {logs.map((log) => {
                  const state = stateOf(log.status);
                  return (
                    <li key={log.id}>
                      <div className={styles.logHeader}>
                        <h3>{logDate(log.date)}</h3>
                        <span className={styles.status} data-state={state} data-testid="log-status">
                          <LogStatusIcon state={state} />
                          {STATE_LABELS[state]}
                        </span>
                      </div>
                      {(log.quantity != null || log.durationMinutes != null) && (
                        <dl className={styles.details}>
                          {log.quantity != null && (
                            <div>
                              <dt>Quantidade</dt>
                              <dd>
                                {formatNumber(log.quantity)} {habit.unit}
                              </dd>
                            </div>
                          )}
                          {log.durationMinutes != null && (
                            <div>
                              <dt>Duração</dt>
                              <dd>{log.durationMinutes} min</dd>
                            </div>
                          )}
                        </dl>
                      )}
                      {log.observation && (
                        <p className={styles.observation}>
                          <span>Anotação</span>
                          {log.observation}
                        </p>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        </>
      )}
    </div>
  );
}
