import type { Habit, HabitReport } from "@/client/api/habit-models";
import { addDays, capitalize, dateKey, dayState, isoWeekday, parseDateKey, stateOf, weekOf, type RecordState } from "@/shared/records/record-state";

export type Period = "week" | "month" | "year";

/** Ordem de empilhamento, de baixo para cima. */
export const REPORT_STATES: readonly RecordState[] = ["done", "partial", "not-done", "none"];

export type Counts = Record<RecordState, number>;

export interface Bucket {
  key: string;
  /** Rótulo do eixo; vazio quando não há espaço para todos. */
  label: string;
  name: string;
  /** Ainda não chegou: fica em branco no gráfico e fora da tabela. */
  future: boolean;
  counts: Counts;
  total: number;
}

export interface RecentDay {
  date: string;
  label: string;
  /** `null` quando não havia hábito programado. */
  state: RecordState | null;
  detail: string;
}

export interface RecordsView {
  buckets: Bucket[];
  counts: Counts;
  /** Dias de hábito considerados: programados ou com registro. */
  total: number;
  /** Percentual inteiro de concluídos; `null` sem dias considerados. */
  rate: number | null;
  range: string;
  recent: RecentDay[];
}

const RECENT_DAYS = 7;
const WEEKDAYS = ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"];
const MONTHS = ["Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez"];

function format(key: string, options: Intl.DateTimeFormatOptions): string {
  return parseDateKey(key).toLocaleDateString("pt-BR", options);
}

function daysBetween(from: string, to: string): string[] {
  const days: string[] = [];
  for (let day = from; day <= to; day = addDays(day, 1)) days.push(day);
  return days;
}

function periodBounds(period: Period, today: string): [string, string] {
  if (period === "week") {
    const week = weekOf(today);
    return [week[0], week[6]];
  }
  const date = parseDateKey(today);
  const year = date.getFullYear();
  if (period === "year") return [`${year}-01-01`, `${year}-12-31`];
  return [dateKey(new Date(year, date.getMonth(), 1)), dateKey(new Date(year, date.getMonth() + 1, 0))];
}

/** Início do pedido à API: o período e, ao menos, os dias da lista "Últimos dias". */
export function reportStart(period: Period, today: string): string {
  const [start] = periodBounds(period, today);
  const recent = addDays(today, 1 - RECENT_DAYS);
  return start < recent ? start : recent;
}

interface Entry {
  state: RecordState;
  logs: number;
}

/**
 * Um dia de um hábito entra na conta se estava programado (a partir da data de início, nos dias
 * da semana atuais) ou se tem registro. Com vários registros, vale o mais recente, como em Hoje.
 */
function entriesByDate(report: HabitReport, startDate: string, today: string): Map<string, Entry> {
  const entries = new Map<string, Entry>();
  for (const day of report.days) {
    if (day.date > today) continue;
    const logs = day.statuses.filter((status) => status !== "NO_RECORD");
    const scheduled = day.date >= startDate
      && (report.frequency === "DAILY" || report.daysOfWeek.includes(isoWeekday(parseDateKey(day.date))));
    if (scheduled || logs.length) entries.set(day.date, { state: stateOf(logs.at(-1)), logs: logs.length });
  }
  return entries;
}

function emptyCounts(): Counts {
  return { done: 0, partial: 0, "not-done": 0, none: 0 };
}

function sum(counts: Counts): number {
  return REPORT_STATES.reduce((total, state) => total + counts[state], 0);
}

