import { randomUUID } from "node:crypto";
import { strFromU8, unzipSync } from "fflate";
import { describe, expect, it, vi } from "vitest";
import * as requests from "@/app/api/v1/me/data-requests/route";
import * as status from "@/app/api/v1/me/data-requests/[requestId]/route";
import * as download from "@/app/api/v1/me/data-requests/[requestId]/download/route";
import * as me from "@/app/api/v1/me/route";
import {
  cleanupExpiredExports,
  generateDataExport,
  markDataExportFailed,
  recoverStaleExports,
} from "@/server/services/data-export-service";
import { PASSWORD, call, setupApiTestDatabase } from "../support/api";
import { flushAfter } from "../support/next-server-mock";
import { createAccount, createHabit, createLog, habit, habitCall, today, type TestAccount } from "../habits/support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);

const harness = setupApiTestDatabase();

const INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{3}|\.\d{6})?Z$/;

function requestExport(account: TestAccount) {
  return call(requests.POST, "POST", "/api/v1/me/data-requests", { token: account.token, body: {} });
}

function getStatus(account: TestAccount, requestId: string) {
  return call(status.GET, "GET", `/api/v1/me/data-requests/${requestId}`, { token: account.token, params: { requestId } });
}

function getDownload(account: TestAccount, requestId: string) {
  return call(download.GET, "GET", `/api/v1/me/data-requests/${requestId}/download`, {
    token: account.token,
    params: { requestId },
    headers: { Accept: "application/zip, application/problem+json" },
  });
}

/** Inserts a request directly, created `ageMillis` ago. */
async function insertRequest(
  accountId: string,
  ageMillis: number,
  options: { status?: "PENDING" | "READY" | "FAILED"; expiresInMillis?: number; bytes?: Buffer } = {},
): Promise<string> {
  const id = randomUUID();
  const createdAt = new Date(Date.now() - ageMillis);
  const expiresAt = new Date(createdAt.getTime() + (options.expiresInMillis ?? 7 * 86_400_000));
  await harness.database.client`
    INSERT INTO app.data_export_request (id, account_id, status, created_at, expires_at, file_bytes)
    VALUES (${id}, ${accountId}, ${options.status ?? "PENDING"}, ${createdAt.toISOString()}, ${expiresAt.toISOString()},
      ${options.status === "READY" ? (options.bytes ?? Buffer.from([1, 2, 3])) : null})`;
  return id;
}

async function statusOf(requestId: string): Promise<string | undefined> {
  const [row] = await harness.database.client<{ status: string }[]>`
    SELECT status FROM app.data_export_request WHERE id = ${requestId}`;
  return row?.status;
}

