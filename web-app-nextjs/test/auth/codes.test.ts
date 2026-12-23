import { describe, expect, it, vi } from "vitest";
import * as login from "@/app/api/v1/auth/login/route";
import * as refresh from "@/app/api/v1/auth/refresh/route";
import * as register from "@/app/api/v1/auth/register/route";
import * as resend from "@/app/api/v1/auth/email-confirmations/route";
import * as confirmEmail from "@/app/api/v1/auth/email-confirmations/confirm/route";
import * as resetRequest from "@/app/api/v1/auth/password-resets/route";
import * as resetConfirm from "@/app/api/v1/auth/password-resets/confirm/route";
import { clearSentMails, failNextSends, sentMails } from "../support/fake-mailer";
import { flushAfter } from "../support/next-server-mock";
import {
  PASSWORD,
  WEB_BASE_URL,
  accountId,
  call,
  codeFrom,
  insertConfirmedAccount,
  lastMailTo,
  otherCode,
  setupApiTestDatabase,
} from "../support/api";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();
const sql = () => harness.database.client;

type Flow = {
  name: string;
  table: "email_confirmation_token" | "password_reset_token";
  kind: "confirmação" | "redefinição de senha";
  invalidCode: string;
  invalidDetail: string;
  /** Creates an account that can receive codes of the flow; the e-mail sent at registration counts for confirmation. */
  prepare(email: string): Promise<void>;
  send(email: string): Promise<Response>;
  confirm(email: string, code: string): Promise<Response>;
};

const confirmation: Flow = {
  name: "e-mail confirmation",
  table: "email_confirmation_token",
  kind: "confirmação",
  invalidCode: "INVALID_EMAIL_CONFIRMATION_CODE",
  invalidDetail: "O código de confirmação é inválido ou expirou.",
  async prepare(email) {
    const response = await call(register.POST, "POST", "/api/v1/auth/register", {
      body: { email, password: PASSWORD, displayName: "Pessoa", timezone: "UTC", clientType: "WEB", acceptedTermsVersion: "2026-12-21" },
    });
    expect(response.status).toBe(201);
  },
  send: (email) => call(resend.POST, "POST", "/api/v1/auth/email-confirmations", { body: { email } }),
  confirm: (email, code) => call(confirmEmail.POST, "POST", "/api/v1/auth/email-confirmations/confirm", { body: { email, code } }),
};

const passwordReset: Flow = {
  name: "password reset",
  table: "password_reset_token",
  kind: "redefinição de senha",
  invalidCode: "INVALID_PASSWORD_RESET_CODE",
  invalidDetail: "O código de redefinição é inválido ou expirou.",
  async prepare(email) {
    await insertConfirmedAccount(harness.database, email);
    expect((await passwordReset.send(email)).status).toBe(204);
  },
  send: (email) => call(resetRequest.POST, "POST", "/api/v1/auth/password-resets", { body: { email } }),
  confirm: (email, code) =>
    call(resetConfirm.POST, "POST", "/api/v1/auth/password-resets/confirm", { body: { email, code, newPassword: "BrandNewPass456" } }),
};

async function sentCode(flow: Flow, email: string): Promise<string> {
  const mail = await lastMailTo(email);
  expect(mail).toBeDefined();
  return codeFrom(mail!.text, flow.kind);
}

async function expectInvalidCode(flow: Flow, response: Response) {
  expect(response.status).toBe(400);
  expect(await response.json()).toMatchObject({ code: flow.invalidCode, detail: flow.invalidDetail });
}

async function codesIssued(flow: Flow, email: string): Promise<number> {
  const id = await accountId(harness.database, email);
  const [row] = await sql().unsafe<{ count: string }[]>(`SELECT count(*) AS count FROM app.${flow.table} WHERE account_id = $1`, [id]);
  return Number(row.count);
}

async function ageCodes(flow: Flow, email: string, age: string) {
  const id = await accountId(harness.database, email);
  await sql().unsafe(`UPDATE app.${flow.table} SET created_at = created_at - CAST($1 AS INTERVAL) WHERE account_id = $2`, [age, id]);
}

/** Moves the account's codes to the past, as if the longest resend wait had gone by. */
const passResendWait = (flow: Flow, email: string) => ageCodes(flow, email, "11 minutes");

async function failedAttempts(flow: Flow, email: string): Promise<number> {
  const id = await accountId(harness.database, email);
  const [row] = await sql().unsafe<{ failed_attempts: number }[]>(
    `SELECT failed_attempts FROM app.${flow.table} WHERE account_id = $1 ORDER BY created_at DESC LIMIT 1`,
    [id],
  );
  return row.failed_attempts;
}

/** Same SQL as the Java tests: the stored hash must be SHA-256 hex of '<token id>:<code>'. */
async function plantCode(flow: Flow, email: string, code: string) {
  const id = await accountId(harness.database, email);
  await sql().unsafe(
    `UPDATE app.${flow.table} SET token_hash = encode(sha256(convert_to(id::text || ':' || $1, 'UTF8')), 'hex') ` +
      "WHERE account_id = $2 AND used_at IS NULL",
    [code, id],
  );
}

