import bcrypt from "bcryptjs";
import { randomUUID } from "node:crypto";
import { afterAll, beforeAll, beforeEach } from "vitest";
import { createTestDatabase, type TestDatabase } from "./database";
import { clearSentMails, sentMails } from "./fake-mailer";
import { flushAfter } from "./next-server-mock";

export const TEST_JWT_SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
export const PASSWORD = "SufficientPass123";
export const WEB_BASE_URL = "http://localhost:4200";

// `never` lets handlers of any route (with or without dynamic segments) be passed.
type Handler = (request: Request, context: { params: Promise<never> }) => Promise<Response>;

/**
 * Integration test harness for the API route handlers: one migrated database
 * per test file (emptied before each test), the environment the handlers read
 * and the fake mailer. Requires the `next/server` and mailer mocks.
 */
export function setupApiTestDatabase(): { readonly database: TestDatabase } {
  const holder = {} as { database: TestDatabase };
  beforeAll(async () => {
    holder.database = await createTestDatabase();
    process.env.DATABASE_URL = holder.database.url;
    process.env.SECURITY_JWT_SECRET = TEST_JWT_SECRET;
    process.env.WEB_BASE_URL = WEB_BASE_URL;
    process.env.SECURE_COOKIES = "true";
    // The application's lazily created handle (src/server/db/client.ts) points at the test database.
    (globalThis as { pequenosPassosDatabase?: unknown }).pequenosPassosDatabase = {
      client: holder.database.client,
      db: holder.database.db,
    };
  });
  afterAll(async () => {
    await holder.database?.drop();
  });
  beforeEach(async () => {
    await flushAfter();
    await holder.database.truncate();
    clearSentMails();
  });
  return holder;
}

export interface CallOptions {
  body?: unknown;
  /** Raw body text, sent as is. */
  rawBody?: string;
  token?: string;
  headers?: Record<string, string>;
  /** Route parameters of dynamic segments (`[habitId]`), as Next passes them. */
  params?: Record<string, string>;
}

export async function call(handler: Handler, method: string, path: string, options: CallOptions = {}): Promise<Response> {
  const headers = new Headers(options.headers);
  let body: string | undefined;
  if (options.rawBody !== undefined) {
    body = options.rawBody;
  } else if (options.body !== undefined) {
    body = JSON.stringify(options.body);
  }
  if (body !== undefined && !headers.has("content-type")) {
    headers.set("content-type", "application/json");
  }
  if (options.token) {
    headers.set("authorization", `Bearer ${options.token}`);
  }
  return handler(new Request(`http://localhost${path}`, { method, headers, body }), {
    params: Promise.resolve(options.params ?? {}) as Promise<never>,
  });
}

/** Waits for the e-mails sent after the response and returns the last one sent to the address. */
export async function lastMailTo(email: string) {
  await flushAfter();
  return sentMails.filter((mail) => mail.to === email).at(-1);
}

export function codeFrom(text: string, kind: "confirmação" | "redefinição de senha"): string {
  const match = new RegExp(`Seu código de ${kind}: (\\d{5})`).exec(text);
  if (!match) {
    throw new Error("no code in e-mail");
  }
  return match[1];
}

const cheapHashes = new Map<string, string>();

/** Inserts a confirmed account directly (with a cheap BCrypt hash) and returns its id. */
export async function insertConfirmedAccount(database: TestDatabase, email: string, password = PASSWORD): Promise<string> {
  let hash = cheapHashes.get(password);
  if (hash === undefined) {
    hash = bcrypt.hashSync(password, 4);
    cheapHashes.set(password, hash);
  }
  const id = randomUUID();
  await database.client`
    INSERT INTO app.user_account (id, email, password_hash, display_name, timezone, email_confirmed)
    VALUES (${id}, ${email}, ${hash}, ${"Pessoa"}, ${"UTC"}, true)`;
  return id;
}

export async function accountId(database: TestDatabase, email: string): Promise<string> {
  const [row] = await database.client<{ id: string }[]>`SELECT id FROM app.user_account WHERE email = ${email}`;
  return row.id;
}

export function otherCode(code: string): string {
  return String((Number(code) + 1) % 100_000).padStart(5, "0");
}

export function cookieValue(response: Response): string | undefined {
  const cookie = response.headers.getSetCookie().find((value) => value.startsWith("refresh_token="));
  return cookie?.split(";")[0].slice("refresh_token=".length);
}
