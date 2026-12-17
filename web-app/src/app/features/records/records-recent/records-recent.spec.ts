import { TestBed } from '@angular/core/testing';

import { RecordsRecent } from './records-recent';

describe('RecordsRecent', () => {
  it('names each state and shows no tag when nothing was scheduled', async () => {
    const fixture = TestBed.createComponent(RecordsRecent);
    fixture.componentRef.setInput('days', [
      { date: '2026-12-10', label: 'Hoje', state: 'not-done', detail: '1 registro no dia' },
      { date: '2026-12-09', label: 'Ontem', state: null, detail: 'Nenhum hábito programado' },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect([...element.querySelectorAll('.tag')].map((tag) => tag.textContent!.trim())).toEqual(['Não realizado']);
    expect(element.querySelectorAll('li')).toHaveLength(2);
  });
});