async function insertPastCodes(flow: Flow, email: string, count: number, age: string) {
  const id = await accountId(harness.database, email);
  for (let i = 0; i < count; i++) {
    await sql().unsafe(
      `INSERT INTO app.${flow.table} (id, account_id, token_hash, expires_at, used_at, created_at) ` +
        "VALUES (gen_random_uuid(), $1, 'old', CURRENT_TIMESTAMP - CAST($2 AS INTERVAL), CURRENT_TIMESTAMP - CAST($2 AS INTERVAL), " +
        "CURRENT_TIMESTAMP - CAST($2 AS INTERVAL))",
      [id, age],
    );
  }
}

describe.each([confirmation, passwordReset])("$name codes", (flow) => {
  it("issue a new code that invalidates the earlier unused ones", async () => {
    await flow.prepare("resend@example.com");
    const firstCode = await sentCode(flow, "resend@example.com");
    clearSentMails();

    await passResendWait(flow, "resend@example.com");
    expect((await flow.send("Resend@Example.com")).status).toBe(204);
    const secondCode = await sentCode(flow, "resend@example.com");
    const id = await accountId(harness.database, "resend@example.com");
    const [unused] = await sql().unsafe<{ count: string }[]>(
      `SELECT count(*) AS count FROM app.${flow.table} WHERE account_id = $1 AND used_at IS NULL`,
      [id],
    );
    expect(Number(unused.count)).toBe(1);
    // A new code can repeat the old value by chance; only then is the old value still accepted.
    if (secondCode !== firstCode) {
      await expectInvalidCode(flow, await flow.confirm("resend@example.com", firstCode));
    }
    expect((await flow.confirm("resend@example.com", secondCode)).status).toBe(204);
  });

  it("are sent again only after 30 seconds, then 1 minute", async () => {
    await flow.prepare("cooldown@example.com");

    await flow.send("cooldown@example.com");
    expect(await codesIssued(flow, "cooldown@example.com")).toBe(1);

    await ageCodes(flow, "cooldown@example.com", "31 seconds");
    await flow.send("cooldown@example.com");
    expect(await codesIssued(flow, "cooldown@example.com")).toBe(2);

    await ageCodes(flow, "cooldown@example.com", "31 seconds");
    await flow.send("cooldown@example.com");
    expect(await codesIssued(flow, "cooldown@example.com")).toBe(2);

    await ageCodes(flow, "cooldown@example.com", "30 seconds");
    await flow.send("cooldown@example.com");
    expect(await codesIssued(flow, "cooldown@example.com")).toBe(3);
  });

  it("count wrong codes even though the response is an error", async () => {
    await flow.prepare("wrong@example.com");
    const code = await sentCode(flow, "wrong@example.com");

    await expectInvalidCode(flow, await flow.confirm("wrong@example.com", otherCode(code)));
    expect(await failedAttempts(flow, "wrong@example.com")).toBe(1);
    expect((await flow.confirm("wrong@example.com", code)).status).toBe(204);
  });

  it("are invalidated by the fifth wrong attempt", async () => {
    await flow.prepare("five@example.com");
    const code = await sentCode(flow, "five@example.com");

    for (let attempt = 1; attempt <= 5; attempt++) {
      await expectInvalidCode(flow, await flow.confirm("five@example.com", otherCode(code)));
      expect(await failedAttempts(flow, "five@example.com")).toBe(attempt);
    }
    await expectInvalidCode(flow, await flow.confirm("five@example.com", code));

    clearSentMails();
    await passResendWait(flow, "five@example.com");
    expect((await flow.send("five@example.com")).status).toBe(204);
    expect((await flow.confirm("five@example.com", await sentCode(flow, "five@example.com"))).status).toBe(204);
  });

  it("expire after their validity", async () => {
    await flow.prepare("expired@example.com");
    const code = await sentCode(flow, "expired@example.com");
    const id = await accountId(harness.database, "expired@example.com");
    await sql().unsafe(`UPDATE app.${flow.table} SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE account_id = $1`, [id]);

    await expectInvalidCode(flow, await flow.confirm("expired@example.com", code));
  });

  it("work only with the e-mail of their account and keep leading zeros", async () => {
    await flow.prepare("owner-a@example.com");
    await flow.prepare("owner-b@example.com");
    await plantCode(flow, "owner-a@example.com", "00123");
    await plantCode(flow, "owner-b@example.com", "00123");

    await expectInvalidCode(flow, await flow.confirm("missing-owner@example.com", "00123"));
    expect((await flow.confirm("owner-a@example.com", "00123")).status).toBe(204);
    expect((await flow.confirm("owner-b@example.com", "00123")).status).toBe(204);
    await expectInvalidCode(flow, await flow.confirm("owner-b@example.com", "00123"));
  });

  it("stop after five per hour and keep the current code valid", async () => {
    await flow.prepare("hourly@example.com");
    for (let i = 0; i < 4; i++) {
      await passResendWait(flow, "hourly@example.com");
      await flow.send("hourly@example.com");
    }
    expect(await codesIssued(flow, "hourly@example.com")).toBe(5);
    await plantCode(flow, "hourly@example.com", "24680");

    await passResendWait(flow, "hourly@example.com");
    expect((await flow.send("hourly@example.com")).status).toBe(204);

    expect(await codesIssued(flow, "hourly@example.com")).toBe(5);
    expect((await flow.confirm("hourly@example.com", "24680")).status).toBe(204);
  });

  it("stop after ten per day, ignoring codes older than a day", async () => {
    await flow.prepare("daily@example.com");
    await insertPastCodes(flow, "daily@example.com", 9, "2 hours");
    await passResendWait(flow, "daily@example.com");
    await flow.send("daily@example.com");
    expect(await codesIssued(flow, "daily@example.com")).toBe(10);

    await flow.prepare("old@example.com");
    await insertPastCodes(flow, "old@example.com", 10, "25 hours");
    await passResendWait(flow, "old@example.com");
    await flow.send("old@example.com");
    expect(await codesIssued(flow, "old@example.com")).toBe(12);
  });

  it("answer the same for unknown e-mails, without sending anything", async () => {
    const response = await flow.send("nobody@example.com");
    expect(response.status).toBe(204);
    expect(await response.text()).toBe("");
    await flushAfter();
    expect(sentMails).toEqual([]);
  });

  it("survive a mail failure: the request still succeeds and a new request recovers", async () => {
    failNextSends(1);
    await flow.prepare("mail-down@example.com");
    await flushAfter();
    expect(sentMails).toEqual([]);

    await passResendWait(flow, "mail-down@example.com");
    expect((await flow.send("mail-down@example.com")).status).toBe(204);
    expect((await flow.confirm("mail-down@example.com", await sentCode(flow, "mail-down@example.com"))).status).toBe(204);
  });
});

