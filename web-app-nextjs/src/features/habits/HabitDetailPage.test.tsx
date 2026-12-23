// @vitest-environment jsdom
import { act, cleanup, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { jsonResponse, renderWithApi } from "@/client/testing/fake-api";
import { HabitDetailPage } from "./HabitDetailPage";

vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

afterEach(() => cleanup());

describe("HabitDetailPage", () => {
  it("shows the history of an archived habit, newest first, even before the start date", async () => {
    const { session, requests } = renderWithApi(<HabitDetailPage id="h" />, (request) => {
      if (request.url === "/api/v1/habits")
        return jsonResponse(200, [
          { id: "h", name: "Leitura", frequency: "DAILY", daysOfWeek: [], startDate: "2026-05-01", archivedAt: "2026-06-01T00:00:00Z" },
        ]);
      return jsonResponse(200, [
        { id: "1", habitId: "h", date: "2026-04-30", status: "NOT_DONE" },
        { id: "2", habitId: "h", date: "2026-05-02", status: "DONE", durationMinutes: 15, observation: "<b>texto</b>" },
      ]);
    });
    act(() => session.signIn("token"));

    await screen.findByRole("heading", { level: 1, name: "Leitura" });
    expect(requests[1].url).toMatch(/^\/api\/v1\/habits\/h\/logs\?from=2000-01-01&to=\d{4}-\d{2}-\d{2}$/);
    expect(screen.getAllByRole("heading", { level: 3 }).map((title) => title.textContent)).toEqual([
      "sábado, 2 de maio de 2026",
      "quinta-feira, 30 de abril de 2026",
    ]);
    expect(screen.getAllByTestId("log-status").map((status) => status.textContent)).toEqual(["Concluído", "Não realizado"]);
    expect(screen.getByText("Arquivado")).toBeTruthy();
    expect(screen.queryByText("Editar hábito")).toBeNull();
    // Texto da pessoa aparece como texto.
    expect(screen.getByText("<b>texto</b>")).toBeTruthy();
  });

  it("explains when the habit is not in the account", async () => {
    const { session, requests } = renderWithApi(<HabitDetailPage id="../me" />, () => jsonResponse(200, []));
    act(() => session.signIn("token"));
    expect((await screen.findByRole("alert")).textContent).toContain("Este hábito não foi encontrado.");
    expect(requests.map((request) => request.url)).toEqual(["/api/v1/habits"]);
  });
});
