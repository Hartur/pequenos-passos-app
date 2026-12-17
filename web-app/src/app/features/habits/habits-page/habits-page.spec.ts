import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';

import { AccountSummary } from '../../../core/account/account-summary';
import { WindowSize } from '../../../shared/layout/window-size';
import type { Habit } from '../../feature-api.service';
import { HabitsPage } from './habits-page';

describe('HabitsPage', () => {
  const habit = (id: string, values: Partial<Habit> = {}): Habit =>
    ({ id, name: `Hábito ${id}`, frequency: 'DAILY', daysOfWeek: [1, 2, 3, 4, 5, 6, 7], context: 'no sofá', preferredTime: '07:30:00', startDate: '2026-01-05', ...values });
  let http: HttpTestingController;
  let fixture: ComponentFixture<HabitsPage>;
  let element: HTMLElement;

  async function answerLoad(habits: Habit[], plan: 'FREE' | 'PREMIUM' = 'PREMIUM') {
    http.expectOne('/api/v1/habits').flush(habits);
    http.expectOne('/api/v1/me/plan').flush({ plan, limits: { activeHabits: plan === 'FREE' ? 1 : 30, dailyLogsPerHabit: 1 }, usage: {} });
    await fixture.whenStable();
  }

  async function render(habits: Habit[], options: { plan?: 'FREE' | 'PREMIUM'; query?: Record<string, string> } = {}) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AccountSummary, useValue: { planLabel: signal('Plano Premium') } },
        { provide: WindowSize, useValue: { current: signal('expanded') } },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(true), close: () => undefined }) } },
        ...(options.query ? [{ provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap(options.query)) } }] : []),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(HabitsPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    await answerLoad(habits, options.plan);
  }

  const button = (label: string) =>
    [...element.querySelectorAll('button')].find((item) => (item.getAttribute('aria-label') ?? item.textContent?.trim()) === label)!;
  const click = async (label: string) => {
    button(label).click();
    await fixture.whenStable();
  };
  const text = (selector: string) => element.querySelector(selector)?.textContent?.trim();

  it('counts active habits and keeps the archived ones apart', async () => {
    await render([habit('a'), habit('b', { archivedAt: '2026-02-01T00:00:00Z' })]);
    expect(text('.heading p')).toBe('1 hábito ativo · Plano Premium');
    expect(element.querySelectorAll('.cards li')).toHaveLength(1);
    expect(element.querySelector('.archived')?.textContent).toContain('Hábito b');
    expect(element.querySelector('app-habit-editor')).toBeNull();
  });

  it('explains the plan limit instead of opening the editor', async () => {
    await render([habit('a')], { plan: 'FREE' });
    await click('＋\u00a0Novo hábito');
    expect(element.querySelector('app-habit-editor')).toBeNull();
    expect(text('.notice')).toContain('plano gratuito permite 1 hábito ativo');
  });

  it('opens the creation editor when asked by the URL', async () => {
    await render([], { query: { novo: '1' } });
    expect(text('app-habit-editor h2')).toBe('Novo hábito');
  });

  it('saves a quick day change with the whole habit', async () => {
    await render([habit('a')]);
    await click('Domingo');
    await click('Sábado');
    const request = http.expectOne((entry) => entry.method === 'PUT');
    expect(request.request.body).toMatchObject({ frequency: 'SELECTED_DAYS', daysOfWeek: [1, 2, 3, 4, 5, 6], context: 'no sofá', preferredTime: '07:30:00' });
    request.flush(habit('a', { frequency: 'SELECTED_DAYS', daysOfWeek: [1, 2, 3, 4, 5, 6] }));
    await answerLoad([habit('a', { frequency: 'SELECTED_DAYS', daysOfWeek: [1, 2, 3, 4, 5, 6] })]);
    expect(button('Domingo').getAttribute('aria-pressed')).toBe('false');
  });

  it('refreshes the account and explains when the API refuses a reactivation', async () => {
    await render([habit('b', { archivedAt: '2026-02-01T00:00:00Z' })]);
    await click('Reativar Hábito b');
    http.expectOne('/api/v1/habits/b/unarchive').flush({ code: 'PLAN_LIMIT_ACTIVE_HABITS', limit: 30 }, { status: 409, statusText: 'Conflict' });
    http.match('/api/v1/habits').filter((request) => !request.cancelled).forEach((request) => request.flush([]));
    http.match('/api/v1/me/plan').filter((request) => !request.cancelled).forEach((request) => request.flush({ plan: 'PREMIUM', limits: { activeHabits: 30 }, usage: {} }));
    await fixture.whenStable();
    expect(text('.notice')).toContain('até 30 hábitos ativos');
  });

  it('removes several and reports partial failures', async () => {
    await render([habit('a'), habit('b')]);
    await click('Remover vários');
    expect(element.querySelector('.bulk-bar')).toBeNull();
    for (const item of element.querySelectorAll<HTMLButtonElement>('.select')) item.click();
    await fixture.whenStable();
    await click('Excluir 2 hábitos');
    http.expectOne('/api/v1/habits/a').flush(null);
    http.expectOne('/api/v1/habits/b').flush({}, { status: 500, statusText: 'Error' });
    await answerLoad([habit('b')]);
    expect(text('.error')).toBe('Não foi possível excluir 1 de 2 hábitos. A lista foi atualizada.');
    expect(element.querySelectorAll('.cards li')).toHaveLength(1);
    expect(element.querySelector('.select')).toBeNull();
  });

  it('closes the editor and returns focus to the button that opened it', async () => {
    await render([habit('a')]);
    document.body.appendChild(element);
    const opener = button('Editar detalhes de Hábito a');
    opener.focus();
    await click('Editar detalhes de Hábito a');
    expect(document.activeElement?.id).toBe('editor-title');
    await click('Cancelar');
    await vi.waitFor(() => expect(document.activeElement).toBe(opener));
    element.remove();
  });

  it('focuses "Novo hábito" when there is no button to return to', async () => {
    await render([], { query: { novo: '1' } });
    document.body.appendChild(element);
    await click('Cancelar');
    await vi.waitFor(() => expect(document.activeElement).toBe(button('＋\u00a0Novo hábito')));
    element.remove();
  });

  it('closes the editor when the habit being edited is archived', async () => {
    await render([habit('a')]);
    await click('Editar detalhes de Hábito a');
    const archived = habit('a', { archivedAt: '2026-12-17T00:00:00Z' });
    await click('Arquivar Hábito a');
    http.expectOne('/api/v1/habits/a/archive').flush(archived);
    await fixture.whenStable();
    expect(element.querySelector('app-habit-editor')).toBeNull();
    await answerLoad([archived]);
    expect(element.querySelector('.error')).toBeNull();
    expect(text('.sr-only[role="status"]')).toBe('“Hábito a” foi arquivado.');
  });
});
