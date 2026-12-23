// @vitest-environment jsdom
import { act, cleanup, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { jsonResponse, renderWithApi } from "../testing/fake-api";
import { navigation } from "../testing/navigation-mock";
import { ActiveHabitChoiceGate } from "./ActiveHabitChoiceGate";
import { reloadAt } from "./full-navigation";
import { RequireAuth } from "./RequireAuth";

vi.mock("next/navigation", async () => (await import("../testing/navigation-mock")).navigationModule);
vi.mock("./full-navigation", () => ({ reloadAt: vi.fn() }));

afterEach(() => cleanup());

describe("RequireAuth", () => {
  beforeEach(() => {
    navigation.reset("/habitos/123", "?x=1");
    vi.mocked(reloadAt).mockReset();
  });

  it("restores the session with the cookie and shows the page", async () => {
    const { requests } = renderWithApi(<RequireAuth>conteúdo</RequireAuth>, () => jsonResponse(200, { accessToken: "restored" }));
    expect(screen.queryByText("conteúdo")).toBeNull();
    await screen.findByText("conteúdo");
    expect(requests.map((request) => request.url)).toEqual(["/api/v1/auth/refresh"]);
    expect(reloadAt).not.toHaveBeenCalled();
    expect(navigation.replace).not.toHaveBeenCalled();
  });

  it("goes to the login and comes back to the same page when there is no session", async () => {
    renderWithApi(<RequireAuth>conteúdo</RequireAuth>, () => jsonResponse(401));
    // Carga completa: as rotas preservadas pelo <Activity> e o token em memória não sobrevivem à sessão.
    await waitFor(() => expect(reloadAt).toHaveBeenCalledWith("/entrar?returnUrl=%2Fhabitos%2F123%3Fx%3D1"));
    expect(navigation.replace).not.toHaveBeenCalled();
    expect(screen.queryByText("conteúdo")).toBeNull();
  });

  it("goes to the login when the session expires while the page is open", async () => {
    const { session } = renderWithApi(<RequireAuth>conteúdo</RequireAuth>, () => jsonResponse(200, { accessToken: "restored" }));
    await screen.findByText("conteúdo");
    act(() => session.signOut("expired"));
    // Carga completa: as rotas preservadas pelo <Activity> e o token em memória não sobrevivem à sessão.
    await waitFor(() => expect(reloadAt).toHaveBeenCalledWith("/entrar?returnUrl=%2Fhabitos%2F123%3Fx%3D1"));
    expect(navigation.replace).not.toHaveBeenCalled();
    expect(screen.queryByText("conteúdo")).toBeNull();
  });

  it("goes to the login without a return URL after signing out", async () => {
    const { session } = renderWithApi(<RequireAuth>conteúdo</RequireAuth>, () => jsonResponse(200, { accessToken: "restored" }));
    await screen.findByText("conteúdo");
    act(() => session.signOut("logout"));
    await waitFor(() => expect(reloadAt).toHaveBeenCalledWith("/entrar"));
    expect(navigation.replace).not.toHaveBeenCalled();
  });
});

describe("ActiveHabitChoiceGate", () => {
  beforeEach(() => navigation.reset("/hoje"));

  it("goes to the habit choice when it is pending", async () => {
    const { requests } = renderWithApi(<ActiveHabitChoiceGate>conteúdo</ActiveHabitChoiceGate>, () =>
      jsonResponse(200, { pending: true, candidates: [] }),
    );
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/escolher-habito"));
    expect(requests[0].url).toBe("/api/v1/me/active-habit");
    expect(screen.queryByText("conteúdo")).toBeNull();
  });

  it("shows the page when there is nothing to choose", async () => {
    renderWithApi(<ActiveHabitChoiceGate>conteúdo</ActiveHabitChoiceGate>, () => jsonResponse(200, { pending: false, candidates: [] }));
    await screen.findByText("conteúdo");
    expect(navigation.replace).not.toHaveBeenCalled();
  });

  it("does not block the page when the check fails", async () => {
    renderWithApi(<ActiveHabitChoiceGate>conteúdo</ActiveHabitChoiceGate>, () => jsonResponse(500, { code: "HTTP_500" }));
    await screen.findByText("conteúdo");
  });
});
