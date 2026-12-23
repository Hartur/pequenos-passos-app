// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import type { HabitLog } from "@/client/api/habit-models";
import { HabitCard } from "./HabitCard";

const habit = {
  id: "h",
  name: "Leitura",
  category: "Leitura",
  goal: 10,
  unit: "páginas",
  preferredTime: "07:30:00",
  frequency: "DAILY" as const,
  daysOfWeek: [],
  startDate: "2026-01-01",
};
const log = (status: HabitLog["status"], quantity?: number): HabitLog => ({ id: status, habitId: "h", date: "2026-12-17", status, quantity });

function show(logs: HabitLog[], premium = false) {
  cleanup();
  render(<HabitCard item={{ habit, logs }} premium={premium} busy={false} locked={false} onToggle={() => {}} onDetail={() => {}} />);
  const status = screen.getByTestId("habit-status");
  return {
    status: status.textContent,
    icon: status.querySelector("svg")?.getAttribute("data-state"),
  };
}

afterEach(() => cleanup());

describe("HabitCard", () => {
  const checkLabel = () => screen.getAllByRole("button").at(-1)?.getAttribute("aria-label");

  it("shows the meta and a missing record without failure language", () => {
    const card = show([]);
    expect(screen.getByText("Leitura · Meta: 10 páginas · 07:30")).toBeTruthy();
    expect(card.status).toBe("Sem registro · 0 de 10 páginas");
    expect(card.icon).toBe("none");
    expect(checkLabel()).toBe("Concluir Leitura");
  });

  it("shows the last record of the day and, on Premium, how many there are", () => {
    const card = show([log("DONE", 10), log("PARTIALLY_DONE", 5)], true);
    expect(card.status).toBe("Parcial · 5 de 10 páginas");
    expect(card.icon).toBe("partial");
    expect(screen.getByText("2 registros neste dia")).toBeTruthy();
  });

  it('marks "Não fiz" with its own icon and offers to undo a finished habit', () => {
    const notDone = show([log("NOT_DONE", 0)]);
    expect(notDone.status).toBe("Não realizado · 0 de 10 páginas");
    expect(notDone.icon).toBe("not-done");
    expect(screen.queryByText(/registros? neste dia/)).toBeNull();
    show([log("DONE")]);
    expect(checkLabel()).toBe("Desmarcar Leitura");
  });
});
