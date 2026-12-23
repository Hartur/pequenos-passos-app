import type { Habit, HabitLog } from "@/client/api/habit-models";
import { formatNumber, STATE_LABELS, stateOf } from "@/shared/records/record-state";

/** Categoria, meta e horário do hábito, separados por "·". */
export function habitMeta({ category, goal, unit, preferredTime }: Habit): string {
  return [category, goal ? `Meta: ${`${formatNumber(goal)} ${unit ?? ""}`.trim()}` : "", preferredTime?.slice(0, 5)]
    .filter(Boolean)
    .join(" · ");
}

/** Quantidade para a barra; `null` quando há um resultado sem quantidade informada. */
export function logAmount(habit: Habit, log: HabitLog | undefined): number | null {
  if (log?.quantity != null) return log.quantity;
  if (log?.status === "DONE") return habit.goal ?? null;
  return log?.status === "PARTIALLY_DONE" ? null : 0;
}

/** Estado em texto, com a quantidade feita: "Parcial · 5 de 10 páginas". */
export function progressText(habit: Habit, log: HabitLog | undefined): string {
  const { goal, unit } = habit;
  const label = STATE_LABELS[stateOf(log?.status)];
  const amount = logAmount(habit, log);
  if (goal && amount !== null) return `${label} · ${formatNumber(amount)} de ${formatNumber(goal)} ${unit ?? ""}`.trim();
  return log?.quantity != null ? `${label} · ${formatNumber(log.quantity)} ${unit ?? ""}`.trim() : label;
}
