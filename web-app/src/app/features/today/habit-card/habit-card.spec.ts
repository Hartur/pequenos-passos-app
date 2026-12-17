import { TestBed } from '@angular/core/testing';

import { HabitLog } from '../../feature-api.service';
import { HabitCard } from './habit-card';

describe('HabitCard', () => {
  const habit = { id: 'h', name: 'Leitura', category: 'Leitura', goal: 10, unit: 'páginas', preferredTime: '07:30:00', frequency: 'DAILY' as const, daysOfWeek: [], startDate: '2026-01-01' };
  const log = (status: HabitLog['status'], quantity?: number): HabitLog => ({ id: status, habitId: 'h', date: '2026-12-17', status, quantity });

  async function render(logs: HabitLog[], premium = false) {
    const fixture = TestBed.createComponent(HabitCard);
    fixture.componentRef.setInput('item', { habit, logs });
    fixture.componentRef.setInput('premium', premium);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    return {
      status: element.querySelector('.status')!.textContent!.trim(),
      icon: element.querySelector('.status app-log-status-icon')!.getAttribute('data-state'),
      check: element.querySelector('.check')!.getAttribute('aria-label'),
      count: element.querySelector('.count')?.textContent?.trim(),
      element,
    };
  }

  it('shows the meta and a missing record without failure language', async () => {
    const card = await render([]);
    expect(card.element.querySelector('.text p')?.textContent).toBe('Leitura · Meta: 10 páginas · 07:30');
    expect(card.status).toBe('Sem registro · 0 de 10 páginas');
    expect(card.icon).toBe('none');
    expect(card.check).toBe('Concluir Leitura');
  });

  it('shows the last record of the day and, on Premium, how many there are', async () => {
    const card = await render([log('DONE', 10), log('PARTIALLY_DONE', 5)], true);
    expect(card.status).toBe('Parcial · 5 de 10 páginas');
    expect(card.icon).toBe('partial');
    expect(card.count).toBe('2 registros neste dia');
  });

  it('marks "Não fiz" with its own icon and offers to undo a finished habit', async () => {
    const notDone = await render([log('NOT_DONE', 0)]);
    expect(notDone.status).toBe('Não realizado · 0 de 10 páginas');
    expect(notDone.icon).toBe('not-done');
    expect(notDone.count).toBeUndefined();
    TestBed.resetTestingModule();
    expect((await render([log('DONE')])).check).toBe('Desmarcar Leitura');
  });
});
