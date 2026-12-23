// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Hideable, leaveAndReturn } from "@/client/testing/activity";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { DataExport } from "./DataExport";
import { DeleteAccountDialog } from "./DeleteAccountDialog";
import { MorePage } from "./MorePage";
import { PasswordDialog } from "./PasswordDialog";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

const PROFILE = { id: "u", email: "ana@exemplo.com", displayName: "Ana Souza", timezone: "America/Sao_Paulo" };
const FREE_PLAN = { plan: "FREE", limits: { activeHabits: 1, dailyLogsPerHabit: 1 }, usage: { activeHabits: 1, dailyLogs: 0 } };
const EXPIRED = { status: "EXPIRED", paymentSimulated: true, hiddenHabitCount: 2, removalAt: "2027-03-10T12:00:00Z" };
const EXPORT_ID = "0b8f8c1e-6a52-4a3f-9d2b-3c1f0e7a9b10";

const text = () => document.body.textContent!.replace(/\s+/g, " ");
const click = async (name: string | RegExp, container: HTMLElement = document.body) => {
  await act(async () => {
    fireEvent.click(within(container).getByRole("button", { name }));
  });
};
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const sent = (requests: RecordedRequest[], method: string, url: string) =>
  requests.filter((request) => request.method === method && request.url === url);

/** Respostas das consultas de Mais; `extra` responde os demais pedidos. */
function moreApi(options: { pending?: boolean } = {}, extra?: (request: RecordedRequest) => Response | undefined) {
  return (request: RecordedRequest) => {
    const answer = extra?.(request);
    if (answer) return answer;
    switch (request.url) {
      case "/api/v1/me":
        return jsonResponse(200, PROFILE);
      case "/api/v1/me/plan":
        return jsonResponse(200, FREE_PLAN);
      case "/api/v1/me/subscription":
        return jsonResponse(200, EXPIRED);
      case "/api/v1/me/active-habit":
        return jsonResponse(200, { pending: !!options.pending, candidates: [] });
      default:
        return jsonResponse(204);
    }
  };
}

