import type { ApiClient } from "@/client/api/api-client";
import type { Habit, HabitLog, HabitReport } from "@/client/api/habit-models";
import { dailyReport, listHabits, listLogs } from "@/client/api/habits-api";
import { dayState, isScheduled, stateOf, weekOf, type RecordState } from "@/shared/records/record-state";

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

/** O relatório só traz status; quantidade e detalhes vêm dos registros de cada hábito. */
export async function loadToday(api: ApiClient, date: string, signal?: AbortSignal): Promise<TodaySnapshot> {
  const week = weekOf(date);
  const [habits, report] = await Promise.all([listHabits(api, signal), dailyReport(api, week[0], week[6], signal)]);
  const scheduled = habits.filter((habit) => isScheduled(habit, date));
  const items = await Promise.all(
    scheduled.map(async (habit) => ({ habit, logs: await listLogs(api, habit.id, date, date, signal) })),
  );
  return { date, habits, items, report: report.habits };
}

/** Estado de cada dia; o dia em foco usa os registros carregados, para acompanhar os cards. */
export function weekStates(snapshot: TodaySnapshot, days: readonly string[]): RecordState[] {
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
