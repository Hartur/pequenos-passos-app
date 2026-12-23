import { describe, expect, it } from "vitest";
import type { Habit, HabitReport } from "@/client/api/habit-models";
import { dateKey } from "@/shared/records/record-state";
import { buildRecords, chartSummary, reportStart } from "./records-data";

type Statuses = HabitReport["days"][number]["statuses"];

// Quinta-feira; a semana vai de 7 a 13 de dezembro.
const TODAY = "2026-12-10";

function habit(id: string, startDate = "2026-01-01"): Habit {
  return { id, name: id, frequency: "DAILY", daysOfWeek: [], startDate };
}

function report(id: string, statuses: Record<string, Statuses> = {}, extra: Partial<HabitReport> = {}): HabitReport {
  const days = [];
  for (const date = new Date(2026, 0, 1); date.getFullYear() === 2026; date.setDate(date.getDate() + 1)) {
    const key = dateKey(date);
    days.push({ date: key, statuses: statuses[key] ?? (["NO_RECORD"] as Statuses) });
  }
  return { id, name: id, frequency: "DAILY", daysOfWeek: [1, 2, 3, 4, 5, 6, 7], archived: false, days, ...extra };
}

describe("records data", () => {
  it("counts the week up to today and leaves future days blank", () => {
    const view = buildRecords([habit("a")], [report("a", { "2026-12-07": ["DONE"], "2026-12-08": ["PARTIALLY_DONE"], "2026-12-09": ["NOT_DONE"] })], "week", TODAY);

    expect(view.counts).toEqual({ done: 1, partial: 1, "not-done": 1, none: 1 });
    expect(view.rate).toBe(25);
    expect(view.buckets.map((bucket) => bucket.label)).toEqual(["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"]);
    expect(view.buckets.filter((bucket) => bucket.future).map((bucket) => bucket.total)).toEqual([0, 0, 0]);
    expect(view.range).toBe("7 de dezembro a 13 de dezembro");
  });

  it("uses the latest record of a day with several records", () => {
    const view = buildRecords([habit("a")], [report("a", { [TODAY]: ["DONE", "PARTIALLY_DONE"] })], "week", TODAY, "a");

    expect(view.counts.done).toBe(0);
    expect(view.counts.partial).toBe(1);
    expect(view.recent[0]).toEqual({ date: TODAY, label: "Hoje", state: "partial", detail: "2 registros no dia" });
  });

  it("counts only scheduled days from the start date, plus days with a record", () => {
    // Segundas e quartas, a partir de terça: a semana tem só a quarta, mais o registro de sexta passada.
    const view = buildRecords(
      [habit("a", "2026-12-08")],
      [report("a", { "2026-12-10": ["DONE"] }, { frequency: "SELECTED_DAYS", daysOfWeek: [1, 3] })],
      "week",
      TODAY,
    );

    expect(view.total).toBe(2);
    expect(view.rate).toBe(50);
    expect(view.recent[2]).toMatchObject({ label: "Terça-feira, 08/12", state: null, detail: "Nenhum hábito programado" });
  });

  it("has no rate without any day to consider", () => {
    const view = buildRecords([habit("a", "2026-12-11")], [report("a")], "week", TODAY);

    expect(view.total).toBe(0);
    expect(view.rate).toBeNull();
  });

  it("groups a month by day and a year by month", () => {
    const items = [report("a", { "2026-03-02": ["DONE"], "2026-12-01": ["DONE"] })];
    const month = buildRecords([habit("a")], items, "month", TODAY);
    const year = buildRecords([habit("a")], items, "year", TODAY);

    expect(month.buckets).toHaveLength(31);
    expect(month.total).toBe(10);
    expect(month.range).toBe("Dezembro de 2026");
    expect(year.buckets).toHaveLength(12);
    expect(year.buckets[2]).toMatchObject({ label: "Mar", name: "Março", total: 31, counts: { done: 1 } });
    expect(year.total).toBe(344);
    expect(year.counts.done).toBe(2);
  });

  it("sums the habits, filters one and ignores archived ones", () => {
    const habits = [habit("a"), habit("b"), habit("c")];
    const items = [report("a", { [TODAY]: ["DONE"] }), report("b"), report("c", { [TODAY]: ["DONE"] }, { archived: true })];
    const all = buildRecords(habits, items, "week", TODAY);

    expect(all.total).toBe(8);
    expect(all.counts.done).toBe(1);
    expect(all.recent[0]).toMatchObject({ state: "partial", detail: "1 de 2 concluídos" });
    expect(buildRecords(habits, items, "week", TODAY, "b").counts.done).toBe(0);
  });

  it("asks the API for the period and at least the last seven days", () => {
    expect(reportStart("week", TODAY)).toBe("2026-12-04");
    expect(reportStart("month", TODAY)).toBe("2026-12-01");
    expect(reportStart("year", TODAY)).toBe("2026-01-01");
    expect(reportStart("year", "2026-01-02")).toBe("2025-12-27");
  });

  it("writes the chart summary in singular when a count is one", () => {
    expect(chartSummary("Ler livro", "Dezembro de 2026", { done: 1, partial: 1, "not-done": 1, none: 1 })).toBe(
      "Ler livro, Dezembro de 2026: 1 concluído, 1 parcial, 1 não realizado, 1 sem registro",
    );
    expect(chartSummary("Todos os hábitos", "Dezembro de 2026", { done: 4, partial: 0, "not-done": 2, none: 11 })).toBe(
      "Todos os hábitos, Dezembro de 2026: 4 concluídos, 0 parciais, 2 não realizados, 11 sem registro",
    );
  });
});