async function exportFiles(account: TestAccount): Promise<Record<string, string>> {
  const requested = await requestExport(account);
  expect(requested.status).toBe(202);
  const { id } = await requested.json();
  await flushAfter();
  const response = await getDownload(account, id);
  expect(response.status).toBe(200);
  const files = unzipSync(new Uint8Array(await response.arrayBuffer()));
  return Object.fromEntries(
    Object.entries(files).map(([name, bytes]) => {
      expect([...bytes.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
      return [name, strFromU8(bytes.slice(3))];
    }),
  );
}

function table(csv: string): Record<string, string>[] {
  const [header, ...rows] = csv.split("\r\n").filter((line) => line !== "");
  const names = header.split(";");
  return rows.map((row) => Object.fromEntries(row.split(";").map((field, index) => [names[index], field])));
}

describe("data export endpoints", () => {
  it("accepts a request with Spring's body and generates the ZIP after the response", async () => {
    const account = await createAccount(harness.database);

    const requested = await requestExport(account);
    expect(requested.status).toBe(202);
    const body = await requested.json();
    expect(body).toEqual({
      id: expect.stringMatching(/^[0-9a-f-]{36}$/),
      status: "PENDING",
      createdAt: expect.stringMatching(INSTANT),
      expiresAt: expect.stringMatching(INSTANT),
      downloadPath: null,
    });
    expect(Date.parse(body.expiresAt) - Date.parse(body.createdAt)).toBe(7 * 86_400_000);
    expect(await statusOf(body.id)).toBe("PENDING");

    await flushAfter();
    const ready = await getStatus(account, body.id);
    expect(ready.status).toBe(200);
    expect(await ready.json()).toEqual({
      ...body,
      status: "READY",
      downloadPath: `/api/v1/me/data-requests/${body.id}/download`,
    });

    const response = await getDownload(account, body.id);
    expect(response.status).toBe(200);
    expect(response.headers.get("content-type")).toBe("application/zip");
    expect(response.headers.get("content-disposition")).toBe(`attachment; filename="dados-pequenos-passos-${body.id}.zip"`);
    expect(response.headers.get("cache-control")).toBe("no-cache, no-store, max-age=0, must-revalidate");
    const files = unzipSync(new Uint8Array(await response.arrayBuffer()));
    expect(Object.keys(files)).toEqual(["conta.csv", "assinaturas.csv", "habitos.csv", "metas.csv", "registros.csv"]);
  });

  it("exports every kind of data with Spring's columns and formats, hidden habits included", async () => {
    const account = await createAccount(harness.database, { plan: "PREMIUM", timezone: "America/Fortaleza" });
    await harness.database.client`
      UPDATE app.user_account SET email = ${"=chefe@example.com"}, terms_version = '2026-12-21',
        terms_accepted_at = '2026-12-21 10:15:30.123456+00' WHERE id = ${account.id}`;
    const habitBody = {
      description: "-nota",
      category: "@Estudo",
      unit: "páginas",
      goal: 10,
      frequency: "SELECTED_DAYS",
      daysOfWeek: [5, 1, 3],
      context: 'Depois do "café"; sempre',
      preferredTime: "08:00",
    };
    const habitId = await createHabit(account, "=SOMA(1)", habitBody);
    const updated = await habitCall(habit.PUT, "PUT", account, habitId, "", {
      ...habitBody,
      name: "=SOMA(1)",
      unit: "minutos",
      goal: 20,
    });
    expect(updated.status).toBe(200);
    const logId = await createLog(account, habitId, today("America/Fortaleza"), "PARTIALLY_DONE", {
      quantity: 1.5,
      durationMinutes: 15,
      observation: "+cansado",
    });
    const hiddenId = await createHabit(account, "Oculto");
    await harness.database.client`
      UPDATE app.habit SET hidden_at = '2026-12-01 12:00:00+00', hidden_reason = 'PLAN_DOWNGRADE',
        removal_scheduled_at = '2027-03-01 12:00:00+00' WHERE id = ${hiddenId}`;
    await harness.database.client`
      INSERT INTO app.subscription (id, account_id, status, provider, period_start_at, period_end_at)
      VALUES (${randomUUID()}, ${account.id}, 'EXPIRED', 'simulated', '2026-10-01 00:00:00+00', '2026-11-01 00:00:00.5+00')`;

    const files = await exportFiles(account);

    const [conta] = table(files["conta.csv"]);
    expect(files["conta.csv"].split("\r\n")[0]).toBe(
      '"id";"email";"nome";"plano";"fuso_horario";"email_confirmado";"versao_termos_aceitos";"termos_aceitos_em";"criada_em";"atualizada_em"',
    );
    expect(conta).toMatchObject({
      '"id"': `"${account.id}"`,
      '"email"': `"'=chefe@example.com"`,
      '"nome"': '"Pessoa"',
      '"plano"': '"PREMIUM"',
      '"fuso_horario"': '"America/Fortaleza"',
      '"email_confirmado"': '"true"',
      '"versao_termos_aceitos"': '"2026-12-21"',
      '"termos_aceitos_em"': '"2026-12-21T10:15:30.123456Z"',
    });

    expect(files["assinaturas.csv"]).toContain(
      '"EXPIRED";"simulated";"2026-10-01T00:00:00Z";"2026-11-01T00:00:00.500Z";"false"\r\n',
    );

    expect(files["habitos.csv"].split("\r\n")[0]).toBe(
      '"id";"nome";"descricao";"categoria";"unidade";"meta_atual";"frequencia";"dias_da_semana";"contexto";"horario_preferido";"data_inicio";"arquivado_em";"ocultado_em";"motivo_ocultacao";"remocao_agendada_em";"criado_em";"atualizado_em"',
    );
    const habits = files["habitos.csv"].split("\r\n").filter((line) => line !== "").slice(1);
    expect(habits).toHaveLength(2);
    const [main, hidden] = habits;
    expect(main).toContain(
      `"${habitId}";"'=SOMA(1)";"'-nota";"'@Estudo";"minutos";"20.000";"SELECTED_DAYS";"1,3,5";"Depois do ""café""; sempre";"08:00";"${today("America/Fortaleza")}";"";"";"";"";"`,
    );
    expect(hidden).toContain(`"${hiddenId}";"Oculto";`);
    expect(hidden).toContain('"2026-12-01T12:00:00Z";"PLAN_DOWNGRADE";"2027-03-01T12:00:00Z"');

    const goals = table(files["metas.csv"]);
    expect(files["metas.csv"].split("\r\n")[0]).toBe('"id";"habito_id";"meta";"unidade";"valida_desde";"valida_ate"');
    expect(goals.filter((goal) => goal['"habito_id"'] === `"${habitId}"`).map((goal) => [goal['"meta"'], goal['"unidade"']])).toEqual([
      ['"10.000"', '"páginas"'],
      ['"20.000"', '"minutos"'],
    ]);

    expect(files["registros.csv"].split("\r\n")[0]).toBe(
      '"id";"habito_id";"data";"estado";"quantidade";"duracao_minutos";"observacao";"origem";"declarado_em";"atividade_em";"criado_em";"atualizado_em"',
    );
    const [log] = table(files["registros.csv"]);
    expect(log).toMatchObject({
      '"id"': `"${logId}"`,
      '"estado"': '"PARTIALLY_DONE"',
      '"quantidade"': '"1.500"',
      '"duracao_minutos"': '"15"',
      '"observacao"': `"'+cansado"`,
      '"origem"': '"WEB"',
    });
  });

  it("allows one request per 24 hours, not counting failed ones", async () => {
    const account = await createAccount(harness.database);
    const first = await (await requestExport(account)).json();

    const limited = await requestExport(account);
    expect(limited.status).toBe(429);
    expect(await limited.json()).toMatchObject({ status: 429, code: "DATA_EXPORT_RATE_LIMITED" });

    await flushAfter();
    await harness.database.client`UPDATE app.data_export_request SET status = 'FAILED', file_bytes = NULL WHERE id = ${first.id}`;
    expect((await requestExport(account)).status).toBe(202);

    const old = await createAccount(harness.database);
    await insertRequest(old.id, 25 * 3_600_000, { status: "READY" });
    expect((await requestExport(old)).status).toBe(202);
  });

  it("serializes concurrent requests of the same account", async () => {
    const account = await createAccount(harness.database);
    const results = await Promise.all([requestExport(account), requestExport(account), requestExport(account)]);
    expect(results.map((response) => response.status).sort()).toEqual([202, 429, 429]);
  });

  it("isolates requests between accounts", async () => {
    const owner = await createAccount(harness.database);
    const other = await createAccount(harness.database);
    const { id } = await (await requestExport(owner)).json();
    await flushAfter();

    for (const response of [await getStatus(other, id), await getDownload(other, id)]) {
      expect(response.status).toBe(404);
      expect(await response.json()).toMatchObject({ code: "DATA_EXPORT_NOT_FOUND" });
    }
    expect((await requestExport(other)).status).toBe(202);
  });

  it("answers pending, failed and expired requests as Spring", async () => {
    const account = await createAccount(harness.database);
    const pending = await insertRequest(account.id, 1000);
    const failed = await insertRequest(account.id, 1000, { status: "FAILED" });
    const expired = await insertRequest(account.id, 8 * 86_400_000, { status: "READY" });

    const notReady = await getDownload(account, pending);
    expect(notReady.status).toBe(409);
    expect(await notReady.json()).toMatchObject({ code: "DATA_EXPORT_NOT_READY" });
    const failedDownload = await getDownload(account, failed);
    expect(failedDownload.status).toBe(409);
    expect(await failedDownload.json()).toMatchObject({ code: "DATA_EXPORT_FAILED" });
    expect(await (await getStatus(account, failed)).json()).toMatchObject({ status: "FAILED", downloadPath: null });
    for (const response of [await getStatus(account, expired), await getDownload(account, expired)]) {
      expect(response.status).toBe(410);
      expect(await response.json()).toMatchObject({ code: "DATA_EXPORT_EXPIRED" });
    }
  });

  it("requires authentication and a UUID request id", async () => {
    const account = await createAccount(harness.database);
    expect((await call(requests.POST, "POST", "/api/v1/me/data-requests", { body: {} })).status).toBe(401);
    const invalid = await getStatus(account, "not-a-uuid");
    expect(invalid.status).toBe(400);
    expect(await invalid.json()).toMatchObject({ code: "HTTP_400" });
    const notAllowed = await call(requests.GET, "GET", "/api/v1/me/data-requests", { token: account.token });
    expect(notAllowed.status).toBe(405);
  });

  it("generates a request reserved by another execution only once", async () => {
    const account = await createAccount(harness.database);
    const requestId = await insertRequest(account.id, 15 * 60_000);
    let locked!: () => void;
    let release!: () => void;
    const lockedSignal = new Promise<void>((resolve) => (locked = resolve));
    const releaseSignal = new Promise<void>((resolve) => (release = resolve));
    const holder = harness.database.client.begin(async (sql) => {
      await sql`SELECT id FROM app.data_export_request WHERE id = ${requestId} FOR UPDATE`;
      locked();
      await releaseSignal;
    });
    try {
      await lockedSignal;
      expect(await generateDataExport(harness.database.db, requestId, account.id)).toBe(false);
      expect(await markDataExportFailed(harness.database.db, requestId, account.id)).toBe(false);
    } finally {
      release();
      await holder;
    }
    expect(await statusOf(requestId)).toBe("PENDING");

    expect(await generateDataExport(harness.database.db, requestId, account.id)).toBe(true);
    expect(await generateDataExport(harness.database.db, requestId, account.id)).toBe(false);
    expect(await statusOf(requestId)).toBe("READY");
  });

  it("recovers stale pending requests, leaves recent ones and fails abandoned ones", async () => {
    const account = await createAccount(harness.database);
    const stuck = await insertRequest(account.id, 15 * 60_000);
    const recent = await insertRequest(account.id, 60_000);
    const abandoned = await insertRequest(account.id, 2 * 3_600_000);

    expect((await requestExport(account)).status).toBe(429);
    expect(await recoverStaleExports(new Date())).toEqual({ regenerated: 1, failed: 1 });

    expect(await statusOf(stuck)).toBe("READY");
    expect(await statusOf(recent)).toBe("PENDING");
    expect(await statusOf(abandoned)).toBe("FAILED");
    expect((await getDownload(account, stuck)).status).toBe(200);
  });

  it("recovers a stale request when its status is read", async () => {
    const account = await createAccount(harness.database);
    const stuck = await insertRequest(account.id, 15 * 60_000);

    expect(await (await getStatus(account, stuck)).json()).toMatchObject({ status: "PENDING" });
    await flushAfter();

    expect(await (await getStatus(account, stuck)).json()).toMatchObject({ status: "READY" });
  });

  it("deletes expired requests and their files", async () => {
    const account = await createAccount(harness.database);
    const expired = await insertRequest(account.id, 8 * 86_400_000, { status: "READY" });
    const retained = await insertRequest(account.id, 1000, { status: "READY" });

    expect(await cleanupExpiredExports(new Date())).toBe(1);
    expect(await statusOf(expired)).toBeUndefined();
    expect(await statusOf(retained)).toBe("READY");
  });

  it("removes the requests and their files with the account", async () => {
    const account = await createAccount(harness.database);
    const requestId = await insertRequest(account.id, 1000, { status: "READY" });

    const deleted = await call(me.DELETE, "DELETE", "/api/v1/me", { token: account.token, body: { password: PASSWORD } });
    expect(deleted.status).toBe(204);
    expect(await statusOf(requestId)).toBeUndefined();
  });
});
