// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitLog } from "@/client/api/habit-models";
import { LogDialog, type LogValues } from "./LogDialog";

const habit: Habit = { id: "h", name: "Leitura", goal: 10, unit: "páginas", frequency: "DAILY", daysOfWeek: [], startDate: "2026-01-01" };

function open(options: { log?: HabitLog; goal?: number | null; fails?: boolean } = {}) {
  const saved: LogValues[] = [];
  const onClose = vi.fn();
  render(
    <LogDialog
      habit={options.goal === null ? { ...habit, goal: undefined } : habit}
      log={options.log}
      when="Hoje"
      save={async (values) => {
        saved.push(values);
        if (options.fails) throw new Error("falhou");
      }}
      errorMessage={() => "Não foi possível salvar."}
      onClose={onClose}
    />,
  );
  return { saved, onClose };
}

const click = (name: string) => fireEvent.click(screen.getByRole("button", { name }));
const status = () => screen.getByTestId("log-status").textContent;
const submit = () => screen.getByRole("button", { name: "Salvar registro" }) as HTMLButtonElement;

afterEach(() => cleanup());

describe("LogDialog", () => {
  it("requires a result before saving", () => {
    open();
    expect(screen.getByRole("dialog")).toBeTruthy();
    expect(submit().disabled).toBe(true);
  });

  it("derives the result from the shortcuts and the stepper", async () => {
    const { saved, onClose } = open();
    click("Parcial");
    expect(status()).toBe("Parcial: 50% da meta");
    click("Aumentar");
    expect(status()).toBe("Parcial: 60% da meta");
    click("Completa");
    expect(status()).toBe("Concluído");
    click("Não fiz");
    expect(status()).toBe("Não realizado");
    click("Salvar registro");
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(saved).toEqual([{ status: "NOT_DONE", quantity: 0, durationMinutes: undefined, observation: undefined }]);
  });

  it("highlights the option that matches the typed quantity and asks only for it", () => {
    open();
    const input = screen.getByLabelText("Quanto você fez?");
    for (const [value, label] of [["0", "Não fiz"], ["3", "Parcial"], ["10", "Completa"], ["12", "Completa"]]) {
      fireEvent.change(input, { target: { value } });
      expect(screen.getByRole("button", { pressed: true }).textContent).toBe(label);
    }
    expect(screen.getAllByRole("spinbutton")).toHaveLength(1);
    expect(screen.queryByText(/Duração/)).toBeNull();
  });

  it("keeps the status and details of an existing record when the quantity does not change", async () => {
    const { saved } = open({
      log: { id: "1", habitId: "h", date: "2026-12-17", status: "DONE", quantity: 4, durationMinutes: 20, observation: "capítulo 3" },
    });
    click("Salvar registro");
    await waitFor(() => expect(saved).toEqual([{ status: "DONE", quantity: 4, durationMinutes: 20, observation: "capítulo 3" }]));
  });

  it("asks for the result directly when the habit has no goal", async () => {
    const { saved } = open({ goal: null });
    click("Parcial");
    click("Salvar registro");
    await waitFor(() => expect(saved[0]?.status).toBe("PARTIALLY_DONE"));
  });

  it("stays open and explains when saving fails", async () => {
    const { onClose } = open({ fails: true });
    click("Completa");
    click("Salvar registro");
    expect((await screen.findByRole("alert")).textContent).toBe("Não foi possível salvar.");
    expect(onClose).not.toHaveBeenCalled();
    expect(submit().disabled).toBe(false);
  });
});
