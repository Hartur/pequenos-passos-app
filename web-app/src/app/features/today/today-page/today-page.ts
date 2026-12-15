import { DatePipe, NgFor, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatNativeDateModule } from '@angular/material/core';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { RouterLink } from '@angular/router';
import { FeatureApi, Habit, HabitLog } from '../../feature-api.service';

@Component({
  selector: 'app-today-page',
  imports: [DatePipe, NgFor, NgIf, FormsModule, MatButtonModule, MatCardModule, MatDatepickerModule, MatFormFieldModule, MatInputModule, MatNativeDateModule, MatProgressSpinnerModule, RouterLink],
  templateUrl: './today-page.html',
  styleUrl: './today-page.scss',
})
export class TodayPage implements OnInit {
  private readonly api = inject(FeatureApi);
  readonly habits = signal<Habit[]>([]);
  readonly visibleHabits = signal<Habit[]>([]);
  readonly logs = signal<HabitLog[]>([]);
  readonly selectedDate = signal(new Date());
  readonly loading = signal(true);
  readonly error = signal('');
  readonly complementing = signal<string | null>(null);
  quantity: number | null = null;
  durationMinutes: number | null = null;
  observation = '';
  get dateKey(): string { return this.selectedDate().toLocaleDateString('sv-SE'); }
  ngOnInit(): void { this.load(); }
  changeDate(date: Date | null): void { if (date) { this.selectedDate.set(date); this.loadLogs(); } }
  load(): void {
    this.loading.set(true);
    this.api.habits().subscribe({ next: h => { this.habits.set(h); this.loadLogs(); }, error: () => { this.error.set('Não foi possível carregar seus hábitos.'); this.loading.set(false); } });
  }
  private loadLogs(): void {
    const from = this.dateKey;
    this.api.report(from, from).subscribe({ next: result => {
      const visible = result.habits.filter(h => !h.archived && this.scheduledToday(this.habits().find(x => x.id === h.id), this.selectedDate()));
      this.visibleHabits.set(this.habits().filter(h => visible.some(item => item.id === h.id)));
      this.logs.set(visible.flatMap(h => h.days.flatMap(day => day.statuses.filter(s => s !== 'NO_RECORD').map((status, i) => ({ id: `${h.id}-${i}`, habitId: h.id, date: day.date, status } as HabitLog)))));
      this.loading.set(false);
    }, error: () => { this.error.set('Não foi possível carregar os registros deste dia.'); this.loading.set(false); } });
  }
  private scheduledToday(habit: Habit | undefined, date: Date): boolean {
    return !!habit && (habit.frequency === 'DAILY' || (habit.daysOfWeek ?? []).includes(date.getDay() === 0 ? 7 : date.getDay()));
  }
  record(habit: Habit, status: HabitLog['status']): void {
    this.api.saveLog(habit.id, { date: this.dateKey, timezone: Intl.DateTimeFormat().resolvedOptions().timeZone, status }).subscribe({ next: log => this.logs.update(current => [...current.filter(x => x.habitId !== habit.id), log]), error: () => this.error.set('Não foi possível salvar. Confira sua conexão e tente novamente.') });
  }
  openComplement(habit: Habit): void { this.complementing.set(habit.id); this.quantity = null; this.durationMinutes = null; this.observation = ''; }
  saveComplement(habit: Habit, status: HabitLog['status']): void {
    this.api.saveLog(habit.id, { date: this.dateKey, timezone: Intl.DateTimeFormat().resolvedOptions().timeZone, status, quantity: this.quantity ?? undefined, durationMinutes: this.durationMinutes ?? undefined, observation: this.observation.trim() || undefined }).subscribe({ next: log => { this.logs.update(current => [...current.filter(x => x.habitId !== habit.id), log]); this.complementing.set(null); }, error: () => this.error.set('Não foi possível salvar. Confira os dados e tente novamente.') });
  }
  statusFor(habit: Habit): string | undefined { return this.logs().find(x => x.habitId === habit.id)?.status; }
}
