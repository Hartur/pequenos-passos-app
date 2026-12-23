import bcrypt from "bcryptjs";
import { describe, expect, it, vi } from "vitest";
import * as catchAll from "@/app/api/v1/[...path]/route";
import * as login from "@/app/api/v1/auth/login/route";
import * as logout from "@/app/api/v1/auth/logout/route";
import * as refresh from "@/app/api/v1/auth/refresh/route";
import * as register from "@/app/api/v1/auth/register/route";
import * as confirm from "@/app/api/v1/auth/email-confirmations/confirm/route";
import * as me from "@/app/api/v1/me/route";
import * as mePassword from "@/app/api/v1/me/password/route";
import {
  PASSWORD,
  WEB_BASE_URL,
  accountId,
  call,
  codeFrom,
  cookieValue,
  insertConfirmedAccount,
  lastMailTo,
  setupApiTestDatabase,
} from "../support/api";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const TERMS = "2026-12-21";

function registerBody(email: string, extra: Record<string, unknown> = {}) {
  return { email, password: PASSWORD, displayName: "Pessoa", timezone: "UTC", clientType: "WEB", acceptedTermsVersion: TERMS, ...extra };
}

async function loginAs(email: string, password = PASSWORD, clientType = "ANDROID") {
  return call(login.POST, "POST", "/api/v1/auth/login", { body: { email, password, clientType } });
}

async function androidSession(email: string) {
  const response = await loginAs(email);
  expect(response.status).toBe(200);
  return (await response.json()) as { accessToken: string; accessTokenExpiresAt: string; refreshToken: string };
}

async function activeSessions(id: string): Promise<number> {
  const [row] = await harness.database.client<{ count: string }[]>`
    SELECT count(*) AS count FROM app.refresh_token WHERE account_id = ${id} AND revoked_at IS NULL`;
  return Number(row.count);
}

