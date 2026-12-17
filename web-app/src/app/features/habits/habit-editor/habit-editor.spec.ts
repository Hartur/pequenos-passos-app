import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { Habit } from '../../feature-api.service';
import { HabitWrite } from '../habit-form';
import { HabitEditor } from './habit-editor';

describe('HabitEditor', () => {
  const habit: Habit = {
    id: 'h', name: 'Respirar', category: 'Meditação', unit: 'ciclos', goal: 3, frequency: 'SELECTED_DAYS', daysOfWeek: [1],
    context: 'ao acordar', preferredTime: '07:30:00', startDate: '2026-01-05',
  };
  let fixture: ComponentFixture<HabitEditor>;
  let element: HTMLElement;
  let saved: HabitWrite[];

  async function render(value: Habit | null) {
    fixture = TestBed.createComponent(HabitEditor);
    fixture.componentRef.setInput('habit', value);
    saved = [];
    fixture.componentInstance.save.subscribe((write) => saved.push(write));
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  const field = (id: string) => element.querySelector<HTMLInputElement>(`#habit-${id}`)!;
  const submit = async () => {
    element.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();
  };
  const press = async (selector: string) => {
    element.querySelector<HTMLButtonElement>(selector)!.click();
    await fixture.whenStable();
  };

  beforeEach(() => vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 17, 9) }));
  afterEach(() => vi.useRealTimers());

  it('saves an edit without losing fields or free text values', async () => {
    await render(habit);
    expect(field('category').value).toBe('Meditação');
    expect(field('unit').value).toBe('ciclos');
    await submit();
    expect(saved).toEqual([{ ...habit, description: '' }]);
  });

  it('counts the name and creates a daily habit starting today', async () => {
    await render(null);
    field('name').value = ' Ler ';
    field('name').dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(element.querySelector('#habit-name-help')?.textContent).toContain('5/80');
    await submit();
    expect(saved[0]).toMatchObject({ name: 'Ler', category: '', frequency: 'DAILY', daysOfWeek: [], startDate: '2026-12-17' });
    expect(saved[0]).not.toHaveProperty('id');
  });

  it('does not save without a name or without any day', async () => {
    await render(null);
    await submit();
    expect(saved).toEqual([]);
    expect(element.textContent).toContain('Informe o nome do hábito.');

    await render(habit);
    await press('[aria-label="Segunda-feira"]');
    await submit();
    expect(saved).toEqual([]);
    expect(element.textContent).toContain('Escolha ao menos um dia da semana.');
  });

  it('does not erase the goal when the browser rejects the typed number', async () => {
    await render(habit);
    Object.defineProperty(field('goal'), 'validity', { value: { badInput: true } });
    field('goal').value = '';
    field('goal').dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await submit();
    expect(saved).toEqual([]);
  });

  it('opens the calendar on click and saves the picked start date', async () => {
    await render(habit);
    field('start').click();
    await fixture.whenStable();
    const calendar = document.querySelector('mat-calendar')!;
    expect(calendar).toBeTruthy();
    const day = [...calendar.querySelectorAll<HTMLButtonElement>('.mat-calendar-body-cell')].find((cell) => cell.textContent?.trim() === '20')!;
    day.click();
    await fixture.whenStable();
    await submit();
    expect(saved[0].startDate).toBe('2026-01-20');
  });

  it('moves focus to the panel when it opens', async () => {
    await render(null);
    document.body.appendChild(element);
    fixture.componentInstance.focus();
    expect(document.activeElement?.id).toBe('editor-title');
    element.remove();
  });
});
