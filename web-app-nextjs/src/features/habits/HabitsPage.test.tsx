// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Habit } from "@/client/api/habit-models";
import { Hideable, leaveAndReturn } from "@/client/testing/activity";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { HabitsPage } from "./HabitsPage";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const habit = (id: string, values: Partial<Habit> = {}): Habit => ({
  id,
  name: `Hábito ${id}`,
  frequency: "DAILY",
  daysOfWeek: [1, 2, 3, 4, 5, 6, 7],
  context: "no sofá",
  preferredTime: "07:30:00",
  startDate: "2026-01-05",
  ...values,
});

interface Server {
  habits: Habit[];
  plan?: "FREE" | "PREMIUM";
  /** Resposta própria para um pedido de alteração; sem ela, a alteração é aplicada. */
  change?: (request: RecordedRequest) => Response | undefined;
}

function serve(server: Server) {
  return (request: RecordedRequest): Response => {
    const { url, method } = request;
    if (url === "/api/v1/me") return jsonResponse(200, { id: "1", email: "a@example.com", displayName: "Ana", timezone: "UTC" });
    if (url === "/api/v1/me/plan") {
      const plan = server.plan ?? "PREMIUM";
      return jsonResponse(200, { plan, limits: { activeHabits: plan === "FREE" ? 1 : 30, dailyLogsPerHabit: 1 }, usage: {} });
    }
    if (url === "/api/v1/habits" && method === "GET") return jsonResponse(200, server.habits);
    const custom = server.change?.(request);
    if (custom) return custom;
    const id = decodeURIComponent(url.split("/")[4] ?? "");
    const current = server.habits.find((item) => item.id === id);
    if (method === "DELETE") {
      server.habits = server.habits.filter((item) => item.id !== id);
      return jsonResponse(204);
    }
    let updated: Habit;
    if (url.endsWith("/archive")) updated = { ...current!, archivedAt: "2026-12-17T00:00:00Z" };
    else if (url.endsWith("/unarchive")) updated = { ...current!, archivedAt: null };
    else updated = { ...(request.body as Habit), id: id || "new" };
    server.habits = current ? server.habits.map((item) => (item.id === updated.id ? updated : item)) : [...server.habits, updated];
    return jsonResponse(200, updated);
  };
}

async function render(server: Server) {
  const result = renderWithApi(<HabitsPage />, serve(server));
  act(() => result.session.signIn("token"));
  await screen.findByText(/^\d+ hábitos? ativos?/);
  return result;
}

const button = (name: string) => screen.getByRole("button", { name });
const changes = (requests: RecordedRequest[]) => requests.filter((request) => request.method !== "GET");
const editorTitle = () => screen.queryByRole("heading", { level: 2, name: /^(Novo|Editar) hábito$/ });

beforeEach(() => navigation.reset("/habitos"));
afterEach(() => cleanup());

