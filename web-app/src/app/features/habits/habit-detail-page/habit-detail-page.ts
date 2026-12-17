import { DatePipe } from '@angular/common';
import { Component, DOCUMENT, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, map, of, switchMap, throwError } from 'rxjs';

import { CategoryIcon } from '../../../shared/category-icon/category-icon';
import { LogStatusIcon } from '../../../shared/log-status-icon/log-status-icon';
import { STATE_LABELS, dateKey, stateOf } from '../../../shared/record-state';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { FeatureApi, Habit, HabitLog } from '../../feature-api.service';
import { daysLabel, goalLabel } from '../habit-form';

/** A data de início pode mudar: o histórico não se limita a ela. */
const HISTORY_START = '2000-01-01';

@Component({
  selector: 'app-habit-detail-page',
  imports: [DatePipe, RouterLink, MatButtonModule, CategoryIcon, LogStatusIcon],
  templateUrl: './habit-detail-page.html',
  styleUrl: './habit-detail-page.scss',
})
export class HabitDetailPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  private readonly reloads = new Subject<void>();

  protected readonly habit = signal<Habit | null>(null);
  protected readonly logs = signal<HabitLog[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected readonly facts = computed(() => {
    const habit = this.habit();
    if (!habit) return [];
    return [
      { label: 'Tipo', value: habit.category },
      { label: 'Frequência', value: daysLabel(habit) },
      { label: 'Meta diária', value: goalLabel(habit).replace('Meta: ', '') },
      { label: 'Horário', value: habit.preferredTime?.slice(0, 5) },
      { label: 'Início', value: habit.startDate.split('-').reverse().join('/') },
      { label: 'Contexto', value: habit.context },
    ].filter((fact) => fact.value);
  });
  protected readonly stateOf = stateOf;
  protected readonly labels = STATE_LABELS;

  constructor() {
    this.reloads
      .pipe(
        switchMap(() => this.api.habits().pipe(
          switchMap((habits) => {
            const habit = habits.find((item) => item.id === this.id);
            if (!habit) return throwError(() => 'missing');
            return this.api.logs(habit.id, HISTORY_START, dateKey(new Date())).pipe(map((logs) => ({ habit, logs })));
          }),
          catchError((error: unknown) => {
            this.loading.set(false);
            // Uma falha ao recarregar mantém o que já estava na tela.
            if (error === 'missing') {
              this.habit.set(null);
              this.error.set('Este hábito não foi encontrado.');
              return EMPTY;
            }
            this.error.set('Não foi possível carregar o hábito e o histórico. Confira sua conexão.');
            return of(null);
          }),
        )),
        takeUntilDestroyed(),
      )
      .subscribe((result) => {
        if (!result) return;
        this.habit.set(result.habit);
        this.logs.set([...result.logs].reverse());
        this.error.set('');
        this.loading.set(false);
      });
    reloadTriggers(inject(DOCUMENT)).pipe(takeUntilDestroyed()).subscribe(() => this.reload());
  }

  ngOnInit(): void {
    this.reload();
  }

  protected reload(): void {
    this.reloads.next();
  }
}
