import { DatePipe, NgFor, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { FeatureApi, HabitReport } from '../../feature-api.service';

@Component({
  selector: 'app-records-page',
  imports: [DatePipe, NgFor, NgIf, MatCardModule, MatFormFieldModule, MatSelectModule],
  templateUrl: './records-page.html',
  styleUrl: './records-page.scss',
})
export class RecordsPage implements OnInit {
  private readonly api = inject(FeatureApi);
  readonly period = signal<'week'|'month'|'year'>('week');
  readonly reports = signal<HabitReport[]>([]);
  readonly loading = signal(true);
  readonly selectedHabit = signal('');
  readonly error = signal('');
  ngOnInit(): void { this.load(); }
  get visible(): HabitReport[] { return this.reports().filter(h => !h.archived && (!this.selectedHabit() || h.id === this.selectedHabit())); }
  get dates(): string[] { return this.reports()[0]?.days.map(d => d.date) ?? []; }
  load(): void {
    this.loading.set(true);
    const end = new Date(); const start = new Date(end);
    if (this.period() === 'week') { const day = (end.getDay() + 6) % 7; start.setDate(end.getDate() - day); }
    if (this.period() === 'month') start.setDate(1);
    if (this.period() === 'year') start.setMonth(0, 1);
    this.api.report(start.toLocaleDateString('sv-SE'), end.toLocaleDateString('sv-SE')).subscribe({ next: result => { this.reports.set(result.habits); this.loading.set(false); }, error: () => { this.error.set('Não foi possível carregar o relatório.'); this.loading.set(false); } });
  }
  changePeriod(value: 'week'|'month'|'year'|null): void { if (value) { this.period.set(value); this.load(); } }
  count(status: string): number { return this.visible.flatMap(h => h.days).filter(day => day.statuses.includes(status as never)).length; }
  countFor(habit: HabitReport, status: string): number { return habit.days.filter(day => day.statuses.includes(status as never)).length; }
  statusLabel(status: string): string { return status === 'DONE' ? 'Realizado' : status === 'PARTIALLY_DONE' ? 'Parcial' : status === 'NOT_DONE' ? 'Não realizado' : 'Sem registro'; }
  statusSymbol(statuses: string[]): string { const status = statuses.find(s => s !== 'NO_RECORD') ?? 'NO_RECORD'; return status === 'DONE' ? '✓' : status === 'PARTIALLY_DONE' ? '◐' : status === 'NOT_DONE' ? '!' : '·'; }
  statusClass(statuses: string[]): string { return (statuses.find(s => s !== 'NO_RECORD') ?? 'NO_RECORD').toLowerCase().replace('_','-'); }
  dateLabel(date: string): string { return new Date(`${date}T12:00:00`).toLocaleDateString('pt-BR', { day: '2-digit', month: this.period() === 'year' ? 'short' : undefined }); }
}
