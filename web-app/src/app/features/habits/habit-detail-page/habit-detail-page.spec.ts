import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { LOCALE_ID } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localePtBr from '@angular/common/locales/pt';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { HabitDetailPage } from './habit-detail-page';

registerLocaleData(localePtBr, 'pt-BR');

describe('HabitDetailPage', () => {
  it('shows the history of an archived habit, newest first, even before the start date', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'pt-BR' },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'h' }) } } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(HabitDetailPage);
    const element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();

    http.expectOne('/api/v1/habits').flush([{ id: 'h', name: 'Leitura', frequency: 'DAILY', daysOfWeek: [], startDate: '2026-05-01', archivedAt: '2026-06-01T00:00:00Z' }]);
    const request = http.expectOne((entry) => entry.url === '/api/v1/habits/h/logs');
    expect(request.request.params.get('from')).toBe('2000-01-01');
    request.flush([
      { id: '1', habitId: 'h', date: '2026-04-30', status: 'NOT_DONE' },
      { id: '2', habitId: 'h', date: '2026-05-02', status: 'DONE', durationMinutes: 15 },
    ]);
    await fixture.whenStable();

    expect([...element.querySelectorAll('h3')].map((title) => title.textContent)).toEqual(['sábado, 2 de maio de 2026', 'quinta-feira, 30 de abril de 2026']);
    expect([...element.querySelectorAll('.status')].map((status) => status.textContent?.trim())).toEqual(['Concluído', 'Não realizado']);
    expect(element.textContent).toContain('Arquivado');
    expect(element.textContent).not.toContain('Editar hábito');
  });
});