beforeEach(() => navigation.reset("/mais"));
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("MorePage", () => {
  it("shows the profile, the plan usage and the stored habits", async () => {
    renderWithApi(<MorePage />, moreApi());
    await screen.findByText("ana@exemplo.com");
    expect(text()).toContain("1 de 1 hábito em uso");
    expect(text()).toContain("2 hábitos guardados até 10 de março de 2027.");
    expect(screen.getByRole("link", { name: "Conhecer o Premium" }).getAttribute("href")).toBe("/assinatura");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("saves the profile from a validated form and announces the change", async () => {
    const { requests, client } = renderWithApi(
      <MorePage />,
      moreApi({}, (request) => (request.method === "PUT" ? jsonResponse(200, { ...PROFILE, displayName: "Ana" }) : undefined)),
    );
    const changed = vi.fn();
    client.onAccountChanged(changed);
    await screen.findByText("ana@exemplo.com");
    await click("Editar perfil");
    type("Nome de exibição", "   ");
    await click("Salvar perfil");
    expect(sent(requests, "PUT", "/api/v1/me")).toEqual([]);
    expect(screen.getByText("Informe um nome.")).toBeTruthy();

    type("Nome de exibição", " Ana ");
    await click("Salvar perfil");
    expect(sent(requests, "PUT", "/api/v1/me")[0].body).toEqual({ displayName: "Ana", timezone: "America/Sao_Paulo" });
    await screen.findByText("Perfil atualizado.");
    expect(changed).toHaveBeenCalled();
  });

  it("does not show the old confirmation again after leaving the screen and coming back (E1)", async () => {
    renderWithApi(
      <Hideable>
        <MorePage />
      </Hideable>,
      moreApi({}, (request) => (request.method === "PUT" ? jsonResponse(200, PROFILE) : undefined)),
    );
    await screen.findByText("ana@exemplo.com");
    await click("Editar perfil");
    await click("Salvar perfil");
    await screen.findByText("Perfil atualizado.");

    leaveAndReturn();

    expect(screen.queryByText("Perfil atualizado.")).toBeNull();
    expect(screen.getByText("ana@exemplo.com")).toBeTruthy();
  });

  it("explains an invalid time zone", async () => {
    renderWithApi(
      <MorePage />,
      moreApi({}, (request) => (request.method === "PUT" ? jsonResponse(400, { code: "INVALID_TIMEZONE" }) : undefined)),
    );
    await screen.findByText("ana@exemplo.com");
    await click("Editar perfil");
    type("Fuso horário", "Lua/Base");
    await click("Salvar perfil");
    expect((await screen.findByRole("alert")).textContent).toContain("Fuso horário inválido");
  });

  it("keeps the keyboard focus when the profile form opens and closes", async () => {
    renderWithApi(<MorePage />, moreApi());
    await screen.findByText("ana@exemplo.com");
    await click("Editar perfil");
    expect(document.activeElement).toBe(screen.getByLabelText("Nome de exibição"));
    await click("Cancelar");
    expect(document.activeElement).toBe(screen.getByRole("button", { name: "Editar perfil" }));
  });

  it("points back to the pending choice without asking for habits", async () => {
    const { requests } = renderWithApi(<MorePage />, moreApi({ pending: true }));
    await screen.findByText("Escolha de hábito pendente");
    expect(screen.getByRole("link", { name: "Escolher hábito" }).getAttribute("href")).toBe("/escolher-habito");
    expect(requests.some((request) => request.url.startsWith("/api/v1/habits"))).toBe(false);
  });

  it("keeps what it has and offers a retry when part of the account fails to load", async () => {
    renderWithApi(<MorePage />, moreApi({}, (request) => (request.url === "/api/v1/me/plan" ? jsonResponse(500) : undefined)));
    expect((await screen.findByRole("alert")).textContent).toContain("Não foi possível carregar todas as informações da conta.");
    expect(text()).toContain("Plano indisponível.");
    expect(screen.getByText("ana@exemplo.com")).toBeTruthy();
  });

  it("ends the session after the account is deleted", async () => {
    const { session, requests } = renderWithApi(<MorePage />, moreApi());
    session.signIn("token");
    await screen.findByText("ana@exemplo.com");
    await click("Excluir conta");
    const dialog = screen.getByRole("dialog", { name: "Excluir conta" });
    type("Confirme sua senha", "SenhaCorreta123");
    await click("Excluir conta", dialog);
    expect(sent(requests, "DELETE", "/api/v1/me")[0].body).toEqual({ password: "SenhaCorreta123" });
    await waitFor(() => expect(session.getSnapshot()).toMatchObject({ status: "signed-out", reason: "logout" }));
  });

  it("signs out without a return address, even when the API fails", async () => {
    const { session } = renderWithApi(
      <MorePage />,
      moreApi({}, (request) => (request.url.endsWith("/auth/logout") ? jsonResponse(500) : undefined)),
    );
    session.signIn("token");
    await screen.findByText("ana@exemplo.com");
    await click("Sair da conta");
    expect(session.getSnapshot()).toMatchObject({ status: "signed-out", reason: "logout" });
  });

  it("focuses the data section when opened from the habit choice", async () => {
    navigation.reset("/mais");
    window.history.replaceState(null, "", "/mais#meus-dados");
    renderWithApi(<MorePage />, moreApi());
    expect(document.activeElement).toBe(screen.getByRole("heading", { name: "Meus dados" }));
  });
});

describe("PasswordDialog", () => {
  function renderDialog(respond: (request: RecordedRequest) => Response = () => jsonResponse(204)) {
    const onDone = vi.fn();
    const result = renderWithApi(<PasswordDialog open onClose={vi.fn()} onDone={onDone} />, respond);
    return { ...result, onDone };
  }

  it("hides what is typed", () => {
    renderDialog();
    for (const label of ["Senha atual", "Nova senha", "Repita a nova senha"]) {
      expect((screen.getByLabelText(label) as HTMLInputElement).type).toBe("password");
    }
  });

  it("shows the current password on its own and the new password together with its repetition", () => {
    renderDialog();
    fireEvent.click(screen.getByRole("button", { name: "Mostrar senha" }));
    expect((screen.getByLabelText("Senha atual") as HTMLInputElement).type).toBe("text");
    expect((screen.getByLabelText("Nova senha") as HTMLInputElement).type).toBe("password");

    fireEvent.click(screen.getAllByRole("button", { name: "Mostrar senhas" })[1]);
    expect((screen.getByLabelText("Nova senha") as HTMLInputElement).type).toBe("text");
    expect((screen.getByLabelText("Repita a nova senha") as HTMLInputElement).type).toBe("text");
  });

  it("does not send a short or unconfirmed password", async () => {
    const { requests } = renderDialog();
    type("Senha atual", "SenhaAtual123");
    type("Nova senha", "curta");
    type("Repita a nova senha", "outra");
    await click("Alterar senha");
    expect(requests).toEqual([]);
    expect(screen.getByText("Use de 12 a 72 caracteres (letras acentuadas e símbolos contam como mais de um).")).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toBe("As senhas não são iguais.");
  });

  it("does not send a new password over 72 UTF-8 bytes, which the API refuses", async () => {
    const { requests } = renderDialog();
    const accented = "é".repeat(37);
    type("Senha atual", "SenhaAtual123");
    type("Nova senha", accented);
    type("Repita a nova senha", accented);
    await click("Alterar senha");
    expect(requests).toEqual([]);
    expect(screen.getByText("Use de 12 a 72 caracteres (letras acentuadas e símbolos contam como mais de um).")).toBeTruthy();
  });

  it("keeps the dialog open when the current password is wrong", async () => {
    const { onDone } = renderDialog(() => jsonResponse(401, { code: "INVALID_CREDENTIALS" }));
    type("Senha atual", "SenhaErrada123");
    type("Nova senha", "NovaSenhaBoa123");
    type("Repita a nova senha", "NovaSenhaBoa123");
    await click("Alterar senha");
    expect((await screen.findByRole("alert")).textContent).toBe("A senha atual não confere.");
    expect(onDone).not.toHaveBeenCalled();
    expect(screen.getByRole("dialog")).toBeTruthy();
  });

  it("finishes after the password changes", async () => {
    const { onDone, requests } = renderDialog();
    type("Senha atual", "SenhaAtual123");
    type("Nova senha", "NovaSenhaBoa123");
    type("Repita a nova senha", "NovaSenhaBoa123");
    await click("Alterar senha");
    expect(requests[0]).toMatchObject({ method: "PUT", url: "/api/v1/me/password", body: { currentPassword: "SenhaAtual123", newPassword: "NovaSenhaBoa123" } });
    expect(onDone).toHaveBeenCalled();
  });
});

describe("DeleteAccountDialog", () => {
  it("requires the password, in a password field", async () => {
    const { requests } = renderWithApi(<DeleteAccountDialog open onClose={vi.fn()} onDone={vi.fn()} />);
    expect((screen.getByLabelText("Confirme sua senha") as HTMLInputElement).type).toBe("password");
    await click("Excluir conta");
    expect(screen.getByText("Informe sua senha.")).toBeTruthy();
    expect(requests).toEqual([]);
  });

  it("explains a wrong password", async () => {
    const onDone = vi.fn();
    renderWithApi(<DeleteAccountDialog open onClose={vi.fn()} onDone={onDone} />, () => jsonResponse(401, { code: "INVALID_CREDENTIALS" }));
    type("Confirme sua senha", "errada");
    await click("Excluir conta");
    expect((await screen.findByRole("alert")).textContent).toBe("A senha não confere.");
    expect(onDone).not.toHaveBeenCalled();
  });
});

describe("DataExport", () => {
  it("does not show the old confirmation again after leaving the screen and coming back (E1)", async () => {
    renderWithApi(
      <Hideable>
        <DataExport />
      </Hideable>,
      (request) => (request.method === "POST" ? jsonResponse(202, { id: EXPORT_ID, status: "PENDING" }) : jsonResponse(200, { id: EXPORT_ID, status: "PENDING" })),
    );
    await click("Solicitar meus dados");
    expect(screen.getByRole("status").textContent).toContain("Pedido recebido.");

    leaveAndReturn();

    // Ao voltar com o pedido em preparação, a tela consulta o andamento e troca a confirmação antiga.
    await waitFor(() => expect(screen.getByRole("status").textContent).toBe("O arquivo ainda está sendo preparado."));
    expect(text()).toContain("Arquivo em preparação.");
  });

  it("asks, follows and downloads the file with a fixed name", async () => {
    const clicked: Array<{ download: string; href: string }> = [];
    const anchorClick = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
      clicked.push({ download: this.download, href: this.href });
    });
    URL.createObjectURL = vi.fn(() => "blob:x");
    URL.revokeObjectURL = vi.fn();
    let ready = false;
    const { requests } = renderWithApi(<DataExport />, (request) => {
      if (request.method === "POST") return jsonResponse(202, { id: EXPORT_ID, status: "PENDING" });
      if (request.url.endsWith("/download")) return new Response(new Blob(["zip"]), { headers: { "content-type": "application/zip" } });
      return jsonResponse(200, ready ? { id: EXPORT_ID, status: "READY", expiresAt: "2026-12-24T12:00:00Z" } : { id: EXPORT_ID, status: "PENDING" });
    });

    await click("Solicitar meus dados");
    expect(text()).toContain("Arquivo em preparação.");
    expect(screen.getByRole("status").textContent).toContain("Pedido recebido.");

    await click("Consultar andamento");
    expect(screen.getByRole("status").textContent).toBe("O arquivo ainda está sendo preparado.");

    ready = true;
    await click("Consultar andamento");
    expect(text()).toContain("Disponível até 24 de dezembro de 2026.");

    await click("Baixar arquivo");
    await waitFor(() => expect(anchorClick).toHaveBeenCalled());
    expect(clicked).toEqual([{ download: "meus-dados-pequenos-passos.zip", href: "blob:x" }]);
    expect(screen.queryByRole("alert")).toBeNull();
    expect(requests.map((request) => request.url)).toEqual([
      "/api/v1/me/data-requests",
      `/api/v1/me/data-requests/${EXPORT_ID}`,
      `/api/v1/me/data-requests/${EXPORT_ID}`,
      `/api/v1/me/data-requests/${EXPORT_ID}/download`,
    ]);
  });

  it("explains the 24 hour limit", async () => {
    renderWithApi(<DataExport />, () => jsonResponse(429, { code: "DATA_EXPORT_RATE_LIMITED" }));
    await click("Solicitar meus dados");
    expect((await screen.findByRole("alert")).textContent).toContain("últimas 24 horas");
  });

  it("forgets a request that no longer exists", async () => {
    renderWithApi(<DataExport />, (request) =>
      request.method === "POST" ? jsonResponse(202, { id: EXPORT_ID, status: "PENDING" }) : jsonResponse(410, { code: "DATA_EXPORT_EXPIRED" }),
    );
    await click("Solicitar meus dados");
    await click("Consultar andamento");
    expect((await screen.findByRole("alert")).textContent).toContain("não está mais disponível");
    expect(screen.getByRole("button", { name: "Solicitar meus dados" })).toBeTruthy();
  });
});
