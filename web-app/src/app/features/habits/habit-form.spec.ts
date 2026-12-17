import { HttpErrorResponse } from '@angular/common/http';

import { Habit } from '../feature-api.service';
import { categoryChoiceOf, daysLabel, habitErrorMessage, resolveCategory, scheduleOf, toHabitWrite, withGoal } from './habit-form';

describe('habit form', () => {
  const habit: Habit = {
    id: 'h', name: 'Leitura', description: 'd', category: 'Meditação', unit: 'páginas', goal: 10, frequency: 'DAILY',
    daysOfWeek: [1, 2, 3, 4, 5, 6, 7], context: 'no sofá', preferredTime: '07:30:00', startDate: '2026-01-05', archivedAt: null,
  };

  it('resends every editable field', () => {
    const { archivedAt, ...editable } = habit;
    expect(toHabitWrite(habit)).toEqual(editable);
  });

  it('derives the frequency from the days', () => {
    expect(scheduleOf([1, 2, 3, 4, 5, 6, 7])).toEqual({ frequency: 'DAILY', daysOfWeek: [] });
    expect(scheduleOf([1, 3])).toEqual({ frequency: 'SELECTED_DAYS', daysOfWeek: [1, 3] });
    expect(daysLabel(habit)).toBe('Todos os dias');
    expect(daysLabel({ frequency: 'SELECTED_DAYS', daysOfWeek: [5, 4, 3, 2, 1] })).toBe('Seg a sex');
    expect(daysLabel({ frequency: 'SELECTED_DAYS', daysOfWeek: [5, 1] })).toBe('Seg, Sex');
  });

  it('only assumes minutes for a new goal without unit', () => {
    const bare = { ...habit, goal: undefined, unit: undefined };
    expect(withGoal(bare, 20)).toMatchObject({ goal: 20, unit: 'minutos', context: 'no sofá' });
    expect(withGoal(habit, 12).unit).toBe('páginas');
    expect(withGoal({ ...habit, unit: undefined }, 12).unit).toBeUndefined();
    expect(withGoal(habit, undefined)).toMatchObject({ goal: undefined, unit: 'páginas' });
  });

  it('keeps free text categories', () => {
    expect(categoryChoiceOf('Meditação')).toBe('Outro');
    expect(categoryChoiceOf('exercicio')).toBe('Exercício');
    expect(categoryChoiceOf(undefined)).toBe('');
    expect(resolveCategory('Exercício', '', 'exercicio')).toBe('exercicio');
    expect(resolveCategory('Outro', ' Meditação ', 'Meditação')).toBe('Meditação');
    expect(resolveCategory('Outro', '', undefined)).toBe('Outro');
    expect(resolveCategory('Estudo', '', 'Meditação')).toBe('Estudo');
    expect(resolveCategory('', '', 'Leitura')).toBe('');
  });

  it('explains refusals neutrally', () => {
    const limit = (value: number) => new HttpErrorResponse({ status: 409, error: { code: 'PLAN_LIMIT_ACTIVE_HABITS', limit: value } });
    expect(habitErrorMessage(limit(1), 'x')).toContain('plano gratuito permite 1 hábito ativo');
    expect(habitErrorMessage(limit(30), 'x')).toContain('até 30 hábitos ativos');
    expect(habitErrorMessage(new HttpErrorResponse({ status: 0 }), 'x')).toContain('Sem conexão');
    expect(habitErrorMessage(new HttpErrorResponse({ status: 500 }), 'x')).toBe('x');
  });
});
