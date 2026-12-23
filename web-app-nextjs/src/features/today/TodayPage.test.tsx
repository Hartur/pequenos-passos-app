// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Habit, HabitLog } from "@/client/api/habit-models";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { TodayPage } from "./TodayPage";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const today = "2026-12-17"; // quinta-feira
const habit: Habit = { id: "h", name: "Leitura", goal: 10, unit: "páginas", frequency: "DAILY", daysOfWeek: [], startDate: "2020-01-01" };
const log = (values: Partial<HabitLog> = {}): HabitLog => ({
  id: "existing",
  habitId: "h",
  date: today,
  status: "PARTIALLY_DONE",
  quantity: 5,
  ...values,
});

interface Server {
  habits: Habit[];
  logs: HabitLog[];
  premium: boolean;
  /** Resposta do próximo PUT ou DELETE de registro; o padrão grava. */
  write?: (request: RecordedRequest) => Response | Promise<Response>;
}

function serve(server: Server) {
  return (request: RecordedRequest): Response | Promise<Response> => {
    const url = request.url;
    if (url === "/api/v1/me") return jsonResponse(200, { id: "1", email: "a@example.com", displayName: "Ana Souza", timezone: "UTC" });
    if (url === "/api/v1/me/plan")
      return jsonResponse(200, { plan: server.premium ? "PREMIUM" : "FREE", limits: {}, usage: { activeHabits: 1, dailyLogs: 0 } });
    if (url === "/api/v1/habits") return jsonResponse(200, server.habits);
    if (url.startsWith("/api/v1/reports/daily")) return jsonResponse(200, { habits: [] });
    if (request.method === "GET" && url.includes("/logs?")) return jsonResponse(200, server.logs);
    if (server.write) return server.write(request);
    if (request.method === "DELETE") {
      server.logs = [];
      return jsonResponse(204);
    }
    const saved = { ...(request.body as object), id: url.split("/").pop(), habitId: "h" } as HabitLog;
    server.logs = [saved];
    return jsonResponse(200, saved);
  };
}

async function render(server: Server) {
  const result = renderWithApi(<TodayPage />, serve(server));
  act(() => result.session.signIn("token"));
  await screen.findAllByRole("article");
  return result;
}

