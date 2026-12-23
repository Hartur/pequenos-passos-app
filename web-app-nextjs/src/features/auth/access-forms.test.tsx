// @vitest-environment jsdom
import { act, cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Hideable, leaveAndReturn } from "@/client/testing/activity";
import { jsonResponse, renderWithApi, type RecordedRequest } from "@/client/testing/fake-api";
import { navigation } from "@/client/testing/navigation-mock";
import { TERMS_VERSION } from "@/features/legal/terms-version";
import { setHandoffEmail } from "./email-handoff";
import { EmailConfirmationForm } from "./EmailConfirmationForm";
import { LoginForm } from "./LoginForm";
import { PasswordResetForm } from "./PasswordResetForm";
import { PasswordResetRequestForm } from "./PasswordResetRequestForm";
import { RegisterForm } from "./RegisterForm";

vi.mock("next/navigation", async () => (await import("@/client/testing/navigation-mock")).navigationModule);
vi.mock("next/link", async () => (await import("@/client/testing/navigation-mock")).linkModule);

/** Sem sessão: o refresh do cookie falha; os demais pedidos seguem `respond`. */
function withoutSession(respond: (request: RecordedRequest) => Response | Promise<Response> = () => jsonResponse(204)) {
  return (request: RecordedRequest) => (request.url.endsWith("/auth/refresh") ? jsonResponse(401, { code: "UNAUTHORIZED" }) : respond(request));
}

const apiCalls = (requests: RecordedRequest[]) => requests.filter((request) => !request.url.endsWith("/auth/refresh"));
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const submit = async (name: string | RegExp) => {
  await act(async () => {
    fireEvent.click(screen.getByRole("button", { name }));
  });
};

beforeEach(() => {
  setHandoffEmail("");
});

afterEach(() => {
  cleanup();
});

describe("LoginForm", () => {
  beforeEach(() => navigation.reset("/entrar"));

  it("shows no field errors before the first submission", () => {
    renderWithApi(<LoginForm />, withoutSession());
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.getByLabelText("E-mail").getAttribute("aria-invalid")).toBe("false");
  });

  it("shows and hides the password", () => {
    renderWithApi(<LoginForm />, withoutSession());
    const input = screen.getByLabelText("Senha") as HTMLInputElement;
    expect(input.type).toBe("password");
    fireEvent.click(screen.getByRole("button", { name: "Mostrar senha" }));
    expect(input.type).toBe("text");
    expect(screen.getByRole("button", { name: "Ocultar senha" }).getAttribute("aria-controls")).toBe("password");
  });

  it("explains the invalid fields on submission, without calling the API", async () => {
    const { requests } = renderWithApi(<LoginForm />, withoutSession());
    await submit("Entrar");
    expect(screen.getByLabelText("E-mail").getAttribute("aria-describedby")).toBe("email-error");
    expect(screen.getByText("Informe um e-mail válido.").getAttribute("role")).toBe("alert");
    expect(screen.getByText("Informe sua senha.").id).toBe("password-error");
    expect(apiCalls(requests)).toEqual([]);
  });

  it("signs in and goes to the validated return URL", async () => {
    navigation.reset("/entrar", "?returnUrl=%2Fhabitos%2F123");
    const { requests, session } = renderWithApi(
      <LoginForm />,
      withoutSession(() => jsonResponse(200, { accessToken: "token", accessTokenExpiresAt: "2026-12-22T00:15:00Z", refreshToken: null })),
    );
    type("E-mail", "pessoa@example.com");
    type("Senha", "SufficientPass123");
    await submit("Entrar");
    expect(apiCalls(requests)[0]).toMatchObject({
      url: "/api/v1/auth/login",
      body: { email: "pessoa@example.com", password: "SufficientPass123", clientType: "WEB" },
    });
    expect(session.getSnapshot().accessToken).toBe("token");
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/habitos/123"));
  });

  it("ignores an external return URL", async () => {
    navigation.reset("/entrar", "?returnUrl=%2F%2Fevil.example");
    renderWithApi(<LoginForm />, withoutSession(() => jsonResponse(200, { accessToken: "token" })));
    type("E-mail", "pessoa@example.com");
    type("Senha", "SufficientPass123");
    await submit("Entrar");
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
    expect(navigation.replace).not.toHaveBeenCalledWith(expect.stringContaining("evil"));
  });

  it("offers the e-mail confirmation when the account is not confirmed", async () => {
    renderWithApi(<LoginForm />, withoutSession(() => jsonResponse(403, { code: "EMAIL_NOT_CONFIRMED", detail: "Confirme seu e-mail antes de entrar." })));
    type("E-mail", "pessoa@example.com");
    type("Senha", "SufficientPass123");
    await submit("Entrar");
    expect(screen.getByText("Confirme seu e-mail antes de entrar.").getAttribute("role")).toBe("alert");
    expect(screen.getByRole("link", { name: "Confirmar e-mail com o código" }).getAttribute("href")).toBe("/confirmar-email");
  });

  it("does not offer the e-mail confirmation for other refusals", async () => {
    renderWithApi(<LoginForm />, withoutSession(() => jsonResponse(401, { code: "INVALID_CREDENTIALS", detail: "E-mail ou senha incorretos." })));
    type("E-mail", "pessoa@example.com");
    type("Senha", "WrongPass12345");
    await submit("Entrar");
    expect(screen.getByText("E-mail ou senha incorretos.")).toBeTruthy();
    expect(screen.queryByRole("link", { name: "Confirmar e-mail com o código" })).toBeNull();
  });

  it("redirects a person who is already signed in", async () => {
    renderWithApi(<LoginForm />, (request) =>
      request.url.endsWith("/auth/refresh") ? jsonResponse(200, { accessToken: "restored" }) : jsonResponse(204),
    );
    await waitFor(() => expect(navigation.replace).toHaveBeenCalledWith("/hoje"));
  });
});

