import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { of, throwError } from 'rxjs';

import type { Habit, HabitLog } from '../../features/feature-api.service';
import { LogDialog, LogValues } from './log-dialog';

describe('LogDialog', () => {
  const habit: Habit = { id: 'h', name: 'Leitura', goal: 10, unit: 'páginas', frequency: 'DAILY', daysOfWeek: [], startDate: '2026-01-01' };
  let saved: LogValues[];
  let closed: boolean;
  let element: HTMLElement;
  let settle: () => Promise<unknown>;

  async function open(options: { log?: HabitLog; goal?: number | null; fails?: boolean } = {}) {
    saved = [];
    closed = false;
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: { close: () => (closed = true) } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            habit: options.goal === null ? { ...habit, goal: undefined } : habit,
            log: options.log,
            when: 'Hoje',
            save: (values: LogValues) => {
              saved.push(values);
              return options.fails ? throwError(() => new Error()) : of(null);
            },
            errorMessage: () => 'Não foi possível salvar.',
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(LogDialog);
    element = fixture.nativeElement as HTMLElement;
    settle = () => fixture.whenStable();
    await settle();
  }

  async function click(text: string) {
    const button = Array.from(element.querySelectorAll('button')).find((entry) => (entry.getAttribute('aria-label') ?? entry.textContent?.trim()) === text)!;
    button.click();
    await settle();
  }

  const status = () => element.querySelector('.status')!.textContent!.trim();
  const submit = () => element.querySelector<HTMLButtonElement>('button[type="submit"]')!;

  it('requires a result before saving', async () => {
    await open();
    expect(submit().disabled).toBe(true);
  });

  it('derives the result from the shortcuts and the stepper', async () => {
    await open();
    await click('Metade');
    expect(status()).toBe('Parcial: 50% da meta');
    await click('Aumentar');
    expect(status()).toBe('Parcial: 60% da meta');
    await click('Meta toda');
    expect(status()).toBe('Concluído');
    await click('Não fiz');
    expect(status()).toBe('Não realizado');
    await click('Salvar registro');
    expect(saved).toEqual([{ status: 'NOT_DONE', quantity: 0, durationMinutes: undefined, observation: undefined }]);
    expect(closed).toBe(true);
  });

  it('keeps the status and details of an existing record when the quantity does not change', async () => {
    await open({ log: { id: '1', habitId: 'h', date: '2026-12-17', status: 'DONE', quantity: 4, durationMinutes: 20, observation: 'capítulo 3' } });
    await click('Salvar registro');
    expect(saved).toEqual([{ status: 'DONE', quantity: 4, durationMinutes: 20, observation: 'capítulo 3' }]);
  });

  it('asks for the result directly when the habit has no goal', async () => {
    await open({ goal: null });
    await click('Parcial');
    await click('Salvar registro');
    expect(saved[0].status).toBe('PARTIALLY_DONE');
  });

  it('stays open and explains when saving fails', async () => {
    await open({ fails: true });
    await click('Meta toda');
    await click('Salvar registro');
    expect(closed).toBe(false);
    expect(element.querySelector('[role="alert"]')?.textContent).toBe('Não foi possível salvar.');
    expect(submit().disabled).toBe(false);
  });
});
