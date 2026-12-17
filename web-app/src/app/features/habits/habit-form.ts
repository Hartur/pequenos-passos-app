import { HttpErrorResponse } from '@angular/common/http';

import { categoryKind } from '../../shared/category-icon/category-icon';
import { apiCode } from '../../shared/log-error';
import { Habit } from '../feature-api.service';

export const WEEKDAYS = [
  { id: 1, short: 'Seg', name: 'Segunda-feira' },
  { id: 2, short: 'Ter', name: 'Terça-feira' },
  { id: 3, short: 'Qua', name: 'Quarta-feira' },
  { id: 4, short: 'Qui', name: 'Quinta-feira' },
  { id: 5, short: 'Sex', name: 'Sexta-feira' },
  { id: 6, short: 'Sáb', name: 'Sábado' },
  { id: 7, short: 'Dom', name: 'Domingo' },
] as const;

export const CATEGORY_CHOICES = ['Leitura', 'Exercício', 'Estudo', 'Outro'] as const;
export type CategoryChoice = (typeof CATEGORY_CHOICES)[number] | '';

/** Só sugestões: a unidade é texto livre. */
export const UNIT_SUGGESTIONS = ['páginas', 'minutos', 'horas', 'quilômetros', 'repetições', 'lições', 'vezes'];

export type HabitWrite = Omit<Habit, 'id' | 'archivedAt'> & { id?: string };

/** A API substitui o registro inteiro: todos os campos editáveis precisam ser reenviados. */
export function toHabitWrite(habit: Habit): HabitWrite {
  const { id, name, description, category, unit, goal, frequency, daysOfWeek, context, preferredTime, startDate } = habit;
  return { id, name, description, category, unit, goal, frequency, daysOfWeek, context, preferredTime, startDate };
}

export function activeDays(habit: Pick<Habit, 'frequency' | 'daysOfWeek'>): number[] {
  return habit.frequency === 'DAILY' ? WEEKDAYS.map((day) => day.id) : [...habit.daysOfWeek].sort((a, b) => a - b);
}

export function toggledDays(days: readonly number[], day: number): number[] {
  return days.includes(day) ? days.filter((value) => value !== day) : [...days, day].sort((a, b) => a - b);
}

/** Os sete dias equivalem a "todos os dias". */
export function scheduleOf(days: readonly number[]): Pick<Habit, 'frequency' | 'daysOfWeek'> {
  return days.length === WEEKDAYS.length
    ? { frequency: 'DAILY', daysOfWeek: [] }
    : { frequency: 'SELECTED_DAYS', daysOfWeek: [...days] };
}

export function daysLabel(habit: Pick<Habit, 'frequency' | 'daysOfWeek'>): string {
  const days = activeDays(habit);
  if (days.length === 7) return 'Todos os dias';
  if (days.join() === '1,2,3,4,5') return 'Seg a sex';
  return WEEKDAYS.filter((day) => days.includes(day.id)).map((day) => day.short).join(', ');
}

export function goalLabel({ goal, unit }: Pick<Habit, 'goal' | 'unit'>): string {
  return goal ? `Meta: ${goal.toLocaleString('pt-BR')} ${unit ?? ''}`.trim() : '';
}

/** Na edição rápida, uma meta nova e sem unidade é uma duração em minutos. */
export function withGoal(habit: Habit, goal: number | undefined): HabitWrite {
  const unit = goal && !habit.goal && !habit.unit ? 'minutos' : habit.unit;
  return { ...toHabitWrite(habit), goal, unit };
}

export function categoryChoiceOf(category: string | null | undefined): CategoryChoice {
  if (!category?.trim()) return '';
  const kind = categoryKind(category);
  return CATEGORY_CHOICES.find((choice) => choice !== 'Outro' && categoryKind(choice) === kind) ?? 'Outro';
}

/** Mantém o texto já salvo enquanto a pessoa não trocar o tipo. */
export function resolveCategory(choice: CategoryChoice, other: string, original: string | null | undefined): string {
  if (choice === 'Outro') return other.trim() || 'Outro';
  if (choice && original && categoryChoiceOf(original) === choice) return original;
  return choice;
}

export function limitMessage(limit: number): string {
  return limit === 1
    ? 'O plano gratuito permite 1 hábito ativo. O Premium permite até 30. Para acompanhar outro agora, você pode arquivar o atual.'
    : `Seu plano permite até ${limit} hábitos ativos. Para adicionar outro, você pode arquivar um deles.`;
}

export function habitErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof HttpErrorResponse && error.status === 0) {
    return 'Sem conexão. É preciso estar online para alterar seus hábitos.';
  }
  switch (apiCode(error)) {
    case 'PLAN_LIMIT_ACTIVE_HABITS':
      return limitMessage((error as HttpErrorResponse).error.limit);
    case 'INVALID_HABIT_SCHEDULE':
      return 'Escolha ao menos um dia da semana.';
    case 'HABIT_NOT_FOUND':
      return 'Este hábito não existe mais. A lista foi atualizada.';
    default:
      return fallback;
  }
}