describe("HabitsPage", () => {
  it("counts active habits and keeps the archived ones apart", async () => {
    await render({ habits: [habit("a"), habit("b", { archivedAt: "2026-02-01T00:00:00Z" })] });
    await waitFor(() => expect(screen.getByText("1 hábito ativo · Plano Premium")).toBeTruthy());
    const archived = screen.getByRole("region", { name: "Arquivados" });
    expect(within(archived).getByRole("link").getAttribute("href")).toBe("/habitos/b");
    expect(screen.getAllByRole("article")).toHaveLength(1);
    expect(editorTitle()).toBeNull();
  });

  it("explains the plan limit instead of opening the editor", async () => {
    await render({ habits: [habit("a")], plan: "FREE" });
    fireEvent.click(button("Novo hábito"));
    expect(editorTitle()).toBeNull();
    expect(screen.getByText(/plano gratuito permite 1 hábito ativo/)).toBeTruthy();
    expect(screen.getByRole("link", { name: "Ver planos" }).getAttribute("href")).toBe("/mais");
  });

  it("opens the creation editor when asked by the URL and clears the URL", async () => {
    navigation.reset("/habitos", "?novo=1");
    await render({ habits: [] });
    await waitFor(() => expect(editorTitle()?.textContent).toBe("Novo hábito"));
    expect(navigation.replace).toHaveBeenCalledWith("/habitos");
  });

  it("opens the editor of the habit asked by the URL", async () => {
    navigation.reset("/habitos", "?editar=a");
    await render({ habits: [habit("a")] });
    await waitFor(() => expect(editorTitle()?.textContent).toBe("Editar hábito"));
    expect((screen.getByLabelText("Nome") as HTMLInputElement).value).toBe("Hábito a");
  });

  it("creates a habit from the panel", async () => {
    const { requests } = await render({ habits: [] });
    fireEvent.click(button("Novo hábito"));
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: " Ler " } });
    fireEvent.click(button("Salvar hábito"));
    await waitFor(() => expect(editorTitle()).toBeNull());
    const [post] = changes(requests);
    expect(`${post.method} ${post.url}`).toBe("POST /api/v1/habits");
    expect(post.body).toMatchObject({ name: "Ler", frequency: "DAILY", daysOfWeek: [] });
    await screen.findByText("Hábito “Ler” salvo.");
  });

  it("does not announce the old confirmation again after leaving the screen and coming back (E1)", async () => {
    const result = renderWithApi(
      <Hideable>
        <HabitsPage />
      </Hideable>,
      serve({ habits: [] }),
    );
    act(() => result.session.signIn("token"));
    await screen.findByText(/^\d+ hábitos? ativos?/);
    fireEvent.click(button("Novo hábito"));
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Ler" } });
    fireEvent.click(button("Salvar hábito"));
    await screen.findByText("Hábito “Ler” salvo.");

    leaveAndReturn();

    expect(screen.queryByText("Hábito “Ler” salvo.")).toBeNull();
    expect(screen.getByText("Ler")).toBeTruthy();
  });

  it("saves a quick day change with the whole habit", async () => {
    const { requests } = await render({ habits: [habit("a")] });
    fireEvent.click(button("Domingo"));
    await waitFor(() => expect(button("Domingo").getAttribute("aria-pressed")).toBe("false"));
    const [put] = changes(requests);
    expect(put.url).toBe("/api/v1/habits/a");
    expect(put.body).toMatchObject({
      frequency: "SELECTED_DAYS",
      daysOfWeek: [1, 2, 3, 4, 5, 6],
      context: "no sofá",
      preferredTime: "07:30:00",
    });
  });

  it("keeps at least one day in the quick edit", async () => {
    const { requests } = await render({ habits: [habit("a", { frequency: "SELECTED_DAYS", daysOfWeek: [1] })] });
    fireEvent.click(button("Segunda-feira"));
    expect(screen.getByRole("alert").textContent).toBe("Um hábito precisa de ao menos um dia da semana.");
    expect(changes(requests)).toHaveLength(0);
  });

  it("refreshes the account and explains when the API refuses a reactivation", async () => {
    const server: Server = {
      habits: [habit("b", { archivedAt: "2026-02-01T00:00:00Z" })],
      change: () => jsonResponse(409, { code: "PLAN_LIMIT_ACTIVE_HABITS", limit: 30 }),
    };
    const { client } = await render(server);
    const accountChanged = vi.fn();
    client.onAccountChanged(accountChanged);
    fireEvent.click(button("Reativar Hábito b"));
    expect((await screen.findByText(/até 30 hábitos ativos/)).textContent).toContain("arquivar um deles");
    expect(accountChanged).toHaveBeenCalled();
  });

  it("reloads and explains a version conflict", async () => {
    const server: Server = { habits: [habit("a")] };
    server.change = () => {
      server.habits = [habit("a", { frequency: "SELECTED_DAYS", daysOfWeek: [1, 2] })];
      return jsonResponse(409, { code: "VERSION_CONFLICT", currentVersion: 2 });
    };
    await render(server);
    fireEvent.click(button("Domingo"));
    expect((await screen.findByRole("alert")).textContent).toContain("alterado em outro lugar");
    await waitFor(() => expect(button("Quarta-feira").getAttribute("aria-pressed")).toBe("false"));
  });

  it("removes several after confirming and reports partial failures", async () => {
    const server: Server = {
      habits: [habit("a"), habit("b")],
      change: (request) => (request.url.endsWith("/b") ? jsonResponse(500) : undefined),
    };
    const { requests } = await render(server);
    fireEvent.click(button("Remover vários"));
    const selectable = screen.getAllByRole("button", { pressed: false }).filter((item) => item.textContent?.startsWith("Hábito"));
    expect(selectable).toHaveLength(2);
    for (const item of selectable) fireEvent.click(item);
    expect(screen.getAllByRole("button", { pressed: true })).toHaveLength(2);
    fireEvent.click(button("Excluir 2 hábitos"));

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading").textContent).toBe("Excluir 2 hábitos?");
    expect(changes(requests)).toHaveLength(0);
    fireEvent.click(within(dialog).getByRole("button", { name: "Excluir 2 hábitos" }));

    expect((await screen.findByRole("alert")).textContent).toBe("Não foi possível excluir 1 de 2 hábitos. A lista foi atualizada.");
    expect(changes(requests).map((request) => `${request.method} ${request.url}`)).toEqual(["DELETE /api/v1/habits/a", "DELETE /api/v1/habits/b"]);
    await waitFor(() => expect(screen.getAllByRole("article")).toHaveLength(1));
    expect(screen.queryByText(/selecionados?\./)).toBeNull();
  });

  it("does not remove when the confirmation is cancelled", async () => {
    const { requests } = await render({ habits: [habit("a")] });
    fireEvent.click(button("Remover Hábito a"));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancelar" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(changes(requests)).toHaveLength(0);
  });

  it("closes the editor and returns focus to the button that opened it", async () => {
    await render({ habits: [habit("a")] });
    const opener = button("Editar detalhes de Hábito a");
    opener.focus();
    fireEvent.click(opener);
    await waitFor(() => expect(document.activeElement?.id).toBe("editor-title"));
    expect(screen.getByText("Editando no painel.")).toBeTruthy();
    fireEvent.click(button("Cancelar"));
    await waitFor(() => expect(document.activeElement).toBe(button("Editar detalhes de Hábito a")));
  });

  it('focuses "Novo hábito" when there is no button to return to', async () => {
    navigation.reset("/habitos", "?novo=1");
    await render({ habits: [] });
    await waitFor(() => expect(editorTitle()).not.toBeNull());
    fireEvent.click(button("Cancelar"));
    await waitFor(() => expect(document.activeElement).toBe(button("Novo hábito")));
  });

  it("closes the editor when the habit being edited is archived", async () => {
    await render({ habits: [habit("a")] });
    fireEvent.click(button("Editar detalhes de Hábito a"));
    await waitFor(() => expect(editorTitle()).not.toBeNull());
    fireEvent.click(button("Arquivar Hábito a"));
    await waitFor(() => expect(editorTitle()).toBeNull());
    await screen.findByText("“Hábito a” foi arquivado.");
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.getByRole("region", { name: "Arquivados" })).toBeTruthy();
  });
});
