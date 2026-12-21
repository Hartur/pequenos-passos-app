import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';

import { AccountSummary } from '../../../core/account/account-summary';
import type { Habit, HabitLog } from '../../feature-api.service';
import { TodayPage } from './today-page';

describe('TodayPage', () => {
  const today = '2026-12-17'; // quinta-feira
  const habit: Habit = { id: 'h', name: 'Leitura', goal: 10, unit: 'páginas', frequency: 'DAILY', daysOfWeek: [], startDate: '2020-01-01' };
  const log = (values: Partial<HabitLog> = {}): HabitLog => ({ id: 'existing', habitId: 'h', date: today, status: 'PARTIALLY_DONE', quantity: 5, ...values });
  let http: HttpTestingController;
  let fixture: ComponentFixture<TodayPage>;
  let element: HTMLElement;

  async function answerLoad(logs: HabitLog[], habits = [habit]) {
    http.expectOne('/api/v1/habits').flush(habits);
    http.expectOne((request) => request.url === '/api/v1/reports/daily').flush({ habits: [] });
    for (const request of http.match((entry) => entry.method === 'GET' && entry.url.endsWith('/logs'))) request.flush(logs);
    await fixture.whenStable();
  }

  async function render(logs: HabitLog[], habits = [habit]) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AccountSummary, useValue: { name: signal('Ana Souza'), premium: signal(false) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TodayPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    await answerLoad(logs, habits);
  }

  beforeEach(() => vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 11, 17, 9) }));
  afterEach(() => vi.useRealTimers());

  const check = () => element.querySelector<HTMLButtonElement>('.check')!;
  const saved = (): TestRequest => http.expectOne((request) => request.method === 'PUT');

  it('greets the person and shows the card with the quantity of the day', async () => {
    await render([log()]);
    expect(element.querySelector('h1')?.textContent).toContain(', Ana');
    expect(element.querySelector('.status')?.textContent?.trim()).toBe('Parcial · 5 de 10 páginas');
    expect(element.querySelector('.summary .total')?.textContent).toBe('0 de 1 concluído');
  });

  it('updates the record loaded from the API after a reload, keeping its details', async () => {
    await render([log({ durationMinutes: 20, observation: 'capítulo 3', occurredAt: '2026-01-01T10:00:00Z' })]);
    check().click();
    const request = saved();
    expect(request.request.url).toBe('/api/v1/habits/h/logs/existing');
    expect(request.request.body).toMatchObject({ date: today, status: 'DONE', quantity: 10, durationMinutes: 20, observation: 'capítulo 3', occurredAt: '2026-01-01T10:00:00Z' });
    request.flush(log({ status: 'DONE', quantity: 10 }));
    await answerLoad([log({ status: 'DONE', quantity: 10 })]);
    expect(check().getAttribute('aria-label')).toBe('Desmarcar Leitura');
  });

  it('ignores a double click and reuses the new id when retrying after a failure', async () => {
    await render([]);
    check().click();
    check().click();
    const first = saved();
    first.error(new ProgressEvent('error'));
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('Sem conexão');

    check().click();
    const retry = saved();
    expect(retry.request.url).toBe(first.request.url);
    retry.flush(log({ status: 'DONE' }));
    await answerLoad([log({ status: 'DONE' })]);
  });

  it('deletes the record when a finished habit is unchecked', async () => {
    await render([log({ status: 'DONE', quantity: 10 })]);
    check().click();
    http.expectOne({ method: 'DELETE', url: '/api/v1/habits/h/logs/existing' }).flush(null);
    await answerLoad([]);
    expect(element.querySelector('.status')?.textContent?.trim()).toBe('Sem registro · 0 de 10 páginas');
  });

  it('explains the daily limit neutrally and reloads', async () => {
    await render([]);
    check().click();
    saved().flush({ code: 'PLAN_LIMIT_DAILY_LOGS', limit: 1 }, { status: 409, statusText: 'Conflict' });
    await answerLoad([log()]);
    expect(element.querySelector('[role="alert"]')?.textContent).toContain('1 registro por hábito por dia');
  });

  it('registers a past day of the week and returns to today', async () => {
    await render([]);
    element.querySelector<HTMLButtonElement>('.day')!.click(); // segunda-feira
    await fixture.whenStable();
    expect(element.querySelector('app-habit-card')).toBeNull(); // nada do dia anterior fica clicável
    await answerLoad([]);
    expect(element.querySelector('.notice')?.textContent).toContain('Registrando');
    element.querySelector<HTMLButtonElement>('.notice button')!.click();
    await answerLoad([]);
    expect(element.querySelector('.notice')).toBeNull();
  });

  it('goes to previous weeks to register', async () => {
    await render([]);
    const nav = (name: string) => element.querySelector<HTMLButtonElement>(`.week-nav .${name}`)!;
    const pressed = () => element.querySelector('.day[aria-pressed="true"] .number')?.textContent?.trim();

    nav('previous').click();
    await answerLoad([]);
    expect(pressed()).toBe('10');
    expect(element.querySelector('.week-nav p')?.textContent).toContain('7');
    expect([...element.querySelectorAll<HTMLButtonElement>('.day')].every((day) => !day.disabled)).toBe(true);

    check().click();
    const request = saved();
    expect(request.request.body).toMatchObject({ date: '2026-12-10' });
    request.flush(log({ date: '2026-12-10', status: 'DONE' }));
    await answerLoad([log({ date: '2026-12-10', status: 'DONE' })]);

    nav('next').click();
    await answerLoad([]);
    expect(pressed()).toBe('17');
    expect(element.querySelector('.notice')).toBeNull();
  });

  it('shows future days and weeks without letting them be registered', async () => {
    await render([]);
    const pressed = () => element.querySelector('.day[aria-pressed="true"] .number')?.textContent?.trim();
    element.querySelectorAll<HTMLButtonElement>('.day')[5].click(); // sábado, 19
    await answerLoad([]);
    expect(pressed()).toBe('19');
    expect(element.querySelector('.notice')?.textContent).toContain('Dias futuros não podem ser registrados');
    expect(check().disabled).toBe(true);
    expect(element.querySelector<HTMLButtonElement>('.detail')!.getAttribute('aria-disabled')).toBe('true');
    check().click();
    element.querySelector<HTMLButtonElement>('.detail')!.click();
    http.expectNone((request) => request.method === 'PUT');

    element.querySelector<HTMLButtonElement>('.week-nav .next')!.click();
    await answerLoad([]);
    expect(pressed()).toBe('26');
    expect(element.querySelector('.week-nav p')?.textContent).toContain('21');
    expect(check().disabled).toBe(true);
  });

  it('invites to create a habit when there is none', async () => {
    await render([], []);
    expect(element.querySelector('.empty h2')?.textContent).toBe('Comece com um hábito');
  });

  it('offers to try again when loading fails', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AccountSummary, useValue: { name: signal(null), premium: signal(false) } }],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TodayPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    http.expectOne('/api/v1/habits').flush(null, { status: 500, statusText: 'Error' });
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"] button')?.textContent?.trim()).toBe('Tentar novamente');
    expect(element.querySelector('mat-spinner')).toBeNull();
  });
});