describe("RegisterForm", () => {
  beforeEach(() => navigation.reset("/cadastro"));

  it("explains the invalid fields on submission, without calling the API", async () => {
    const { requests } = renderWithApi(<RegisterForm />, withoutSession());
    expect(screen.queryByRole("alert")).toBeNull();
    await submit("Criar conta");
    expect(screen.getAllByRole("alert")).toHaveLength(4);
    const terms = screen.getByRole("checkbox");
    expect(terms.getAttribute("aria-invalid")).toBe("true");
    expect(terms.getAttribute("aria-describedby")).toBe("acceptTerms-error");
    expect(apiCalls(requests)).toEqual([]);
  });

  it("does not create the account until the terms are accepted, then sends the terms version", async () => {
    const { requests } = renderWithApi(<RegisterForm />, withoutSession());
    type("Como podemos chamar você?", "Pessoa");
    type("E-mail", "pessoa@example.com");
    type("Senha (mínimo de 12 caracteres)", "SufficientPass123");
    await submit("Criar conta");
    expect(screen.getAllByRole("alert")).toHaveLength(1);
    expect(screen.getByRole("alert").textContent).toContain("aceite os Termos de Uso");
    expect(apiCalls(requests)).toEqual([]);

    fireEvent.click(screen.getByRole("checkbox"));
    await submit("Criar conta");
    const [request] = apiCalls(requests);
    expect(request.url).toBe("/api/v1/auth/register");
    expect(request.body).toMatchObject({
      displayName: "Pessoa",
      email: "pessoa@example.com",
      password: "SufficientPass123",
      acceptedTermsVersion: TERMS_VERSION,
      clientType: "WEB",
    });
    expect(request.body).not.toHaveProperty("acceptTerms");
    expect(typeof (request.body as { timezone: unknown }).timezone).toBe("string");
    const status = screen.getByRole("status");
    expect(status.textContent).toContain("código de 5 números");
    expect(status.textContent).toContain("Confirme seu e-mail antes de entrar.");
    expect(screen.getByRole("link", { name: "Confirmar e-mail" }).getAttribute("href")).toBe("/confirmar-email");
  });

  it("uses the same terms version as the Angular app", () => {
    expect(TERMS_VERSION).toBe("2026-12-21");
  });

  it("links to the terms in a new tab, so the filled form is kept", () => {
    renderWithApi(<RegisterForm />, withoutSession());
    const link = screen.getByRole("link", { name: /Termos de Uso e a Política de Privacidade/ });
    expect(link.getAttribute("href")).toBe("/termos");
    expect(link.getAttribute("target")).toBe("_blank");
    expect(link.getAttribute("rel")).toContain("noopener");
  });
});

