import { Component, DOCUMENT, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, forkJoin, switchMap } from 'rxjs';

import { dateKey } from '../../../shared/record-state';
import { reloadTriggers } from '../../../shared/reload-triggers';
import { FeatureApi, Habit, HabitReport } from '../../feature-api.service';
import { RecordsChart } from '../records-chart/records-chart';
import { Period, buildRecords, reportStart } from '../records-data';
import { RecordsRecent } from '../records-recent/records-recent';

interface Snapshot {
  period: Period;
  today: string;
  habits: Habit[];
  report: HabitReport[];
}

/** Acima disso, os chips ficam recolhidos para não tomar a tela (o premium permite 30 hábitos). */
const VISIBLE_CHIPS = 6;

@Component({
  selector: 'app-records-page',
  imports: [RouterLink, MatButtonModule, MatProgressSpinnerModule, RecordsChart, RecordsRecent],
  templateUrl: './records-page.html',
  styleUrl: './records-page.scss',
})
export class RecordsPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly document = inject(DOCUMENT);
  private readonly requests = new Subject<Period>();

  protected readonly periods: ReadonlyArray<{ value: Period; label: string }> = [
    { value: 'week', label: 'Semana' },
    { value: 'month', label: 'Mês' },
    { value: 'year', label: 'Ano' },
  ];
  protected readonly period = signal<Period>('week');
  private readonly snapshot = signal<Snapshot | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  private readonly selection = signal('');
  protected readonly expanded = signal(false);

  protected readonly habits = computed(() => (this.snapshot()?.report ?? []).filter((habit) => !habit.archived));
  /** Um hábito que saiu da lista volta o filtro para "Todos". */
  protected readonly selected = computed(() => (this.habits().some((habit) => habit.id === this.selection()) ? this.selection() : ''));
  protected readonly collapsible = computed(() => this.habits().length > VISIBLE_CHIPS + 1);
  protected readonly chips = computed(() => {
    const habits = this.habits();
    if (!this.collapsible() || this.expanded()) return habits;
    return habits.filter((habit, index) => index < VISIBLE_CHIPS || habit.id === this.selected());
  });
  protected readonly hiddenCount = computed(() => this.habits().length - this.chips().length);
  /** Sempre no período dos dados recebidos, que pode ainda não ser o escolhido. */
  protected readonly content = computed(() => {
    const snapshot = this.snapshot();
    if (!snapshot || !this.habits().length) return null;
    const { habits, report, period, today } = snapshot;
    const view = buildRecords(habits, report, period, today, this.selected());
    const name = this.habits().find((habit) => habit.id === this.selected())?.name ?? 'Todos os hábitos';
    const unit = period === 'year' ? 'Mês' : 'Dia';
    const summary = `${name}, ${view.range}: ${view.counts.done} concluídos, ${view.counts.partial} parciais, `
      + `${view.counts['not-done']} não realizados, ${view.counts.none} sem registro`;
    return { ...view, unit, summary, title: `${name} · por ${unit.toLowerCase()}`, period };
  });
  protected readonly empty = computed(() => !!this.snapshot() && !this.habits().length);

  constructor() {
    // switchMap descarta a resposta de um período que já não é o escolhido.
    this.requests
      .pipe(
        switchMap((period) => {
          const today = dateKey(new Date());
          return forkJoin({ habits: this.api.habits(), report: this.api.report(reportStart(period, today), today) }).pipe(
            switchMap(({ habits, report }) => [{ period, today, habits, report: report.habits }]),
            catchError(() => {
              this.loading.set(false);
              this.error.set('Não foi possível carregar o relatório. Confira sua conexão.');
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((snapshot) => {
        this.snapshot.set(snapshot);
        this.loading.set(false);
      });
    reloadTriggers(this.document).pipe(takeUntilDestroyed()).subscribe(() => this.load());
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set('');
    this.requests.next(this.period());
  }

  protected changePeriod(period: Period): void {
    if (period === this.period()) return;
    this.period.set(period);
    this.load();
  }

  protected select(id: string): void {
    this.selection.set(id);
  }
}
