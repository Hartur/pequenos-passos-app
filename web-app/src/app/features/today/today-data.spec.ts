import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { TodayData, TodaySnapshot } from './today-data';

describe('TodayData', () => {
  let service: TodayData;
  let http: HttpTestingController;
  const habit = (id: string, startDate = '2026-12-01') => ({ id, name: id, frequency: 'DAILY' as const, daysOfWeek: [], startDate });

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(TodayData);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads the week report and the records of each scheduled habit', () => {
    let snapshot: TodaySnapshot | undefined;
    service.load('2026-12-16').subscribe((value) => (snapshot = value));

    http.expectOne('/api/v1/habits').flush([habit('a'), habit('future', '2026-12-20')]);
    http.expectOne('/api/v1/reports/daily?from=2026-12-14&to=2026-12-20').flush({ habits: [] });
    http.expectOne('/api/v1/habits/a/logs?from=2026-12-16&to=2026-12-16').flush([]);

    expect(snapshot?.items.map((item) => item.habit.id)).toEqual(['a']);
  });

  it('takes the last status of each day, using the loaded records for the selected one', () => {
    const snapshot: TodaySnapshot = {
      date: '2026-12-15',
      habits: [habit('a')],
      items: [{ habit: habit('a'), logs: [{ id: '1', habitId: 'a', date: '2026-12-15', status: 'NOT_DONE' }] }],
      report: [{ id: 'a', name: 'a', frequency: 'DAILY', daysOfWeek: [], archived: false, days: [
        { date: '2026-12-14', statuses: ['NOT_DONE', 'DONE'] },
        { date: '2026-12-15', statuses: ['DONE'] },
      ] }],
    };

    expect(service.weekStates(snapshot, ['2026-12-14', '2026-12-15', '2026-12-16'])).toEqual(['done', 'not-done', 'none']);
  });
});
