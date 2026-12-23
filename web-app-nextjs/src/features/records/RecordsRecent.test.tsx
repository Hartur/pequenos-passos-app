// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { RecordsRecent } from "./RecordsRecent";

afterEach(() => cleanup());

describe("RecordsRecent", () => {
  it("names each state and shows no tag when nothing was scheduled", () => {
    render(
      <RecordsRecent
        days={[
          { date: "2026-12-10", label: "Hoje", state: "not-done", detail: "1 registro no dia" },
          { date: "2026-12-09", label: "Ontem", state: null, detail: "Nenhum hábito programado" },
        ]}
      />,
    );
    expect(screen.getAllByTestId("recent-tag").map((tag) => tag.textContent)).toEqual(["Não realizado"]);
    expect(screen.getAllByRole("listitem")).toHaveLength(2);
  });
});