describe("registration and e-mail confirmation", () => {
  it("requires a single-use confirmation before login and records the accepted terms", async () => {
    const created = await call(register.POST, "POST", "/api/v1/auth/register", { body: registerBody("confirmation@example.com") });
    expect(created.status).toBe(201);
    expect(await created.text()).toBe("");

    const notConfirmed = await loginAs("confirmation@example.com", PASSWORD, "WEB");
    expect(notConfirmed.status).toBe(403);
    expect(await notConfirmed.json()).toMatchObject({ code: "EMAIL_NOT_CONFIRMED", detail: "Confirme seu e-mail antes de entrar." });

    const mail = await lastMailTo("confirmation@example.com");
    expect(mail?.subject).toBe("Confirme seu e-mail");
    const code = codeFrom(mail!.text, "confirmação");
    expect(mail!.text).toContain(`${WEB_BASE_URL}/confirmar-email?email=confirmation%40example.com&code=${code}`);

    const confirmed = await call(confirm.POST, "POST", "/api/v1/auth/email-confirmations/confirm", {
      body: { email: "Confirmation@Example.com", code },
    });
    expect(confirmed.status).toBe(204);
    expect((await loginAs("confirmation@example.com")).status).toBe(200);

    const reused = await call(confirm.POST, "POST", "/api/v1/auth/email-confirmations/confirm", {
      body: { email: "confirmation@example.com", code },
    });
    expect(await reused.json()).toMatchObject({ status: 400, code: "INVALID_EMAIL_CONFIRMATION_CODE" });

    const [account] = await harness.database.client<{ terms_version: string; terms_accepted_at: Date; password_hash: string }[]>`
      SELECT terms_version, terms_accepted_at, password_hash FROM app.user_account WHERE email = 'confirmation@example.com'`;
    expect(account.terms_version).toBe(TERMS);
    expect(account.terms_accepted_at).not.toBeNull();
    expect(account.password_hash).toMatch(/^\$2a\$12\$/);
  });

  it("rejects registration without the current terms and creates no account", async () => {
    for (const acceptedTermsVersion of [undefined, null, "", "2020-01-01"]) {
      const response = await call(register.POST, "POST", "/api/v1/auth/register", {
        body: registerBody("terms@example.com", { acceptedTermsVersion }),
      });
      expect(response.status).toBe(400);
      expect(await response.json()).toMatchObject({
        code: "TERMS_NOT_ACCEPTED",
        detail: "Aceite os Termos de Uso e a Política de Privacidade para criar a conta.",
      });
    }
    const [row] = await harness.database.client<{ count: string }[]>`SELECT count(*) AS count FROM app.user_account`;
    expect(Number(row.count)).toBe(0);
  });

  it("answers Spring's errors for invalid registrations", async () => {
    const post = (body: unknown) => call(register.POST, "POST", "/api/v1/auth/register", { body });

    const invalid = await post({ email: "not-an-email", password: "short", acceptedTermsVersion: TERMS });
    const problem = await invalid.json();
    expect(problem).toMatchObject({ status: 400, code: "VALIDATION_FAILED", detail: "Os dados enviados são inválidos." });
    expect([...problem.fields].sort()).toEqual(["email", "password"]);
    expect(JSON.stringify(problem)).not.toContain("not-an-email");

    expect(await (await post({ ...registerBody("a@example.com"), email: { x: 1 } })).json()).toMatchObject({ code: "HTTP_400" });
    expect(await (await post({ ...registerBody("a@example.com"), clientType: "IOS" })).json()).toMatchObject({ code: "HTTP_400" });
    expect(await (await call(register.POST, "POST", "/api/v1/auth/register", { rawBody: "{oops" })).json()).toMatchObject({
      code: "HTTP_400",
    });

    const tooManyBytes = await post(registerBody("bytes@example.com", { password: "é".repeat(37) }));
    expect(await tooManyBytes.json()).toMatchObject({ code: "INVALID_PASSWORD" });

    const badZone = await post(registerBody("zone@example.com", { timezone: "Not/AZone" }));
    expect(await badZone.json()).toMatchObject({ code: "INVALID_TIMEZONE", detail: "O fuso horário informado é inválido." });

    expect((await post(registerBody("dup@example.com"))).status).toBe(201);
    const duplicate = await post(registerBody(" DUP@example.com "));
    expect(duplicate.status).toBe(400); // the untrimmed e-mail breaks @Email, as in Spring
    const duplicateTrimmed = await post(registerBody("Dup@Example.com"));
    expect(duplicateTrimmed.status).toBe(409);
    expect(await duplicateTrimmed.json()).toMatchObject({ code: "ACCOUNT_EMAIL_ALREADY_REGISTERED" });
  });

  it("defaults a missing time zone to UTC", async () => {
    await call(register.POST, "POST", "/api/v1/auth/register", { body: registerBody("utc@example.com", { timezone: null }) });
    const [row] = await harness.database.client<{ timezone: string }[]>`SELECT timezone FROM app.user_account WHERE email = 'utc@example.com'`;
    expect(row.timezone).toBe("UTC");
  });
});

