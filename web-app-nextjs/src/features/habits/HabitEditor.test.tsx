// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitWrite } from "@/client/api/habit-models";
import { HabitEditor } from "./HabitEditor";

const habit: Habit = {
  id: "h",
  name: "Respirar",
  category: "Meditação",
  unit: "ciclos",
  goal: 3,
  frequency: "SELECTED_DAYS",
  daysOfWeek: [1],
  context: "ao acordar",
  preferredTime: "07:30:00",
  startDate: "2026-01-05",
};

function show(value: Habit | null) {
  cleanup();
  const saved: HabitWrite[] = [];
  render(
    <HabitEditor
      habit={value}
      saving={false}
      error=""
      focusRequest={0}
      onSave={(write) => saved.push(write)}
      onCancel={() => {}}
      onRemove={() => {}}
    />,
  );
  return saved;
}

const field = (id: string) => document.getElementById(`habit-${id}`) as HTMLInputElement;
const submit = () => fireEvent.click(screen.getByRole("button", { name: "Salvar hábito" }));

beforeEach(() => vi.useFakeTimers({ toFake: ["Date"], now: new Date(2026, 11, 17, 9) }));
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("HabitEditor", () => {
  it("saves an edit without losing fields or free text values", () => {
    const saved = show(habit);
    expect(field("category").value).toBe("Meditação");
    expect(field("unit").value).toBe("ciclos");
    submit();
    expect(saved).toEqual([{ ...habit, description: "" }]);
  });

  it("counts the name and creates a daily habit starting today", () => {
    const saved = show(null);
    fireEvent.change(field("name"), { target: { value: " Ler " } });
    expect(document.getElementById("habit-name-help")?.textContent).toContain("5/80");
    submit();
    expect(saved[0]).toMatchObject({ name: "Ler", category: "", frequency: "DAILY", daysOfWeek: [], startDate: "2026-12-17" });
    expect(saved[0]).not.toHaveProperty("id");
  });

  it("does not save without a name or without any day", () => {
    let saved = show(null);
    submit();
    expect(saved).toEqual([]);
    expect(screen.getByText("Informe o nome do hábito.")).toBeTruthy();

    saved = show(habit);
    fireEvent.click(screen.getByRole("button", { name: "Segunda-feira" }));
    submit();
    expect(saved).toEqual([]);
    expect(screen.getByText("Escolha ao menos um dia da semana.")).toBeTruthy();
  });

  it("does not erase the goal when the browser rejects the typed number", () => {
    const saved = show(habit);
    Object.defineProperty(field("goal"), "validity", { value: { badInput: true } });
    fireEvent.change(field("goal"), { target: { value: "" } });
    submit();
    expect(saved).toEqual([]);
  });

  it("saves the picked start date", () => {
    const saved = show(habit);
    fireEvent.change(field("start"), { target: { value: "2026-01-20" } });
    submit();
    expect(saved[0].startDate).toBe("2026-01-20");
  });

  it("moves focus to the panel when it opens", () => {
    show(null);
    expect(document.activeElement?.id).toBe("editor-title");
  });
});
