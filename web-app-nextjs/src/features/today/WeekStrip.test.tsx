// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { WeekStrip } from "./WeekStrip";

afterEach(() => cleanup());

describe("WeekStrip", () => {
  it("names each day with its state, marks future days and emits the choice", () => {
    const onPick = vi.fn();
    render(
      <WeekStrip
        days={["2026-12-14", "2026-12-15", "2026-12-16", "2026-12-17", "2026-12-18", "2026-12-19", "2026-12-20"]}
        states={["done", "partial", "not-done", "none"]}
        selected="2026-12-17"
        today="2026-12-17"
        onPick={onPick}
      />,
    );
    const buttons = screen.getAllByRole("button");
    expect(buttons.slice(0, 3).map((button) => button.getAttribute("aria-label"))).toEqual([
      "segunda-feira, 14 de dezembro, concluído",
      "terça-feira, 15 de dezembro, parcial",
      "quarta-feira, 16 de dezembro, não realizado",
    ]);
    expect(buttons[3].getAttribute("aria-pressed")).toBe("true");
    expect(buttons.map((button) => button.getAttribute("data-state") === "future")).toEqual([false, false, false, false, true, true, true]);
    expect(buttons[4].getAttribute("aria-label")).toBe("sexta-feira, 18 de dezembro, dia futuro");
    expect(screen.getAllByRole("listitem").map((item) => item.textContent)).toEqual(["Concluído", "Parcial", "Não realizado", "Sem registro"]);

    fireEvent.click(buttons[0]);
    fireEvent.click(buttons[5]);
    expect(onPick.mock.calls.map(([day]) => day)).toEqual(["2026-12-14", "2026-12-19"]);
  });
});