describe("login and sessions", () => {
  it("verifies a BCrypt hash produced by Spring", async () => {
    // Spring Security BCryptPasswordEncoder(10) hash of "SufficientPass123".
    const springHash = "$2a$10$Y1olCgVSjGpyWIevgGCNN.TR1OKwjcsermW1EgMAE1IUWWOFBvn52";
    await harness.database.client`
      INSERT INTO app.user_account (id, email, password_hash, email_confirmed)
      VALUES (gen_random_uuid(), 'spring@example.com', ${springHash}, true)`;

    expect((await loginAs("spring@example.com", "SufficientPass123")).status).toBe(200);
    expect((await loginAs("spring@example.com", "SufficientPass124")).status).toBe(401);
  });

  it("answers the same 401 for unknown e-mails and wrong passwords", async () => {
    await insertConfirmedAccount(harness.database, "known@example.com");
    for (const response of [await loginAs("unknown@example.com"), await loginAs("known@example.com", "WrongPassword123")]) {
      expect(response.status).toBe(401);
      expect(await response.json()).toMatchObject({ code: "INVALID_CREDENTIALS", detail: "As credenciais informadas são inválidas." });
    }
  });

  it("answers INVALID_CREDENTIALS, not a server error, for a login password over 72 bytes", async () => {
    // Within @Size(max = 72) (UTF-16 units) but 108 UTF-8 bytes: Spring's checkpw compares it truncated.
    await insertConfirmedAccount(harness.database, "long@example.com");
    const response = await loginAs("long@example.com", "é".repeat(54));
    expect(response.status).toBe(401);
    expect(await response.json()).toMatchObject({ code: "INVALID_CREDENTIALS" });
  });

  it("checks the password against a hash of the same cost for an unknown e-mail", async () => {
    // Port of AuthServiceLoginTimingTests: the response time must not reveal whether the account exists.
    const compare = vi.spyOn(bcrypt, "compare");
    try {
      const response = await loginAs("Missing@Example.com");
      expect(response.status).toBe(401);
      expect(compare).toHaveBeenCalledTimes(1);
      const [password, hash] = compare.mock.calls[0];
      expect(password).toBe(PASSWORD);
      expect(hash).toMatch(/^\$2a\$12\$/);
    } finally {
      compare.mockRestore();
    }
  });

  it("gives ANDROID the refresh token in the body and WEB only in the HttpOnly cookie", async () => {
    await insertConfirmedAccount(harness.database, "client@example.com");

    const android = await loginAs("client@example.com");
    const androidBody = await android.json();
    expect(Object.keys(androidBody).sort()).toEqual(["accessToken", "accessTokenExpiresAt", "refreshToken"]);
    expect(androidBody.refreshToken).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(android.headers.getSetCookie()).toEqual([]);

    const web = await loginAs("client@example.com", PASSWORD, "WEB");
    expect((await web.json()).refreshToken).toBeNull();
    const [cookie] = web.headers.getSetCookie();
    expect(cookie).toMatch(/^refresh_token=[A-Za-z0-9_-]{43}; Path=\/api\/v1\/auth; Max-Age=2592000; Expires=.+; Secure; HttpOnly; SameSite=Strict$/);

    // A browser (Origin present) never gets the refresh token in the body.
    const fromBrowser = await call(login.POST, "POST", "/api/v1/auth/login", {
      body: { email: "client@example.com", password: PASSWORD, clientType: "ANDROID" },
      headers: { origin: "https://evil.example" },
    });
    expect((await fromBrowser.json()).refreshToken).toBeNull();
    expect(cookieValue(fromBrowser)).toBeDefined();
  });

  it("rotates the refresh token and rejects the previous one", async () => {
    const id = await insertConfirmedAccount(harness.database, "rotate@example.com");
    const first = await androidSession("rotate@example.com");

    const rotated = await call(refresh.POST, "POST", "/api/v1/auth/refresh", { body: { refreshToken: first.refreshToken } });
    expect(rotated.status).toBe(200);
    const second = await rotated.json();
    expect(second.refreshToken).not.toBe(first.refreshToken);
    expect(second.accessToken).not.toBe(first.accessToken);
    expect(await activeSessions(id)).toBe(1);

    const reused = await call(refresh.POST, "POST", "/api/v1/auth/refresh", { body: { refreshToken: first.refreshToken } });
    expect(reused.status).toBe(401);
    expect(await reused.json()).toMatchObject({ code: "INVALID_CREDENTIALS" });
    expect((await call(refresh.POST, "POST", "/api/v1/auth/refresh")).status).toBe(401);
    expect((await call(refresh.POST, "POST", "/api/v1/auth/refresh", { body: { refreshToken: "x".repeat(129) } })).status).toBe(400);

    // The stored hash is SHA-256 hex of the token, as in Spring.
    const [stored] = await harness.database.client<{ ok: boolean }[]>`
      SELECT encode(sha256(convert_to(${second.refreshToken}, 'UTF8')), 'hex') = token_hash AS ok
      FROM app.refresh_token WHERE account_id = ${id} AND revoked_at IS NULL`;
    expect(stored.ok).toBe(true);
  });

  it("refreshes and logs out by cookie only with X-Refresh-Request: true", async () => {
    const id = await insertConfirmedAccount(harness.database, "cookie@example.com");
    const token = cookieValue(await loginAs("cookie@example.com", PASSWORD, "WEB"))!;
    const cookie = `refresh_token=${token}`;

    const noHeader = await call(refresh.POST, "POST", "/api/v1/auth/refresh", { headers: { cookie } });
    expect(noHeader.status).toBe(403);
    expect(await noHeader.json()).toMatchObject({
      code: "CSRF_VALIDATION_FAILED",
      detail: "A solicitação de renovação não pôde ser validada.",
    });

    const refreshed = await call(refresh.POST, "POST", "/api/v1/auth/refresh", { headers: { cookie, "x-refresh-request": "true" } });
    expect(refreshed.status).toBe(200);
    expect((await refreshed.json()).refreshToken).toBeNull();
    const rotated = cookieValue(refreshed)!;
    expect(rotated).not.toBe(token);

    const logoutNoHeader = await call(logout.POST, "POST", "/api/v1/auth/logout", { headers: { cookie: `refresh_token=${rotated}` } });
    expect(logoutNoHeader.status).toBe(403);
    expect(await logoutNoHeader.json()).toMatchObject({ detail: "A solicitação de saída não pôde ser validada." });

    const loggedOut = await call(logout.POST, "POST", "/api/v1/auth/logout", {
      headers: { cookie: `refresh_token=${rotated}`, "x-refresh-request": "true" },
    });
    expect(loggedOut.status).toBe(204);
    expect(loggedOut.headers.getSetCookie()[0]).toMatch(/^refresh_token=; Path=\/api\/v1\/auth; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Secure; HttpOnly; SameSite=Strict$/);
    expect(await activeSessions(id)).toBe(0);
  });

  it("logs out an ANDROID session by body and ignores unknown tokens", async () => {
    const id = await insertConfirmedAccount(harness.database, "android-logout@example.com");
    const session = await androidSession("android-logout@example.com");

    expect((await call(logout.POST, "POST", "/api/v1/auth/logout", { body: { refreshToken: "unknown" } })).status).toBe(204);
    expect((await call(logout.POST, "POST", "/api/v1/auth/logout")).status).toBe(204);
    expect(await activeSessions(id)).toBe(1);
    const response = await call(logout.POST, "POST", "/api/v1/auth/logout", { body: { refreshToken: session.refreshToken } });
    expect(response.status).toBe(204);
    expect(response.headers.getSetCookie()).toEqual([]);
    expect(await activeSessions(id)).toBe(0);
  });

  it("revokes every session when the password changes", async () => {
    const id = await insertConfirmedAccount(harness.database, "change@example.com");
    const first = await androidSession("change@example.com");
    await androidSession("change@example.com");
    const put = (body: unknown) => call(mePassword.PUT, "PUT", "/api/v1/me/password", { token: first.accessToken, body });

    expect(await (await put({ currentPassword: "WrongPassword1", newPassword: "é".repeat(37) })).json()).toMatchObject({
      code: "INVALID_PASSWORD",
    });
    const wrongCurrent = await put({ currentPassword: "WrongPassword1", newPassword: "DifferentPass456" });
    expect(wrongCurrent.status).toBe(401);
    expect(await wrongCurrent.json()).toMatchObject({ code: "INVALID_CREDENTIALS" });
    expect(await activeSessions(id)).toBe(2);

    expect((await put({ currentPassword: PASSWORD, newPassword: "DifferentPass456" })).status).toBe(204);
    expect(await activeSessions(id)).toBe(0);
    expect((await call(refresh.POST, "POST", "/api/v1/auth/refresh", { body: { refreshToken: first.refreshToken } })).status).toBe(401);
    expect((await loginAs("change@example.com")).status).toBe(401);
    expect((await loginAs("change@example.com", "DifferentPass456")).status).toBe(200);
  });
});