const check = () => screen.getByRole("button", { name: /^(Concluir|Desmarcar) Leitura$/ }) as HTMLButtonElement;
const status = () => screen.getByTestId("habit-status").textContent;
const writes = (requests: RecordedRequest[]) => requests.filter((request) => request.method === "PUT" || request.method === "DELETE");
const pressedDay = () => screen.getByRole("button", { pressed: true }).querySelector("span:nth-child(2)")?.textContent;
const days = () => within(screen.getByRole("group", { name: "Dia da semana" })).getAllByRole("button");

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"], now: new Date(2026, 11, 17, 9) });
  navigation.reset("/hoje");
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("TodayPage", () => {
  it("greets the person and shows the card with the quantity of the day", async () => {
    await render({ habits: [habit], logs: [log()], premium: false });
    await waitFor(() => expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bom dia, Ana"));
    expect(status()).toBe("Parcial · 5 de 10 páginas");
    expect(screen.getByTestId("summary-total").textContent).toBe("0 de 1 concluído");
  });

  it("updates the record loaded from the API, keeping its details", async () => {
    const { requests } = await render({
      habits: [habit],
      logs: [log({ durationMinutes: 20, observation: "capítulo 3", occurredAt: "2026-01-01T10:00:00Z" })],
      premium: false,
    });
    fireEvent.click(check());
    await waitFor(() => expect(check().getAttribute("aria-label")).toBe("Desmarcar Leitura"));
    const [put] = writes(requests);
    expect(put.url).toBe("/api/v1/habits/h/logs/existing");
    expect(put.body).toMatchObject({
      date: today,
      status: "DONE",
      quantity: 10,
      durationMinutes: 20,
      observation: "capítulo 3",
      occurredAt: "2026-01-01T10:00:00Z",
      source: "WEB",
    });
  });

  it("ignores a double click and reuses the new id when retrying after a failure", async () => {
    let fail = true;
    const server: Server = { habits: [habit], logs: [], premium: false };
    server.write = (request) => {
      if (fail) throw new TypeError("offline");
      server.write = undefined;
      return serve(server)(request);
    };
    const { requests } = await render(server);
    fireEvent.click(check());
    fireEvent.click(check());
    expect((await screen.findByRole("alert")).textContent).toContain("Sem conexão");
    expect(writes(requests)).toHaveLength(1);

    fail = false;
    fireEvent.click(check());
    await waitFor(() => expect(check().getAttribute("aria-label")).toBe("Desmarcar Leitura"));
    const [first, retry] = writes(requests);
    expect(retry.url).toBe(first.url);
    expect(first.url).toMatch(/^\/api\/v1\/habits\/h\/logs\/[0-9a-f-]{36}$/);
  });

  it("deletes the record when a finished habit is unchecked", async () => {
    const { requests } = await render({ habits: [habit], logs: [log({ status: "DONE", quantity: 10 })], premium: false });
    fireEvent.click(check());
    await waitFor(() => expect(status()).toBe("Sem registro · 0 de 10 páginas"));
    expect(writes(requests).map((request) => `${request.method} ${request.url}`)).toEqual(["DELETE /api/v1/habits/h/logs/existing"]);
  });

  it("explains the daily limit neutrally and reloads", async () => {
    const server: Server = { habits: [habit], logs: [], premium: false };
    server.write = () => {
      server.logs = [log()];
      return jsonResponse(409, { code: "PLAN_LIMIT_DAILY_LOGS", limit: 1 });
    };
    await render(server);
    fireEvent.click(check());
    expect((await screen.findByRole("alert")).textContent).toContain("1 registro por hábito por dia");
    await waitFor(() => expect(status()).toBe("Parcial · 5 de 10 páginas"));
  });

  it("reloads and explains a version conflict", async () => {
    const server: Server = { habits: [habit], logs: [], premium: false };
    server.write = () => {
      server.logs = [log({ status: "DONE", quantity: 10 })];
      return jsonResponse(409, { code: "VERSION_CONFLICT", currentVersion: 3 });
    };
    await render(server);
    fireEvent.click(check());
    expect((await screen.findByRole("alert")).textContent).toContain("alterado em outro lugar");
    await waitFor(() => expect(status()).toBe("Concluído · 10 de 10 páginas"));
  });

  it("shows how many records the day has on Premium", async () => {
    await render({ habits: [habit], logs: [log({ id: "1", status: "DONE", quantity: 10 }), log({ id: "2" })], premium: true });
    await screen.findByText("2 registros neste dia");
    expect(status()).toBe("Parcial · 5 de 10 páginas");
  });

  it("registers a past day of the week and returns to today", async () => {
    const { requests } = await render({ habits: [habit], logs: [], premium: false });
    fireEvent.click(days()[0]); // segunda-feira, 14
    expect(screen.queryByRole("article")).toBeNull(); // nada do dia anterior fica clicável
    await screen.findAllByRole("article");
    expect(screen.getByText(/^Registrando segunda-feira/)).toBeTruthy();
    fireEvent.click(check());
    await waitFor(() => expect(writes(requests)).toHaveLength(1));
    expect(writes(requests)[0].body).toMatchObject({ date: "2026-12-14" });

    fireEvent.click(screen.getByRole("button", { name: "Voltar para hoje" }));
    await waitFor(() => expect(screen.queryByText(/^Registrando/)).toBeNull());
    expect(pressedDay()).toBe("17");
  });

  it("goes to previous weeks keeping the weekday", async () => {
    await render({ habits: [habit], logs: [], premium: false });
    fireEvent.click(screen.getByRole("button", { name: "Semana anterior" }));
    await screen.findAllByRole("article");
    expect(pressedDay()).toBe("10");
    expect(screen.getByRole("navigation", { name: "Semana" }).textContent).toContain("7");
    expect(days().every((day) => !(day as HTMLButtonElement).disabled)).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: "Próxima semana" }));
    await waitFor(() => expect(pressedDay()).toBe("17"));
    expect(screen.queryByText(/^Registrando/)).toBeNull();
  });

  it("shows future days without letting them be registered", async () => {
    const { requests } = await render({ habits: [habit], logs: [], premium: false });
    fireEvent.click(days()[5]); // sábado, 19
    await screen.findByText(/Dias futuros não podem ser registrados/);
    await screen.findAllByRole("article");
    expect(days()[5].getAttribute("aria-label")).toBe("sábado, 19 de dezembro, dia futuro");
    expect(check().disabled).toBe(true);
    const detail = screen.getByRole("button", { name: "Detalhar Leitura" });
    expect(detail.getAttribute("aria-disabled")).toBe("true");
    fireEvent.click(check());
    fireEvent.click(detail);
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(writes(requests)).toHaveLength(0);
  });

  it("saves the complement of the day from the dialog", async () => {
    const { requests } = await render({ habits: [habit], logs: [], premium: false });
    fireEvent.click(screen.getByRole("button", { name: "Detalhar Leitura" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Parcial" }));
    fireEvent.change(within(dialog).getByLabelText("Observação (opcional)"), { target: { value: "  capítulo 4 " } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar registro" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(writes(requests)[0].body).toMatchObject({ status: "PARTIALLY_DONE", quantity: 5, observation: "capítulo 4", date: today });
  });

  it("invites to create a habit when there is none", async () => {
    const result = renderWithApi(<TodayPage />, serve({ habits: [], logs: [], premium: false }));
    act(() => result.session.signIn("token"));
    expect((await screen.findByRole("heading", { name: "Comece com um hábito" })).tagName).toBe("H2");
    expect(screen.getByRole("link", { name: "Criar hábito" }).getAttribute("href")).toBe("/habitos?novo=1");
  });

  it("offers to try again when loading fails", async () => {
    let fail = true;
    const server = serve({ habits: [habit], logs: [], premium: false });
    const result = renderWithApi(<TodayPage />, (request) => (fail && request.url === "/api/v1/habits" ? jsonResponse(500) : server(request)));
    act(() => result.session.signIn("token"));
    const retry = await screen.findByRole("button", { name: "Tentar novamente" });
    expect(screen.queryByText("Carregando seus hábitos…")).toBeNull();
    fail = false;
    fireEvent.click(retry);
    await screen.findAllByRole("article");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("reloads when the person comes back to the tab", async () => {
    const server: Server = { habits: [habit], logs: [], premium: false };
    await render(server);
    server.logs = [log({ status: "DONE", quantity: 10 })];
    act(() => {
      window.dispatchEvent(new Event("online"));
    });
    await waitFor(() => expect(status()).toBe("Concluído · 10 de 10 páginas"));
  });
});
