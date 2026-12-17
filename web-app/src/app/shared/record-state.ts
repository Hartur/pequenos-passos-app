import { Habit, HabitLog } from '../features/feature-api.service';

/** Estado de um hábito ou de um dia, como a interface o mostra. */
export type RecordState = 'done' | 'partial' | 'not-done' | 'none';

export const STATE_LABELS: Record<RecordState, string> = {
  done: 'Concluído',
  partial: 'Parcial',
  'not-done': 'Não realizado',
  none: 'Sem registro',
};

export function stateOf(status: HabitLog['status'] | 'NO_RECORD' | undefined): RecordState {
  if (status === 'DONE') return 'done';
  if (status === 'PARTIALLY_DONE') return 'partial';
  return status === 'NOT_DONE' ? 'not-done' : 'none';
}

/** Resume um dia a partir do estado de cada hábito programado. */
export function dayState(states: readonly RecordState[]): RecordState {
  if (states.length && states.every((state) => state === 'done')) return 'done';
  if (states.some((state) => state === 'done' || state === 'partial')) return 'partial';
  return states.includes('not-done') ? 'not-done' : 'none';
}

export function statusForQuantity(quantity: number, goal: number): HabitLog['status'] {
  if (quantity <= 0) return 'NOT_DONE';
  return quantity < goal ? 'PARTIALLY_DONE' : 'DONE';
}

/** Data local no formato aaaa-mm-dd, o dia do registro para a API. */
export function dateKey(date: Date): string {
  return date.toLocaleDateString('sv-SE');
}

export function parseDateKey(key: string): Date {
  const [year, month, day] = key.split('-').map(Number);
  return new Date(year, month - 1, day);
}

/** De 1 (segunda-feira) a 7 (domingo), como na API. */
export function isoWeekday(date: Date): number {
  return date.getDay() || 7;
}

/** Os sete dias, de segunda a domingo, da semana que contém `key`. */
export function weekOf(key: string): string[] {
  const date = parseDateKey(key);
  const monday = date.getDate() - isoWeekday(date) + 1;
  return Array.from({ length: 7 }, (_, index) => dateKey(new Date(date.getFullYear(), date.getMonth(), monday + index)));
}

export function isScheduled(habit: Habit, key: string): boolean {
  if (habit.archivedAt || habit.startDate > key) return false;
  return habit.frequency === 'DAILY' || habit.daysOfWeek.includes(isoWeekday(parseDateKey(key)));
}
