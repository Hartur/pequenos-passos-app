// @vitest-environment jsdom
import { act, cleanup, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { AppShell } from "./AppShell";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const longName = "José Robscleiton Da Silva Oliveira Santos";

function account(request: RecordedRequest): Response {
  if (request.url.endsWith("/me")) return jsonResponse(200, { id: "1", email: "p@example.com", displayName: longName, timezone: "UTC" });
  if (request.url.endsWith("/me/plan")) return jsonResponse(200, { plan: "PREMIUM", limits: {}, usage: { activeHabits: 1, dailyLogs: 0 } });
  return jsonResponse(404);
}

afterEach(() => cleanup());
beforeEach(() => navigation.reset("/habitos/123"));

describe("AppShell", () => {
  it("shows the four destinations, the current one and the account", async () => {
    const { session, requests } = renderWithApi(<AppShell>página</AppShell>, account);
    act(() => session.signIn("token"));
    await waitFor(() => expect(screen.getAllByText(longName).length).toBeGreaterThan(0));

    const [sideNav, bottomNav] = screen.getAllByRole("navigation", { name: "Navegação principal" });
    expect(within(sideNav).getAllByRole("link").map((link) => link.textContent)).toEqual(["Hoje", "Hábitos", "Registros", "Mais"]);
    expect(within(sideNav).getByRole("link", { current: "page" }).textContent).toBe("Hábitos");
    expect(within(bottomNav).getByRole("link", { current: "page" }).textContent).toBe("Hábitos");
    expect(screen.getByText("Plano Premium")).toBeTruthy();
    expect(screen.getAllByText("JS").length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: "Abrir sua conta em Mais" }).getAttribute("href")).toBe("/mais");
    expect(screen.getByRole("main").textContent).toBe("página");
    expect(requests.map((request) => request.headers.get("Authorization"))).toEqual(["Bearer token", "Bearer token"]);
  });

  it("explains when the account cannot be loaded", async () => {
    const { session } = renderWithApi(<AppShell>página</AppShell>, () => jsonResponse(500));
    act(() => session.signIn("token"));
    await screen.findByText("Conta indisponível");
    expect(screen.getByText("Plano indisponível")).toBeTruthy();
  });

  it("reloads the account when a screen says it changed", async () => {
    const { session, client, requests } = renderWithApi(<AppShell>página</AppShell>, account);
    act(() => session.signIn("token"));
    await waitFor(() => expect(requests).toHaveLength(2));
    act(() => client.notifyAccountChanged());
    await waitFor(() => expect(requests).toHaveLength(4));
  });
});
