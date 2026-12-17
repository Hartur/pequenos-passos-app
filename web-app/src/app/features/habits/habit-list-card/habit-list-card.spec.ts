import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Habit } from '../../feature-api.service';
import { HabitListCard } from './habit-list-card';

describe('HabitListCard', () => {
  const habit: Habit = { id: 'h', name: 'Leitura', goal: 10, unit: 'páginas', frequency: 'SELECTED_DAYS', daysOfWeek: [1, 3], startDate: '2026-01-05' };
  let fixture: ComponentFixture<HabitListCard>;
  let element: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(HabitListCard);
    fixture.componentRef.setInput('habit', habit);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  it('links to the details and shows the days', () => {
    expect(element.querySelector('a.open')?.getAttribute('href')).toBe('/habitos/h');
    expect([...element.querySelectorAll('.days [aria-pressed="true"]')].map((day) => day.textContent)).toEqual(['Seg', 'Qua']);
    expect(element.querySelector('.meta')?.textContent).toBe('Meta: 10 páginas');
  });

  it('emits a new goal and rejects an invalid one', async () => {
    const goals: Array<number | undefined> = [];
    fixture.componentInstance.goalChange.subscribe((goal) => goals.push(goal));
    const field = element.querySelector('input')!;
    const type = async (value: string) => {
      field.value = value;
      field.dispatchEvent(new Event('change'));
      await fixture.whenStable();
    };

    await type('-1');
    expect(field.value).toBe('10');
    expect(element.textContent).toContain('maior que zero');
    await type('12.5');
    expect(goals).toEqual([12.5]);

    // A recusa da API recarrega o hábito, e o campo volta ao valor salvo.
    fixture.componentRef.setInput('habit', { ...habit });
    await fixture.whenStable();
    expect(field.value).toBe('10');
  });

  it('becomes a single toggle button in bulk mode', async () => {
    fixture.componentRef.setInput('bulk', true);
    fixture.componentRef.setInput('selected', true);
    await fixture.whenStable();
    expect(element.querySelectorAll('button, a, input')).toHaveLength(1);
    expect(element.querySelector('button')?.getAttribute('aria-pressed')).toBe('true');
  });
});
