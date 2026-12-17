import { Injectable, inject } from '@angular/core';
import { Observable, forkJoin, map, of, switchMap } from 'rxjs';

import { dayState, isScheduled, RecordState, stateOf, weekOf } from '../../shared/record-state';
import { FeatureApi, Habit, HabitLog, HabitReport } from '../feature-api.service';

export interface TodayItem {
  habit: Habit;
  /** Registros do dia em foco, do mais antigo para o mais recente. */
  logs: HabitLog[];
}

export interface TodaySnapshot {
  date: string;
  habits: Habit[];
  items: TodayItem[];
  report: HabitReport[];
}

@Injectable({ providedIn: 'root' })
export class TodayData {
  private readonly api = inject(FeatureApi);

  /** O relatório só traz status; quantidade e detalhes vêm dos registros de cada hábito. */
  load(date: string): Observable<TodaySnapshot> {
    const week = weekOf(date);
    return forkJoin({ habits: this.api.habits(), report: this.api.report(week[0], week[6]) }).pipe(
      switchMap(({ habits, report }) => {
        const scheduled = habits.filter((habit) => isScheduled(habit, date));
        const items = scheduled.length
          ? forkJoin(scheduled.map((habit) => this.api.logs(habit.id, date, date).pipe(map((logs) => ({ habit, logs })))))
          : of([]);
        return items.pipe(map((items) => ({ date, habits, items, report: report.habits })));
      }),
    );
  }

  /** Estado de cada dia; o dia em foco usa os registros carregados, para acompanhar os cards. */
  weekStates(snapshot: TodaySnapshot, days: readonly string[]): RecordState[] {
    return days.map((day) => {
      if (day === snapshot.date) return dayState(snapshot.items.map((item) => stateOf(item.logs.at(-1)?.status)));
      return dayState(
        snapshot.habits
          .filter((habit) => isScheduled(habit, day))
          .map((habit) => {
            const report = snapshot.report.find((entry) => entry.id === habit.id);
            return stateOf(report?.days.find((entry) => entry.date === day)?.statuses.at(-1));
          }),
      );
    });
  }
}