describe("authenticated endpoints", () => {
  it("answer 401 without a body for missing, malformed or foreign tokens", async () => {
    await insertConfirmedAccount(harness.database, "token@example.com");
    const { accessToken } = await androidSession("token@example.com");

    for (const headers of [{} as Record<string, string>, { authorization: "Basic abc" }, { authorization: `bearer ${accessToken}` }, { authorization: "Bearer x.y.z" }]) {
      const response = await call(me.GET, "GET", "/api/v1/me", { headers });
      expect(response.status).toBe(401);
      expect(await response.text()).toBe("");
    }
    // Authentication comes before the body, as with Spring's filter.
    expect((await call(me.PUT, "PUT", "/api/v1/me", { rawBody: "{oops" })).status).toBe(401);
    expect((await call(me.PATCH, "PATCH", "/api/v1/me")).status).toBe(401);
    expect((await call(catchAll.GET, "GET", "/api/v1/nothing-here")).status).toBe(401);

    const notFound = await call(catchAll.GET, "GET", "/api/v1/nothing-here", { token: accessToken });
    expect(await notFound.json()).toMatchObject({ status: 404, code: "HTTP_404" });
    const notAllowed = await call(me.PATCH, "PATCH", "/api/v1/me", { token: accessToken });
    expect(notAllowed.status).toBe(405);
    expect(notAllowed.headers.get("allow")).toBe("GET, PUT, DELETE");
    expect(await notAllowed.json()).toMatchObject({ code: "HTTP_405" });
  });

  it("return the profile exactly like Spring and update only the caller's account", async () => {
    const idA = await insertConfirmedAccount(harness.database, "a@example.com");
    await insertConfirmedAccount(harness.database, "b@example.com");
    const { accessToken } = await androidSession("a@example.com");

    const profile = await (await call(me.GET, "GET", "/api/v1/me", { token: accessToken })).json();
    expect(Object.keys(profile)).toEqual(["id", "email", "displayName", "timezone", "emailConfirmed", "createdAt", "updatedAt"]);
    expect(profile).toMatchObject({ id: idA, email: "a@example.com", displayName: "Pessoa", timezone: "UTC", emailConfirmed: true });
    expect(profile.createdAt).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{3}|\.\d{6})?Z$/);

    const updated = await call(me.PUT, "PUT", "/api/v1/me", { token: accessToken, body: { displayName: "  Ana  ", timezone: "America/Sao_Paulo" } });
    expect(await updated.json()).toMatchObject({ id: idA, displayName: "Ana", timezone: "America/Sao_Paulo" });
    const kept = await call(me.PUT, "PUT", "/api/v1/me", { token: accessToken, body: {} });
    expect(await kept.json()).toMatchObject({ displayName: "Ana", timezone: "America/Sao_Paulo" });

    expect(await (await call(me.PUT, "PUT", "/api/v1/me", { token: accessToken, body: { displayName: " " } })).json()).toMatchObject({
      code: "INVALID_DISPLAY_NAME",
      detail: "O nome de exibição não pode ficar vazio.",
    });
    expect(await (await call(me.PUT, "PUT", "/api/v1/me", { token: accessToken, body: { timezone: "utc" } })).json()).toMatchObject({
      code: "INVALID_TIMEZONE",
    });
    expect(await (await call(me.PUT, "PUT", "/api/v1/me", { token: accessToken, body: { displayName: "x".repeat(81) } })).json()).toMatchObject({
      code: "VALIDATION_FAILED",
      fields: ["displayName"],
    });

    const [other] = await harness.database.client<{ display_name: string; timezone: string }[]>`
      SELECT display_name, timezone FROM app.user_account WHERE email = 'b@example.com'`;
    expect(other).toEqual({ display_name: "Pessoa", timezone: "UTC" });
  });

  it("answer INVALID_CREDENTIALS for a valid token of a deleted account", async () => {
    await insertConfirmedAccount(harness.database, "gone@example.com");
    const { accessToken } = await androidSession("gone@example.com");
    await harness.database.client`DELETE FROM app.user_account WHERE email = 'gone@example.com'`;

    const response = await call(me.GET, "GET", "/api/v1/me", { token: accessToken });
    expect(response.status).toBe(401);
    expect(await response.json()).toMatchObject({ code: "INVALID_CREDENTIALS" });
  });

  it("delete the account only with the right password", async () => {
    const id = await insertConfirmedAccount(harness.database, "delete@example.com");
    const { accessToken } = await androidSession("delete@example.com");

    const wrong = await call(me.DELETE, "DELETE", "/api/v1/me", { token: accessToken, body: { password: "WrongPassword123" } });
    expect(wrong.status).toBe(401);
    expect(await accountId(harness.database, "delete@example.com")).toBe(id);

    expect((await call(me.DELETE, "DELETE", "/api/v1/me", { token: accessToken, body: { password: PASSWORD } })).status).toBe(204);
    const rows = await harness.database.client`SELECT 1 FROM app.user_account WHERE id = ${id}`;
    expect(rows).toHaveLength(0);
  });
});
