// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Subscription } from "@/client/api/models";
import { Hideable, leaveAndReturn } from "@/client/testing/activity";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { ActiveHabitPage } from "./ActiveHabitPage";
import { SubscriptionPage } from "./SubscriptionPage";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const text = () => document.body.textContent!.replace(/\s+/g, " ");
const click = async (name: string | RegExp, container: HTMLElement = document.body) => {
  await act(async () => {
    fireEvent.click(within(container).getByRole("button", { name }));
  });
};
const posts = (requests: RecordedRequest[]) => requests.filter((request) => request.method === "POST").map((request) => request.url);

afterEach(() => cleanup());

describe("SubscriptionPage", () => {
  const free: Subscription = { status: "", paymentSimulated: true, hiddenHabitCount: 0 };
  const active: Subscription = { status: "ACTIVE", periodEndAt: "2027-01-16T12:00:00Z", cancelAtPeriodEnd: false, paymentSimulated: true, hiddenHabitCount: 0 };
  const limits = { FREE: { activeHabits: 1, dailyLogsPerHabit: 1 }, PREMIUM: { activeHabits: 30, dailyLogsPerHabit: 5 } };

  /** Servidor falso com estado: `state` muda conforme as respostas das ações. */
  function server(initial: { plan: "FREE" | "PREMIUM"; subscription: Subscription; pending?: boolean }, actions: Record<string, () => Response> = {}) {
    const state = { ...initial };
    return {
      state,
      respond(request: RecordedRequest): Response {
        if (request.method === "POST") return actions[request.url]?.() ?? jsonResponse(500);
        if (request.url === "/api/v1/me/subscription") return jsonResponse(200, state.subscription);
        if (request.url === "/api/v1/me/plan") return jsonResponse(200, { plan: state.plan, limits: limits[state.plan], usage: { activeHabits: 0, dailyLogs: 0 } });
        if (request.url === "/api/v1/me/active-habit") return jsonResponse(200, { pending: !!state.pending, candidates: [] });
        return jsonResponse(404);
      },
    };
  }

  beforeEach(() => navigation.reset("/assinatura"));

  it("states the simulated payment before any confirmation and asks for no card data", async () => {
    const api = server({ plan: "FREE", subscription: free });
    renderWithApi(<SubscriptionPage />, api.respond);
    await screen.findByText("Dê o próximo passo");
    await screen.findByText("Você está no plano gratuito.");
    expect(text()).toContain("nenhuma cobrança é feita");
    expect(text()).toContain("Até 30 hábitos ativos");
    expect(text()).not.toMatch(/ilimitad|R\$|lembrete|backup/i);
    expect(document.querySelector("input")).toBeNull();
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("does nothing when the confirmation is dismissed", async () => {
    const api = server({ plan: "FREE", subscription: free });
    const { requests } = renderWithApi(<SubscriptionPage />, api.respond);
    await screen.findByText("Você está no plano gratuito.");
    await click("Assinar Premium");
    const dialog = screen.getByRole("dialog", { name: "Assinar o Premium?" });
    expect(dialog.textContent).toContain("simulado");
    expect(dialog.querySelector("input")).toBeNull();
    await click("Cancelar", dialog);
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(posts(requests)).toEqual([]);
  });

  it("subscribes and updates plan and limits in place", async () => {
    const api = server(
      { plan: "FREE", subscription: { ...free, status: "EXPIRED", hiddenHabitCount: 2, removalAt: "2027-03-10T12:00:00Z" } },
      {
        "/api/v1/me/subscription": () => {
          api.state.plan = "PREMIUM";
          api.state.subscription = active;
          return jsonResponse(200, active);
        },
      },
    );
    const { client } = renderWithApi(<SubscriptionPage />, api.respond);
    const changed = vi.fn();
    client.onAccountChanged(changed);
    await screen.findByText("Você está no plano gratuito.");
    expect(text()).toContain("2 hábitos guardados até 10 de março de 2027.");
    await click("Assinar Premium");
    await click("Confirmar assinatura", screen.getByRole("dialog"));
    await screen.findByText("Você está no plano Premium.");
    expect(text()).toContain("Válida até 16 de janeiro de 2027");
    expect(text()).toContain("voltaram como arquivados");
    expect(screen.getByRole("status").textContent).toBe("Premium ativado. Nenhuma cobrança foi feita.");
    expect(changed).toHaveBeenCalled();
  });

  it("does not show the old confirmation again after leaving the screen and coming back (E1)", async () => {
    const api = server(
      { plan: "FREE", subscription: { ...free, status: "EXPIRED", hiddenHabitCount: 2, removalAt: "2027-03-10T12:00:00Z" } },
      {
        "/api/v1/me/subscription": () => {
          api.state.plan = "PREMIUM";
          api.state.subscription = active;
          return jsonResponse(200, active);
        },
      },
    );
    renderWithApi(
      <Hideable>
        <SubscriptionPage />
      </Hideable>,
      api.respond,
    );
    await screen.findByText("Você está no plano gratuito.");
    await click("Assinar Premium");
    await click("Confirmar assinatura", screen.getByRole("dialog"));
    await screen.findByText("Você está no plano Premium.");

    leaveAndReturn();

    expect(screen.getByRole("status").textContent).toBe("");
    expect(text()).not.toContain("voltaram como arquivados");
    expect(text()).toContain("Você está no plano Premium.");
  });

  it("sends the person back to the app when the choice was pending", async () => {
    const api = server({ plan: "FREE", subscription: { ...free, status: "EXPIRED" }, pending: true }, {
      "/api/v1/me/subscription": () => jsonResponse(200, active),
    });
    renderWithApi(<SubscriptionPage />, api.respond);
    await screen.findByText("Você está no plano gratuito.");
    expect(screen.getByRole("link", { name: /Voltar à escolha do hábito/ }).getAttribute("href")).toBe("/escolher-habito");
    await click("Assinar Premium");
    await click("Confirmar assinatura", screen.getByRole("dialog"));
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
  });

  it("cancels and undoes the cancellation", async () => {
    const canceled = { ...active, status: "CANCELED", cancelAtPeriodEnd: true };
    const api = server({ plan: "PREMIUM", subscription: active }, {
      "/api/v1/me/subscription/cancel": () => {
        api.state.subscription = canceled;
        return jsonResponse(200, canceled);
      },
      "/api/v1/me/subscription/resume": () => {
        api.state.subscription = active;
        return jsonResponse(200, active);
      },
    });
    const { requests } = renderWithApi(<SubscriptionPage />, api.respond);
    await screen.findByText("Você está no plano Premium.");
    await click("Cancelar assinatura");
    await click("Cancelar assinatura", screen.getByRole("dialog"));
    await screen.findByText("Cancelada. O Premium vale até 16 de janeiro de 2027.");

    await click("Desfazer cancelamento");
    await click("Desfazer cancelamento", screen.getByRole("dialog"));
    await screen.findByText("Cancelamento desfeito.");
    expect(posts(requests)).toEqual(["/api/v1/me/subscription/cancel", "/api/v1/me/subscription/resume"]);
  });

  it("reloads and explains a refusal", async () => {
    const api = server({ plan: "PREMIUM", subscription: active }, {
      "/api/v1/me/subscription/cancel": () => {
        api.state.plan = "FREE";
        api.state.subscription = { ...free, status: "EXPIRED" };
        return jsonResponse(409, { code: "SUBSCRIPTION_PERIOD_ENDED" });
      },
    });
    const { client } = renderWithApi(<SubscriptionPage />, api.respond);
    const changed = vi.fn();
    client.onAccountChanged(changed);
    await screen.findByText("Você está no plano Premium.");
    await click("Cancelar assinatura");
    await click("Cancelar assinatura", screen.getByRole("dialog"));
    expect((await screen.findByRole("alert")).textContent).toContain("já terminou");
    await screen.findByText("Você está no plano gratuito.");
    expect(changed).toHaveBeenCalled();
  });

  it("offers a retry when the subscription cannot be loaded", async () => {
    renderWithApi(<SubscriptionPage />, () => jsonResponse(500));
    expect((await screen.findByRole("alert")).textContent).toContain("Não foi possível carregar sua assinatura.");
  });
});

describe("ActiveHabitPage", () => {
  const choice = {
    pending: true,
    removalAt: "2027-03-10T12:00:00Z",
    candidates: [
      { id: "h1", name: "Ler 10 páginas", category: "Leitura", lastLogDate: "2026-12-01" },
      { id: "h2", name: "Caminhar", lastLogDate: undefined },
    ],
  };

  beforeEach(() => navigation.reset("/escolher-habito"));

  it("offers subscribing, the data request and signing out, without a nested main", async () => {
    renderWithApi(<ActiveHabitPage />, () => jsonResponse(200, choice));
    await screen.findByText("Ler 10 páginas");
    expect(text()).toContain("ficarão guardados por 3 meses, até 10 de março de 2027.");
    expect(text()).toContain("Leitura · Último registro em 1 dez. 2026");
    expect(text()).toContain("Sem categoria · Sem registro");
    expect(screen.getByRole("link", { name: "Assinar novamente" }).getAttribute("href")).toBe("/assinatura");
    expect(screen.getByRole("link", { name: "Solicitar meus dados" }).getAttribute("href")).toBe("/mais#meus-dados");
    expect(screen.getByRole("button", { name: "Sair da conta" })).toBeTruthy();
    expect(document.querySelector("main")).toBeNull();
  });

  it("confirms the choice before sending it and then announces the plan change", async () => {
    const { requests, client } = renderWithApi(<ActiveHabitPage />, (request) =>
      request.method === "POST" ? jsonResponse(204) : jsonResponse(200, choice),
    );
    const changed = vi.fn();
    client.onAccountChanged(changed);
    await screen.findByText("Ler 10 páginas");
    const confirm = screen.getByRole("button", { name: "Confirmar escolha" }) as HTMLButtonElement;
    expect(confirm.disabled).toBe(true);

    fireEvent.click(screen.getByRole("radio", { name: /Caminhar/ }));
    await click("Confirmar escolha");
    const dialog = screen.getByRole("dialog", { name: "Manter “Caminhar”?" });
    expect(dialog.textContent).toContain("não poderá ser trocada");
    expect(requests.filter((request) => request.method === "POST")).toEqual([]);

    await click("Manter este hábito", dialog);
    expect(requests.find((request) => request.method === "POST")).toMatchObject({ url: "/api/v1/me/active-habit", body: { habitId: "h2" } });
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
    expect(changed).toHaveBeenCalled();
  });

  it("goes on to the app when the choice was already made", async () => {
    renderWithApi(<ActiveHabitPage />, (request) =>
      request.method === "POST" ? jsonResponse(409, { code: "ACTIVE_HABIT_ALREADY_CHOSEN" }) : jsonResponse(200, choice),
    );
    await screen.findByText("Ler 10 páginas");
    fireEvent.click(screen.getByRole("radio", { name: /Ler 10 páginas/ }));
    await click("Confirmar escolha");
    await click("Manter este hábito", screen.getByRole("dialog"));
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
  });

  it("leaves when there is nothing to choose", async () => {
    renderWithApi(<ActiveHabitPage />, () => jsonResponse(200, { pending: false, candidates: [] }));
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
  });
});

describe("ConfirmDialog focus", () => {
  it("returns the focus to the button that opened it", async () => {
    navigation.reset("/assinatura");
    renderWithApi(<SubscriptionPage />, (request) => {
      if (request.url === "/api/v1/me/plan") return jsonResponse(200, { plan: "FREE", limits: { activeHabits: 1, dailyLogsPerHabit: 1 }, usage: { activeHabits: 0, dailyLogs: 0 } });
      if (request.url === "/api/v1/me/active-habit") return jsonResponse(200, { pending: false, candidates: [] });
      return jsonResponse(200, { status: "", paymentSimulated: true, hiddenHabitCount: 0 });
    });
    const open = await screen.findByRole("button", { name: "Assinar Premium" });
    open.focus();
    await click("Assinar Premium");
    expect(screen.getByRole("dialog").contains(document.activeElement)).toBe(true);
    await act(async () => {
      fireEvent.keyDown(document.activeElement!, { key: "Escape" });
    });
    expect(screen.queryByRole("dialog")).toBeNull();
    // Radix gives the focus back in a timer after closing.
    await waitFor(() => expect(document.activeElement).toBe(open));
  });
});
