import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { dateKey } from '../../../shared/record-state';
import type { Habit, HabitReport } from '../../feature-api.service';
import { reportStart } from '../records-data';
import { RecordsPage } from './records-page';

describe('RecordsPage', () => {
  const today = dateKey(new Date());
  let http: HttpTestingController;
  let fixture: ComponentFixture<RecordsPage>;
  let element: HTMLElement;

  const habits = (count: number): Habit[] => Array.from({ length: count }, (_, index) =>
    ({ id: `h${index}`, name: `Hábito ${index}`, frequency: 'DAILY', daysOfWeek: [], startDate: '2020-01-01' }));
  const report = (list: Habit[]): HabitReport[] => list.map((habit) => ({
    id: habit.id, name: habit.name, frequency: 'DAILY', daysOfWeek: [1, 2, 3, 4, 5, 6, 7], archived: false,
    days: [{ date: today, statuses: ['DONE'] }],
  }));

  function pending(): { habits: TestRequest; report: TestRequest } {
    return { habits: http.expectOne('/api/v1/habits'), report: http.expectOne((request) => request.url === '/api/v1/reports/daily') };
  }

  async function answer(count: number, requests = pending()) {
    const list = habits(count);
    requests.habits.flush(list);
    requests.report.flush({ habits: report(list) });
    await fixture.whenStable();
  }

  async function render() {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RecordsPage);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  const button = (label: string) => [...element.querySelectorAll('button')].find((item) => item.textContent!.trim() === label)!;
  const click = async (label: string) => {
    button(label).click();
    await fixture.whenStable();
  };

  it('starts on the week, with legend, stats and a table', async () => {
    await render();
    const requests = pending();
    expect(requests.report.request.params.get('from')).toBe(reportStart('week', today));
    expect(requests.report.request.params.get('to')).toBe(today);
    await answer(2, requests);

    expect(button('Semana').getAttribute('aria-pressed')).toBe('true');
    expect([...element.querySelectorAll('.legend li')].map((item) => item.textContent!.trim()))
      .toEqual(['Concluído', 'Parcial', 'Não realizado', 'Sem registro']);
    expect(element.querySelector('.stats .done dd')!.textContent).toBe('2');
    expect(element.querySelectorAll('tbody tr').length).toBeGreaterThan(0);
    expect(element.querySelector('svg[role="img"]')!.getAttribute('aria-label')).toContain('2 concluídos');
  });

  it('drops the response of a period that is no longer selected', async () => {
    await render();
    await answer(1);
    await click('Mês');
    const month = pending();
    await click('Ano');

    expect(month.habits.cancelled).toBe(true);
    expect(month.report.cancelled).toBe(true);
    await answer(1);
    expect(element.querySelector('header h2')!.textContent).toContain('por mês');
  });

  it('collapses many habit chips and keeps the selected one visible', async () => {
    await render();
    await answer(30);

    expect(element.querySelectorAll('.chip')).toHaveLength(8);
    await click('Mais 24 hábitos');
    expect(element.querySelectorAll('.chip')).toHaveLength(32);
    await click('Hábito 20');
    await click('Mostrar menos');
    expect(button('Hábito 20').getAttribute('aria-pressed')).toBe('true');
    expect(element.querySelector('header h2')!.textContent).toContain('Hábito 20');
    expect(element.querySelector('.stats .done dd')!.textContent).toBe('1');
  });

  it('offers to retry and does not show another period under the chosen one', async () => {
    await render();
    await answer(1);
    await click('Mês');
    const requests = pending();
    requests.report.flush(null, { status: 500, statusText: 'Erro' });
    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')).not.toBeNull();
    expect(element.querySelector('.report')).toBeNull();
    await click('Tentar novamente');
    await answer(1);
    expect(element.querySelector('[role="alert"]')).toBeNull();
    expect(element.querySelector('.report')).not.toBeNull();
  });

  it('explains the empty state without habits', async () => {
    await render();
    await answer(0);

    expect(element.textContent).toContain('Seu histórico vai aparecer aqui');
    expect(element.querySelector('.stats')).toBeNull();
  });
});