function bucketsOf(period: Period, today: string, habits: Map<string, Entry>[]): Bucket[] {
  const [start, end] = periodBounds(period, today);
  const bucket = (key: string, label: string, name: string, days: string[]): Bucket => {
    const counts = emptyCounts();
    for (const day of days) {
      for (const entries of habits) {
        const entry = entries.get(day);
        if (entry) counts[entry.state]++;
      }
    }
    return { key, label, name, future: days[0] > today, counts, total: sum(counts) };
  };
  if (period === "year") {
    const year = parseDateKey(today).getFullYear();
    return MONTHS.map((label, month) => {
      const first = dateKey(new Date(year, month, 1));
      const days = daysBetween(first, dateKey(new Date(year, month + 1, 0)));
      return bucket(first.slice(0, 7), label, capitalize(format(first, { month: "long" })), days);
    });
  }
  return daysBetween(start, end).map((day, index) => {
    const number = parseDateKey(day).getDate();
    const label = period === "week" ? WEEKDAYS[index] : number === 1 || number % 5 === 0 ? String(number) : "";
    const name = format(day, period === "week" ? { weekday: "long", day: "numeric", month: "numeric" } : { day: "numeric", month: "long" });
    return bucket(day, label, capitalize(name), [day]);
  });
}

function rangeLabel(period: Period, today: string): string {
  const [start, end] = periodBounds(period, today);
  if (period === "year") return start.slice(0, 4);
  if (period === "month") return capitalize(format(start, { month: "long", year: "numeric" }));
  const short: Intl.DateTimeFormatOptions = { day: "numeric", month: "long" };
  return `${format(start, short)} a ${format(end, short)}`;
}

function plural(count: number, one: string, many: string): string {
  return `${count} ${count === 1 ? one : many}`;
}

/** Texto do gráfico para leitores de tela, com singular quando o total é 1. */
export function chartSummary(name: string, range: string, counts: Counts): string {
  const parts = [
    plural(counts.done, "concluído", "concluídos"),
    plural(counts.partial, "parcial", "parciais"),
    plural(counts["not-done"], "não realizado", "não realizados"),
    `${counts.none} sem registro`,
  ];
  return `${name}, ${range}: ${parts.join(", ")}`;
}

function recentDay(date: string, index: number, habits: Map<string, Entry>[], single: boolean): RecentDay {
  const label = index === 0 ? "Hoje" : index === 1 ? "Ontem" : capitalize(format(date, { weekday: "long", day: "numeric", month: "numeric" }));
  const entries = habits.flatMap((habit) => habit.get(date) ?? []);
  if (!entries.length) return { date, label, state: null, detail: "Nenhum hábito programado" };
  const done = entries.filter((entry) => entry.state === "done").length;
  const partial = entries.filter((entry) => entry.state === "partial").length;
  const logs = entries.reduce((total, entry) => total + entry.logs, 0);
  const detail = single
    ? logs ? plural(logs, "registro no dia", "registros no dia") : "Nenhum registro no dia"
    : [`${done} de ${entries.length} ${entries.length === 1 ? "concluído" : "concluídos"}`, partial ? plural(partial, "parcial", "parciais") : ""]
      .filter(Boolean).join(" · ");
  return { date, label, state: dayState(entries.map((entry) => entry.state)), detail };
}

/** `selected` vazio soma todos os hábitos. Arquivados ficam fora do relatório. */
export function buildRecords(
  habits: readonly Habit[],
  report: readonly HabitReport[],
  period: Period,
  today: string,
  selected = "",
): RecordsView {
  const startDates = new Map(habits.map((habit) => [habit.id, habit.startDate]));
  const entries = report
    .filter((item) => !item.archived && (!selected || item.id === selected))
    .map((item) => entriesByDate(item, startDates.get(item.id) ?? "", today));
  const buckets = bucketsOf(period, today, entries);
  const counts = emptyCounts();
  for (const bucket of buckets) {
    for (const state of REPORT_STATES) counts[state] += bucket.counts[state];
  }
  const total = sum(counts);
  return {
    buckets,
    counts,
    total,
    rate: total ? Math.round((counts.done / total) * 100) : null,
    range: rangeLabel(period, today),
    recent: Array.from({ length: RECENT_DAYS }, (_, index) => recentDay(addDays(today, -index), index, entries, !!selected)),
  };
}
