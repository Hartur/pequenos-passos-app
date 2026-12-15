import { DatePipe, NgFor, NgIf } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { FeatureApi, Habit, HabitLog } from '../../feature-api.service';

@Component({
  selector: 'app-habit-detail-page',
  imports: [DatePipe, NgFor, NgIf, RouterLink, MatButtonModule, MatCardModule],
  templateUrl: './habit-detail-page.html',
  styleUrl: './habit-detail-page.scss',
})
export class HabitDetailPage implements OnInit {
  private readonly api = inject(FeatureApi);
  private readonly route = inject(ActivatedRoute);
  readonly habit = signal<Habit | null>(null);
  readonly logs = signal<HabitLog[]>([]);
  readonly loading = signal(true);
  readonly error = signal('');

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) {
      this.loading.set(false);
      this.error.set('Não foi possível identificar este hábito.');
      return;
    }

    this.api.habits().subscribe({
      next: habits => {
        const habit = habits.find(item => item.id === id);
        if (!habit) {
          this.loading.set(false);
          this.error.set('Este hábito não foi encontrado.');
          return;
        }
        this.habit.set(habit);
        this.api.logs(id, habit.startDate, new Date().toLocaleDateString('sv-SE')).subscribe({
          next: logs => {
            this.logs.set([...logs].sort((a, b) => b.date.localeCompare(a.date)));
            this.loading.set(false);
          },
          error: () => {
            this.error.set('Não foi possível carregar o histórico deste hábito.');
            this.loading.set(false);
          },
        });
      },
      error: () => {
        this.error.set('Não foi possível carregar os detalhes do hábito.');
        this.loading.set(false);
      },
    });
  }

  statusLabel(status: HabitLog['status']): string {
    return status === 'DONE' ? 'Realizado' : status === 'PARTIALLY_DONE' ? 'Parcial' : 'Não realizado';
  }
}
