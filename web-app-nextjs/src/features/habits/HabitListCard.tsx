"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { Habit } from "@/client/api/habit-models";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { CategoryIcon } from "@/shared/category-icon/CategoryIcon";
import { MAX_GOAL, MIN_GOAL, WEEKDAYS, activeDays, daysLabel, goalLabel } from "./habit-form";
import styles from "./HabitListCard.module.css";

export interface HabitListCardProps {
  habit: Habit;
  /** Modo "Remover vários": o card inteiro vira um botão de seleção. */
  bulk: boolean;
  selected: boolean;
  /** Aberto no painel: a edição rápida fica oculta para não haver duas versões. */
  editing: boolean;
  busy: boolean;
  onPick: () => void;
  onDayToggle: (day: number) => void;
  onGoalChange: (goal: number | undefined) => void;
  onEdit: () => void;
  onArchive: () => void;
  onRemove: () => void;
}

/** Card da lista de hábitos, com a edição rápida de dias e meta. */
export function HabitListCard(props: HabitListCardProps) {
  const { habit, bulk, selected, editing, busy } = props;
  const goalField = useRef<HTMLInputElement>(null);
  const [invalidGoal, setInvalidGoal] = useState(false);
  const savedGoal = String(habit.goal ?? "");

  // Volta ao valor salvo sempre que o hábito é recarregado (inclusive depois de uma recusa).
  useEffect(() => {
    if (goalField.current) goalField.current.value = savedGoal;
  }, [habit, savedGoal]);

  const meta = [habit.category, goalLabel(habit)].filter(Boolean).join(" · ");
  const summary = (
    <>
      <CategoryIcon category={habit.category} />
      <span className={styles.text}>
        <span className={styles.name} title={habit.name}>
          {habit.name}
        </span>
        {meta && <span className={styles.meta}>{meta}</span>}
      </span>
    </>
  );

  if (bulk) {
    return (
      <button type="button" className={styles.select} aria-pressed={selected} onClick={props.onPick}>
        {summary}
      </button>
    );
  }

  function commitGoal(field: HTMLInputElement): void {
    const value = field.value === "" ? undefined : Math.round(Number(field.value) * 1000) / 1000;
    const invalid = field.validity.badInput || (value !== undefined && !(value >= MIN_GOAL && value <= MAX_GOAL));
    setInvalidGoal(invalid);
    if (invalid || busy || value === (habit.goal ?? undefined)) {
      field.value = savedGoal;
      return;
    }
    props.onGoalChange(value);
  }

  const days = activeDays(habit);
  return (
    <article className={`${styles.card} ${editing ? styles.editing : ""}`}>
      <Link className={styles.open} href={`/habitos/${encodeURIComponent(habit.id)}`} aria-label={`Ver detalhes e histórico de ${habit.name}`}>
        {summary}
        <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
          <path d="M9 6l6 6-6 6" />
        </svg>
      </Link>
      {habit.description && <p className={styles.description}>{habit.description}</p>}

      {editing ? (
        <p className={styles.hint}>Editando no painel.</p>
      ) : (
        <>
          <div className={styles.days} role="group" aria-label={`Dias de ${habit.name}`}>
            {WEEKDAYS.map((day) => (
              <button
                key={day.id}
                type="button"
                aria-label={day.name}
                aria-pressed={days.includes(day.id)}
                aria-disabled={busy}
                onClick={() => props.onDayToggle(day.id)}
              >
                {day.short}
              </button>
            ))}
          </div>
          <div className={styles.quick}>
            <label>
              <span>{habit.unit ? `Meta (${habit.unit})` : habit.goal ? "Meta" : "Duração (minutos)"}</span>
              <input
                ref={goalField}
                type="number"
                min={MIN_GOAL}
                step="any"
                inputMode="decimal"
                defaultValue={savedGoal}
                readOnly={busy}
                aria-invalid={invalidGoal}
                onBlur={(event) => commitGoal(event.currentTarget)}
                onKeyDown={(event) => {
                  if (event.key === "Enter") commitGoal(event.currentTarget);
                }}
              />
            </label>
            <span className={styles.tag}>{daysLabel(habit)}</span>
          </div>
          {invalidGoal && (
            <p className={styles.error} role="alert">
              Informe um número maior que zero.
            </p>
          )}
        </>
      )}

      <div className={styles.actions}>
        <button type="button" className={blocks.text} aria-label={`Editar detalhes de ${habit.name}`} onClick={props.onEdit}>
          Editar detalhes
        </button>
        <button type="button" className={blocks.text} aria-label={`Arquivar ${habit.name}`} onClick={props.onArchive}>
          Arquivar
        </button>
        <button type="button" className={`${blocks.text} ${blocks.danger}`} aria-label={`Remover ${habit.name}`} onClick={props.onRemove}>
          Remover
        </button>
      </div>
    </article>
  );
}
