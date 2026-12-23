"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import type { Habit, HabitWrite } from "@/client/api/habit-models";
import blocks from "@/shared/account-blocks/AccountBlocks.module.css";
import { dateKey } from "@/shared/records/record-state";
import {
  CATEGORY_CHOICES,
  MAX_GOAL,
  MIN_GOAL,
  UNIT_SUGGESTIONS,
  WEEKDAYS,
  activeDays,
  categoryChoiceOf,
  resolveCategory,
  scheduleOf,
  toHabitWrite,
  toggledDays,
  type CategoryChoice,
} from "./habit-form";
import styles from "./HabitEditor.module.css";

export interface HabitEditorProps {
  /** `null` cria um hábito. Recrie o componente (`key`) para trocar de hábito. */
  habit: Habit | null;
  saving: boolean;
  error: string;
  /** Muda quando a página pede o foco de volta no painel já aberto. */
  focusRequest: number;
  onSave: (habit: HabitWrite) => void;
  onCancel: () => void;
  onRemove: () => void;
}

const NAME_MAX = 80;

/** Painel de criação e edição de um hábito. */
export function HabitEditor({ habit, saving, error, focusRequest, onSave, onCancel, onRemove }: HabitEditorProps) {
  const section = useRef<HTMLElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const initialCategory = categoryChoiceOf(habit?.category);
  const [name, setName] = useState(habit?.name ?? "");
  const [category, setCategory] = useState<CategoryChoice>(initialCategory);
  const [otherCategory, setOtherCategory] = useState(
    initialCategory === "Outro" && habit?.category !== "Outro" ? (habit?.category ?? "") : "",
  );
  const [goal, setGoal] = useState(habit?.goal != null ? String(habit.goal) : "");
  /** Texto que o navegador não entende chega ao campo como vazio e apagaria a meta. */
  const [badGoal, setBadGoal] = useState(false);
  const [unit, setUnit] = useState(habit?.unit ?? "");
  const [description, setDescription] = useState(habit?.description ?? "");
  const [context, setContext] = useState(habit?.context ?? "");
  const [startDate, setStartDate] = useState(() => habit?.startDate ?? dateKey(new Date()));
  const [days, setDays] = useState<number[]>(() => (habit ? activeDays(habit) : WEEKDAYS.map((day) => day.id)));
  const [submitted, setSubmitted] = useState(false);

  // Em uma coluna o painel pode estar fora da janela: rola só se o título não estiver à vista.
  useEffect(() => {
    const title = heading.current;
    if (!title) return;
    const { top, bottom } = title.getBoundingClientRect();
    // 64 px: cabeçalho fixo do celular.
    if (top < 64 || bottom > window.innerHeight || top === bottom) section.current?.scrollIntoView?.({ block: "start" });
    title.focus({ preventScroll: true });
  }, [focusRequest]);

  const goalNumber = goal.trim() === "" ? null : Number(goal);
  const invalidGoal = badGoal || (goalNumber !== null && !(goalNumber >= MIN_GOAL && goalNumber <= MAX_GOAL));
  const invalidName = !name.trim() || name.length > NAME_MAX;
  const invalidStart = !/^\d{4}-\d{2}-\d{2}$/.test(startDate);

  function submit(event: FormEvent): void {
    event.preventDefault();
    setSubmitted(true);
    if (saving || invalidName || invalidGoal || invalidStart || !days.length) return;
    onSave({
      // Horário e outros campos sem controle no painel seguem como estão.
      ...(habit ? toHabitWrite(habit) : {}),
      name: name.trim(),
      category: resolveCategory(category, otherCategory, habit?.category),
      goal: goalNumber === null ? undefined : Math.round(goalNumber * 1000) / 1000,
      unit: unit.trim(),
      description: description.trim(),
      context: context.trim(),
      startDate,
      ...scheduleOf(days),
    });
  }

  return (
    <section ref={section} className={styles.panel} aria-labelledby="editor-title">
      <header className={styles.header}>
        <h2 id="editor-title" ref={heading} tabIndex={-1}>
          {habit ? "Editar hábito" : "Novo hábito"}
        </h2>
        {habit && (
          <button type="button" className={styles.remove} disabled={saving} onClick={onRemove}>
            Excluir hábito
          </button>
        )}
      </header>

      <form className={styles.form} onSubmit={submit} noValidate>
        <div className={styles.field}>
          <label htmlFor="habit-name">Nome</label>
          <input
            id="habit-name"
            type="text"
            maxLength={NAME_MAX}
            required
            placeholder="Ler antes de dormir"
            value={name}
            aria-invalid={submitted && invalidName}
            aria-describedby="habit-name-help"
            onChange={(event) => setName(event.target.value)}
          />
          <p id="habit-name-help" className={styles.help}>
            <span>Nomes curtos são mais fáceis de ler na lista.</span>
            <span>
              {name.length}/{NAME_MAX}
            </span>
          </p>
          {submitted && invalidName && (
            <p className={styles.error} role="alert">
              Informe o nome do hábito.
            </p>
          )}
        </div>

        <div className={styles.field}>
          <span className={styles.label} id="habit-type">
            Tipo (opcional)
          </span>
          <div className={styles.chips} role="group" aria-labelledby="habit-type">
            {CATEGORY_CHOICES.map((choice) => (
              <button
                key={choice}
                type="button"
                className={styles.chip}
                aria-pressed={category === choice}
                onClick={() => setCategory((current) => (current === choice ? "" : choice))}
              >
                {choice}
              </button>
            ))}
          </div>
          {category === "Outro" && (
            <>
              <label htmlFor="habit-category">Nome do tipo (opcional)</label>
              <input id="habit-category" type="text" maxLength={40} value={otherCategory} onChange={(event) => setOtherCategory(event.target.value)} />
            </>
          )}
        </div>

        <div className={styles.pair}>
          <div className={styles.field}>
            <label htmlFor="habit-goal">Meta diária (opcional)</label>
            <input
              id="habit-goal"
              type="number"
              min={MIN_GOAL}
              step="any"
              inputMode="decimal"
              value={goal}
              aria-invalid={invalidGoal}
              onChange={(event) => {
                setBadGoal(event.target.validity.badInput);
                setGoal(event.target.value);
              }}
            />
          </div>
          <div className={styles.field}>
            <label htmlFor="habit-unit">Unidade (opcional)</label>
            <input
              id="habit-unit"
              type="text"
              maxLength={40}
              list="habit-units"
              autoComplete="off"
              value={unit}
              onChange={(event) => setUnit(event.target.value)}
            />
            <datalist id="habit-units">
              {UNIT_SUGGESTIONS.map((suggestion) => (
                <option key={suggestion} value={suggestion} />
              ))}
            </datalist>
          </div>
        </div>
        {invalidGoal && (
          <p className={styles.error} role="alert">
            A meta precisa ser um número de 0,001 a 999.999.999.
          </p>
        )}

        <div className={styles.field}>
          <span className={styles.label} id="habit-days">
            Dias da semana
          </span>
          <div className={styles.chips} role="group" aria-labelledby="habit-days">
            {WEEKDAYS.map((day) => (
              <button
                key={day.id}
                type="button"
                className={`${styles.chip} ${styles.day}`}
                aria-label={day.name}
                aria-pressed={days.includes(day.id)}
                onClick={() => setDays((current) => toggledDays(current, day.id))}
              >
                {day.short}
              </button>
            ))}
          </div>
          <p className={styles.help} aria-live="polite">
            <span>Frequência: {days.length === 7 ? "todos os dias" : "dias selecionados"}</span>
            {days.length < 7 && (
              <button type="button" className={styles.link} onClick={() => setDays(WEEKDAYS.map((day) => day.id))}>
                Marcar todos os dias
              </button>
            )}
          </p>
          {!days.length && (
            <p className={styles.error} role="alert">
              Escolha ao menos um dia da semana.
            </p>
          )}
        </div>

        <div className={styles.field}>
          <label htmlFor="habit-description">Descrição (opcional)</label>
          <textarea id="habit-description" rows={2} maxLength={500} value={description} onChange={(event) => setDescription(event.target.value)} />
        </div>
        <div className={styles.field}>
          <label htmlFor="habit-context">Contexto (opcional)</label>
          <input
            id="habit-context"
            type="text"
            maxLength={500}
            placeholder="Onde ou quando você costuma fazer"
            value={context}
            onChange={(event) => setContext(event.target.value)}
          />
        </div>
        <div className={styles.field}>
          <label htmlFor="habit-start">Data de início</label>
          <input id="habit-start" type="date" required value={startDate} onChange={(event) => setStartDate(event.target.value)} />
          {submitted && invalidStart && (
            <p className={styles.error} role="alert">
              Informe a data de início.
            </p>
          )}
        </div>

        {error && (
          <p className={styles.error} role="alert">
            {error}
          </p>
        )}

        <div className={styles.actions}>
          <button type="button" className={blocks.stroked} onClick={onCancel}>
            Cancelar
          </button>
          <button type="submit" className={blocks.button} disabled={saving}>
            {saving ? "Salvando…" : "Salvar hábito"}
          </button>
        </div>
      </form>
    </section>
  );
}
