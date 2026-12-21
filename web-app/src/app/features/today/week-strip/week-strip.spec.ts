import { TestBed } from '@angular/core/testing';

import { WeekStrip } from './week-strip';

describe('WeekStrip', () => {
  it('names each day with its state, marks future days and emits the choice', async () => {
    const fixture = TestBed.createComponent(WeekStrip);
    fixture.componentRef.setInput('days', ['2026-12-14', '2026-12-15', '2026-12-16', '2026-12-17', '2026-12-18', '2026-12-19', '2026-12-20']);
    fixture.componentRef.setInput('states', ['done', 'partial', 'not-done', 'none']);
    fixture.componentRef.setInput('selected', '2026-12-17');
    fixture.componentRef.setInput('today', '2026-12-17');
    const picked: string[] = [];
    fixture.componentInstance.pick.subscribe((day) => picked.push(day));
    await fixture.whenStable();

    const buttons = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('button'));
    expect(buttons.slice(0, 3).map((button) => button.getAttribute('aria-label'))).toEqual([
      'segunda-feira, 14 de dezembro, concluído',
      'terça-feira, 15 de dezembro, parcial',
      'quarta-feira, 16 de dezembro, não realizado',
    ]);
    expect(buttons[3].getAttribute('aria-pressed')).toBe('true');
    expect(buttons.map((button) => button.getAttribute('data-state') === 'future')).toEqual([false, false, false, false, true, true, true]);
    expect(buttons[4].getAttribute('aria-label')).toBe('sexta-feira, 18 de dezembro, dia futuro');

    buttons[0].click();
    buttons[5].click();
    expect(picked).toEqual(['2026-12-14', '2026-12-19']);
  });
});