describe("e-mail confirmation specifics", () => {
  it("does not resend to a confirmed account", async () => {
    await confirmation.prepare("confirmed@example.com");
    expect((await confirmation.confirm("confirmed@example.com", await sentCode(confirmation, "confirmed@example.com"))).status).toBe(204);
    clearSentMails();
    await passResendWait(confirmation, "confirmed@example.com");

    expect((await confirmation.send("confirmed@example.com")).status).toBe(204);
    await flushAfter();
    expect(sentMails).toEqual([]);
  });
});

describe("password reset specifics", () => {
  it("sends the code and link, changes the password and revokes every session", async () => {
    await insertConfirmedAccount(harness.database, "reset@example.com");
    const login1 = await call(login.POST, "POST", "/api/v1/auth/login", {
      body: { email: "reset@example.com", password: PASSWORD, clientType: "ANDROID" },
    });
    const { refreshToken } = await login1.json();

    expect((await passwordReset.send("reset@example.com")).status).toBe(204);
    const mail = await lastMailTo("reset@example.com");
    expect(mail?.subject).toBe("Redefinição de senha");
    const code = codeFrom(mail!.text, "redefinição de senha");
    expect(mail!.text).toContain(`${WEB_BASE_URL}/redefinir-senha?email=reset%40example.com&code=${code}`);

    const confirmed = await call(resetConfirm.POST, "POST", "/api/v1/auth/password-resets/confirm", {
      body: { email: "Reset@Example.com", code, newPassword: "BrandNewPass456" },
    });
    expect(confirmed.status).toBe(204);
    expect((await call(refresh.POST, "POST", "/api/v1/auth/refresh", { body: { refreshToken } })).status).toBe(401);
    const relogin = (password: string) =>
      call(login.POST, "POST", "/api/v1/auth/login", { body: { email: "reset@example.com", password, clientType: "ANDROID" } });
    expect((await relogin(PASSWORD)).status).toBe(401);
    expect((await relogin("BrandNewPass456")).status).toBe(200);
  });

  it("validates the new password before the code, so it never uses up an attempt", async () => {
    await passwordReset.prepare("bad-password@example.com");
    const code = await sentCode(passwordReset, "bad-password@example.com");

    const response = await call(resetConfirm.POST, "POST", "/api/v1/auth/password-resets/confirm", {
      body: { email: "bad-password@example.com", code: otherCode(code), newPassword: "é".repeat(40) },
    });
    expect(await response.json()).toMatchObject({ code: "INVALID_PASSWORD" });
    expect(await failedAttempts(passwordReset, "bad-password@example.com")).toBe(0);
    expect((await passwordReset.confirm("bad-password@example.com", code)).status).toBe(204);
  });

  it("rejects a malformed code as a validation failure", async () => {
    const response = await call(resetConfirm.POST, "POST", "/api/v1/auth/password-resets/confirm", {
      body: { email: "nobody@example.com", code: "1234", newPassword: "AnotherPass789" },
    });
    expect(response.status).toBe(400);
    expect(await response.json()).toMatchObject({ code: "VALIDATION_FAILED", fields: ["code"] });
  });
});
