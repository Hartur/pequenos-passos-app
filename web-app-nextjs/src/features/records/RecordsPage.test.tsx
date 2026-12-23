// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitReport } from "@/client/api/habit-models";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { dateKey } from "@/shared/records/record-state";
import { reportStart } from "./records-data";
import { RecordsPage } from "./RecordsPage";

vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const today = dateKey(new Date());
const habits = (count: number): Habit[] =>
  Array.from({ length: count }, (_, index) => ({ id: `h${index}`, name: `Hábito ${index}`, frequency: "DAILY", daysOfWeek: [], startDate: "2020-01-01" }));
const report = (list: Habit[]): HabitReport[] =>
  list.map((habit) => ({
    id: habit.id,
    name: habit.name,
    frequency: "DAILY",
    daysOfWeek: [1, 2, 3, 4, 5, 6, 7],
    archived: false,
    days: [{ date: today, statuses: ["DONE"] }],
  }));

function serve(count: () => number, fail: (request: RecordedRequest) => boolean = () => false) {
  return (request: RecordedRequest): Response => {
    if (fail(request)) return jsonResponse(500);
    const list = habits(count());
    if (request.url === "/api/v1/habits") return jsonResponse(200, list);
    return jsonResponse(200, { habits: report(list) });
  };
}

function show(responder: (request: RecordedRequest) => Response | Promise<Response>) {
  const result = renderWithApi(<RecordsPage />, responder);
  act(() => result.session.signIn("token"));
  return result;
}

const button = (name: string) => screen.getByRole("button", { name });

afterEach(() => cleanup());

describe("RecordsPage", () => {
  it("starts on the week, with legend, stats and a table", async () => {
    const { requests } = show(serve(() => 2));
    await screen.findByTestId("report");
    const reportRequest = requests.find((request) => request.url.startsWith("/api/v1/reports/daily"))!;
    expect(reportRequest.url).toBe(`/api/v1/reports/daily?from=${reportStart("week", today)}&to=${today}`);

    expect(button("Semana").getAttribute("aria-pressed")).toBe("true");
    expect(within(screen.getByRole("list", { name: "Legenda" })).getAllByRole("listitem").map((item) => item.textContent)).toEqual([
      "Concluído",
      "Parcial",
      "Não realizado",
      "Sem registro",
    ]);
    expect(screen.getByTestId("stat-done").textContent).toBe("2");
    expect(screen.getAllByRole("row").length).toBeGreaterThan(1);
    expect(screen.getByRole("img").getAttribute("aria-label")).toContain("2 concluídos");
  });

  it("drops the response of a period that is no longer selected", async () => {
    let releaseMonth: () => void = () => {};
    const respond = serve(() => 1);
    show(async (request) => {
      const isMonth = request.url.startsWith("/api/v1/reports/daily") && request.url.includes(`from=${reportStart("month", today)}&`);
      const isYear = request.url.includes(`from=${reportStart("year", today)}&`);
      if (isMonth && !isYear) await new Promise<void>((resolve) => (releaseMonth = resolve));
      return respond(request);
    });
    await screen.findByTestId("report");
    fireEvent.click(button("Mês"));
    fireEvent.click(button("Ano"));
    await waitFor(() => expect(screen.getByRole("heading", { level: 2, name: /por mês$/ })).toBeTruthy());
    releaseMonth();
    await new Promise((resolve) => setTimeout(resolve, 10));
    expect(screen.getByRole("heading", { level: 2, name: /por mês$/ }).textContent).toContain("por mês");
    expect(screen.getByRole("row", { name: /^Janeiro/ })).toBeTruthy();
  });

  it("collapses many habit chips and keeps the selected one visible", async () => {
    show(serve(() => 30));
    await screen.findByTestId("report");
    const chips = () => within(screen.getByRole("group", { name: "Filtrar por hábito" })).getAllByRole("button");

    expect(chips()).toHaveLength(8);
    fireEvent.click(button("Mais 24 hábitos"));
    expect(chips()).toHaveLength(32);
    fireEvent.click(button("Hábito 20"));
    fireEvent.click(button("Mostrar menos"));
    expect(button("Hábito 20").getAttribute("aria-pressed")).toBe("true");
    expect(screen.getByRole("heading", { level: 2, name: /Hábito 20/ })).toBeTruthy();
    expect(screen.getByTestId("stat-done").textContent).toBe("1");
  });

  it("offers to retry and does not show another period under the chosen one", async () => {
    let failing = false;
    show(serve(() => 1, (request) => failing && request.url.startsWith("/api/v1/reports/daily")));
    await screen.findByTestId("report");
    failing = true;
    fireEvent.click(button("Mês"));
    await screen.findByRole("alert");
    expect(screen.queryByTestId("report")).toBeNull();

    failing = false;
    fireEvent.click(button("Tentar novamente"));
    await waitFor(() => expect(screen.queryByRole("alert")).toBeNull());
    await screen.findByTestId("report");
  });

  it("explains the empty state without habits", async () => {
    show(serve(() => 0));
    await screen.findByText("Seu histórico vai aparecer aqui");
    expect(screen.queryByTestId("stat-done")).toBeNull();
    expect(screen.getByRole("link", { name: "Ver hábitos" }).getAttribute("href")).toBe("/habitos");
  });
});
