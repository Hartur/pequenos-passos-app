// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { Habit } from "@/client/api/habit-models";
import { HabitListCard, type HabitListCardProps } from "./HabitListCard";

vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const habit: Habit = { id: "h", name: "Leitura", goal: 10, unit: "páginas", frequency: "SELECTED_DAYS", daysOfWeek: [1, 3], startDate: "2026-01-05" };

function show(overrides: Partial<HabitListCardProps> = {}) {
  const props: HabitListCardProps = {
    habit,
    bulk: false,
    selected: false,
    editing: false,
    busy: false,
    onPick: vi.fn(),
    onDayToggle: vi.fn(),
    onGoalChange: vi.fn(),
    onEdit: vi.fn(),
    onArchive: vi.fn(),
    onRemove: vi.fn(),
    ...overrides,
  };
  const result = render(<HabitListCard {...props} />);
  return { ...result, props };
}

afterEach(() => cleanup());

describe("HabitListCard", () => {
  it("links to the details and shows the days", () => {
    show();
    expect(screen.getByRole("link", { name: "Ver detalhes e histórico de Leitura" }).getAttribute("href")).toBe("/habitos/h");
    expect(screen.getAllByRole("button", { pressed: true }).map((day) => day.textContent)).toEqual(["Seg", "Qua"]);
    expect(screen.getByText("Meta: 10 páginas")).toBeTruthy();
    expect(screen.getByText("Seg, Qua")).toBeTruthy();
  });

  it("emits a new goal and rejects an invalid one", () => {
    const { props, rerender } = show();
    const field = screen.getByLabelText("Meta (páginas)") as HTMLInputElement;
    fireEvent.change(field, { target: { value: "-1" } });
    fireEvent.blur(field);
    expect(field.value).toBe("10");
    expect(screen.getByRole("alert").textContent).toContain("maior que zero");

    fireEvent.change(field, { target: { value: "12.5" } });
    fireEvent.keyDown(field, { key: "Enter" });
    expect(props.onGoalChange).toHaveBeenCalledWith(12.5);

    // A recusa da API recarrega o hábito, e o campo volta ao valor salvo.
    rerender(<HabitListCard {...props} habit={{ ...habit }} />);
    expect(field.value).toBe("10");
  });

  it("becomes a single toggle button in bulk mode", () => {
    const { container, props } = show({ bulk: true, selected: true });
    expect(container.querySelectorAll("button, a, input")).toHaveLength(1);
    const select = screen.getByRole("button", { pressed: true });
    fireEvent.click(select);
    expect(props.onPick).toHaveBeenCalled();
  });
});