describe("EmailConfirmationForm", () => {
  it("prefills the e-mail and code from the link", () => {
    navigation.reset("/confirmar-email", "?email=pessoa%2Bteste%40example.com&code=01234");
    renderWithApi(<EmailConfirmationForm />);
    expect((screen.getByLabelText("E-mail") as HTMLInputElement).value).toBe("pessoa+teste@example.com");
    const code = screen.getByLabelText("Código de confirmação") as HTMLInputElement;
    expect(code.value).toBe("01234");
    expect(code.getAttribute("inputmode")).toBe("numeric");
    expect(code.getAttribute("autocomplete")).toBe("one-time-code");
    expect(code.getAttribute("maxlength")).toBe("5");
  });

  it("prefills the e-mail handed over by the previous screen", () => {
    navigation.reset("/confirmar-email");
    setHandoffEmail("pessoa@example.com");
    renderWithApi(<EmailConfirmationForm />);
    expect((screen.getByLabelText("E-mail") as HTMLInputElement).value).toBe("pessoa@example.com");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("explains an invalid code without calling the API", async () => {
    navigation.reset("/confirmar-email", "?email=pessoa%40example.com&code=12");
    const { requests } = renderWithApi(<EmailConfirmationForm />);
    await submit("Confirmar e-mail");
    expect(screen.getByText("O código tem 5 números.").id).toBe("code-error");
    expect(screen.getByLabelText("Código de confirmação").getAttribute("aria-describedby")).toBe("code-error");
    expect(requests).toEqual([]);
  });

  it("sends the e-mail and code and shows the success", async () => {
    navigation.reset("/confirmar-email", "?email=pessoa%40example.com&code=01234");
    const { requests } = renderWithApi(<EmailConfirmationForm />);
    await submit("Confirmar e-mail");
    expect(requests[0]).toMatchObject({ method: "POST", url: "/api/v1/auth/email-confirmations/confirm", body: { email: "pessoa@example.com", code: "01234" } });
    expect(screen.getByRole("status").textContent).toContain("E-mail confirmado");
    expect(screen.getByRole("link", { name: "Ir para entrar" }).getAttribute("href")).toBe("/entrar");
  });

  it("shows the detail returned by the API when the code is rejected", async () => {
    navigation.reset("/confirmar-email", "?email=pessoa%40example.com&code=99999");
    renderWithApi(<EmailConfirmationForm />, () => jsonResponse(400, { code: "INVALID_EMAIL_CONFIRMATION_CODE", detail: "Código inválido ou expirado." }));
    await submit("Confirmar e-mail");
    expect(screen.getByRole("alert").textContent).toBe("Código inválido ou expirado.");
  });

  it("resends the code with a neutral message, and asks for a valid e-mail first", async () => {
    navigation.reset("/confirmar-email");
    const { requests } = renderWithApi(<EmailConfirmationForm />);
    await submit("Reenviar código");
    expect(screen.getByText("Informe um e-mail válido.")).toBeTruthy();
    expect(screen.queryByText("O código tem 5 números.")).toBeNull();
    expect(requests).toEqual([]);

    type("E-mail", "pessoa@example.com");
    await submit("Reenviar código");
    expect(requests[0]).toMatchObject({ url: "/api/v1/auth/email-confirmations", body: { email: "pessoa@example.com" } });
    expect(screen.getByRole("status").textContent).toContain("Se houver uma conta pendente para este e-mail, um novo código chegará em instantes.");
  });
});

describe("PasswordResetRequestForm", () => {
  beforeEach(() => navigation.reset("/recuperar-senha"));

  it("requests a reset, shows a neutral confirmation and offers to resend", async () => {
    const { requests } = renderWithApi(<PasswordResetRequestForm />, withoutSession());
    type("E-mail", "pessoa@example.com");
    await submit("Enviar código");
    expect(apiCalls(requests)[0]).toMatchObject({ url: "/api/v1/auth/password-resets", body: { email: "pessoa@example.com" } });
    expect(screen.getByRole("status").textContent).toContain("código de 5 números");
    expect(screen.getByRole("link", { name: "Já tenho o código" }).getAttribute("href")).toBe("/redefinir-senha");

    await submit("Reenviar e-mail");
    expect(apiCalls(requests)).toHaveLength(2);
    expect(screen.getAllByRole("status")[1].textContent).toContain("começa em 30 segundos");
  });

  it("shows the e-mail error when leaving the field", () => {
    renderWithApi(<PasswordResetRequestForm />, withoutSession());
    fireEvent.blur(screen.getByLabelText("E-mail"));
    expect(screen.getByRole("alert").textContent).toBe("Informe um e-mail válido.");
  });
});

describe("PasswordResetForm", () => {
  beforeEach(() => navigation.reset("/redefinir-senha", "?email=pessoa%40example.com&code=01234"));

  function fillPasswords(password = "SufficientPass123", confirmation = password) {
    type("Nova senha (mínimo de 12 caracteres)", password);
    type("Confirme a nova senha", confirmation);
  }

  it("does not submit a code without five digits", async () => {
    navigation.reset("/redefinir-senha", "?email=pessoa%40example.com&code=0123");
    const { requests } = renderWithApi(<PasswordResetForm />);
    fillPasswords();
    await submit("Redefinir senha");
    expect(screen.getByText("O código tem 5 números.")).toBeTruthy();
    expect(requests).toEqual([]);
  });

  it("explains mismatched passwords", async () => {
    const { requests } = renderWithApi(<PasswordResetForm />);
    fillPasswords("SufficientPass123", "OtherPassword123");
    await submit("Redefinir senha");
    expect(screen.getByText("As senhas não coincidem.").id).toBe("confirmation-error");
    expect(requests).toEqual([]);
  });

  it("shows and hides the new password and its confirmation together", () => {
    renderWithApi(<PasswordResetForm />);
    const types = () => [
      (screen.getByLabelText("Nova senha (mínimo de 12 caracteres)") as HTMLInputElement).type,
      (screen.getByLabelText("Confirme a nova senha") as HTMLInputElement).type,
    ];
    expect(types()).toEqual(["password", "password"]);
    const toggles = screen.getAllByRole("button", { name: "Mostrar senhas" });
    expect(toggles).toHaveLength(2);
    fireEvent.click(toggles[1]);
    expect(types()).toEqual(["text", "text"]);
    expect(screen.getAllByRole("button", { name: "Ocultar senhas" })).toHaveLength(2);
  });

  it("submits the e-mail, code and new password", async () => {
    const { requests } = renderWithApi(<PasswordResetForm />);
    fillPasswords();
    await submit("Redefinir senha");
    expect(requests[0]).toMatchObject({
      url: "/api/v1/auth/password-resets/confirm",
      body: { email: "pessoa@example.com", code: "01234", newPassword: "SufficientPass123" },
    });
    expect(screen.getByRole("status").textContent).toContain("Senha redefinida");
  });

  it("offers a new code when the code is rejected", async () => {
    renderWithApi(<PasswordResetForm />, () => jsonResponse(400));
    fillPasswords();
    await submit("Redefinir senha");
    expect(screen.getByRole("alert").textContent).toContain("Solicite uma nova recuperação");
    expect(screen.getByRole("link", { name: "Solicitar novo código" }).getAttribute("href")).toBe("/recuperar-senha");
  });
});

/**
 * Com o `cacheComponents`, o App Router oculta as rotas visitadas num `<Activity>` em vez de desmontá-las:
 * ao voltar, a tela reaparece com o estado de antes. Nas telas de acesso, isso não pode deixar o botão
 * preso em "enviando", a senha nos campos nem o resultado de um envio anterior (B9).
 */
describe("access screens when the route is hidden and shown again", () => {
  const pending = () => new Promise<Response>(() => {});
  const value = (label: string) => (screen.getByLabelText(label) as HTMLInputElement).value;

  it("Entrar does not stay stuck in 'Entrando…' nor keep the password, but keeps the e-mail", async () => {
    navigation.reset("/entrar");
    renderWithApi(
      <Hideable>
        <LoginForm />
      </Hideable>,
      withoutSession(pending),
    );
    type("E-mail", "pessoa@example.com");
    type("Senha", "SufficientPass123");
    await submit("Entrar");
    expect((screen.getByRole("button", { name: "Entrando…" }) as HTMLButtonElement).disabled).toBe(true);

    leaveAndReturn();

    expect((screen.getByRole("button", { name: "Entrar" }) as HTMLButtonElement).disabled).toBe(false);
    expect(value("Senha")).toBe("");
    expect(value("E-mail")).toBe("pessoa@example.com");
  });

  it("Cadastro forgets the password and the previous submission", async () => {
    navigation.reset("/cadastro");
    renderWithApi(
      <Hideable>
        <RegisterForm />
      </Hideable>,
      withoutSession(),
    );
    type("Como podemos chamar você?", "Pessoa");
    type("E-mail", "pessoa@example.com");
    type("Senha (mínimo de 12 caracteres)", "SufficientPass123");
    fireEvent.click(screen.getByRole("checkbox"));
    await submit("Criar conta");
    expect(screen.getByRole("link", { name: "Confirmar e-mail" })).toBeTruthy();

    leaveAndReturn();

    expect(screen.queryByRole("link", { name: "Confirmar e-mail" })).toBeNull();
    expect((screen.getByRole("button", { name: "Criar conta" }) as HTMLButtonElement).disabled).toBe(false);
    expect(value("Senha (mínimo de 12 caracteres)")).toBe("");
    expect(value("E-mail")).toBe("pessoa@example.com");
  });

  it("Recuperar senha offers the form again instead of the previous confirmation", async () => {
    navigation.reset("/recuperar-senha");
    renderWithApi(
      <Hideable>
        <PasswordResetRequestForm />
      </Hideable>,
      withoutSession(),
    );
    type("E-mail", "pessoa@example.com");
    await submit("Enviar código");
    expect(screen.getByRole("link", { name: "Já tenho o código" })).toBeTruthy();

    leaveAndReturn();

    expect((screen.getByRole("button", { name: "Enviar código" }) as HTMLButtonElement).disabled).toBe(false);
    expect(value("E-mail")).toBe("pessoa@example.com");
  });

  it("Confirmar e-mail does not stay stuck while confirming", async () => {
    navigation.reset("/confirmar-email", "?email=pessoa%40example.com&code=01234");
    renderWithApi(
      <Hideable>
        <EmailConfirmationForm />
      </Hideable>,
      pending,
    );
    await submit("Confirmar e-mail");
    expect(screen.queryByRole("button", { name: "Confirmar e-mail" })).toBeNull();

    leaveAndReturn();

    expect((screen.getByRole("button", { name: "Confirmar e-mail" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("Redefinir senha forgets the new password and the previous result", async () => {
    navigation.reset("/redefinir-senha", "?email=pessoa%40example.com&code=01234");
    renderWithApi(
      <Hideable>
        <PasswordResetForm />
      </Hideable>,
    );
    type("Nova senha (mínimo de 12 caracteres)", "SufficientPass123");
    type("Confirme a nova senha", "SufficientPass123");
    await submit("Redefinir senha");
    expect(screen.queryByRole("button", { name: "Redefinir senha" })).toBeNull();

    leaveAndReturn();

    expect((screen.getByRole("button", { name: "Redefinir senha" }) as HTMLButtonElement).disabled).toBe(false);
    expect(value("Nova senha (mínimo de 12 caracteres)")).toBe("");
    expect(value("Confirme a nova senha")).toBe("");
  });
});
