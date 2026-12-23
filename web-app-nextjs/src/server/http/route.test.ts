import { afterEach, describe, expect, it, vi } from "vitest";
import { DrizzleQueryError } from "drizzle-orm/errors";
import { z } from "zod";
import { ApiError, ResponseError } from "./api-error";
import { MAX_BODY_BYTES } from "./request-body";
import { apiRoute } from "./route";

vi.mock("next/server", () => ({ connection: async () => {} }));

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const routeContext = { params: Promise.resolve({}) };

const bodySchema = z.object({ name: z.string().min(1).max(80) });
const echo = apiRoute(async ({ readJson }) => Response.json(await readJson(bodySchema)));

function post(body: BodyInit | null, headers: Record<string, string> = { "content-type": "application/json" }) {
  return new Request("http://localhost/api/v1/echo?x=1", { method: "POST", body, headers, duplex: "half" } as RequestInit);
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe("apiRoute", () => {
  it("returns the handler response with a fresh X-Request-Id", async () => {
    const first = await echo(post(JSON.stringify({ name: "Ler" })), routeContext);
    const second = await echo(post(JSON.stringify({ name: "Ler" })), routeContext);

    expect(first.status).toBe(200);
    expect(await first.json()).toEqual({ name: "Ler" });
    expect(first.headers.get("x-request-id")).toMatch(UUID_PATTERN);
    expect(second.headers.get("x-request-id")).not.toBe(first.headers.get("x-request-id"));
  });

  it("adds Spring Security's no-cache headers to success, error and bodiless responses", async () => {
    const responses = [
      await echo(post(JSON.stringify({ name: "Ler" })), routeContext),
      await echo(post("{not json"), routeContext),
      await apiRoute(async () => {
        throw new ResponseError(() => new Response(null, { status: 401 }));
      })(post(null), routeContext),
      await apiRoute(async () => new Response(null, { status: 204 }))(post(null), routeContext),
    ];

    for (const response of responses) {
      expect(response.headers.get("cache-control"), String(response.status)).toBe("no-cache, no-store, max-age=0, must-revalidate");
      expect(response.headers.get("pragma")).toBe("no-cache");
      expect(response.headers.get("expires")).toBe("0");
    }
  });

  it("keeps cache headers chosen by the handler, as Spring Security does", async () => {
    const handler = apiRoute(async () => new Response("x", { headers: { "Cache-Control": "private, max-age=60" } }));

    const response = await handler(post(null), routeContext);

    expect(response.headers.get("cache-control")).toBe("private, max-age=60");
    expect(response.headers.get("pragma")).toBeNull();
    expect(response.headers.get("expires")).toBeNull();
  });

  it("renders ApiError as Problem Details with the request path as instance", async () => {
    const handler = apiRoute(async () => {
      throw new ApiError(409, "PLAN_LIMIT_ACTIVE_HABITS", "Limite atingido.", { limit: 1 });
    });

    const response = await handler(post(null), routeContext);

    expect(response.status).toBe(409);
    expect(response.headers.get("content-type")).toBe("application/problem+json");
    expect(response.headers.get("x-request-id")).toMatch(UUID_PATTERN);
    expect(await response.json()).toMatchObject({
      instance: "/api/v1/echo",
      code: "PLAN_LIMIT_ACTIVE_HABITS",
      limit: 1,
    });
  });

  it("hides unexpected errors behind INTERNAL_ERROR and logs without the database detail", async () => {
    const log = vi.spyOn(console, "error").mockImplementation(() => {});
    const databaseError = Object.assign(new Error('invalid input syntax for type uuid: "secret@example.com"'), {
      name: "PostgresError",
      code: "22P02",
      severity: "ERROR",
      detail: "Key (email)=(secret@example.com) already exists.",
    });
    const handler = apiRoute(async () => {
      throw databaseError;
    });

    const response = await handler(post(null), routeContext);
    const body = await response.text();

    expect(response.status).toBe(500);
    expect(JSON.parse(body)).toMatchObject({ code: "INTERNAL_ERROR", detail: "Ocorreu um erro interno. Tente novamente mais tarde." });
    expect(body).not.toContain("secret@example.com");
    expect(body).not.toContain("22P02");
    const logged = log.mock.calls.flat().join(" ");
    expect(logged).toContain("SQLSTATE 22P02");
    expect(logged).toContain(response.headers.get("x-request-id"));
    expect(logged).not.toContain("secret@example.com");
  });

  it("never logs the SQL parameters of a Drizzle-wrapped database error", async () => {
    const log = vi.spyOn(console, "error").mockImplementation(() => {});
    const driverError = Object.assign(new Error("duplicate key value violates unique constraint"), {
      name: "PostgresError",
      code: "23505",
      severity: "ERROR",
    });
    const wrapped = new DrizzleQueryError(
      'insert into "app"."user_account" ("email", "password_hash") values ($1, $2)',
      ["ana@example.com", "$2a$12$hash"],
      driverError,
    );
    const handler = apiRoute(async () => {
      throw wrapped;
    });

    const response = await handler(post(null), routeContext);

    expect(response.status).toBe(500);
    const logged = log.mock.calls.flat().join(" ");
    expect(logged).toContain("SQLSTATE 23505");
    expect(logged).toContain("DrizzleQueryError <- PostgresError");
    expect(logged).not.toContain("ana@example.com");
    expect(logged).not.toContain("$2a$12$hash");
    expect(logged).not.toContain("user_account");
  });

  it("maps schema failures to VALIDATION_FAILED with field names only", async () => {
    const response = await echo(post(JSON.stringify({ name: "" })), routeContext);

    expect(response.status).toBe(400);
    expect(await response.json()).toMatchObject({ code: "VALIDATION_FAILED", fields: ["name"] });
  });

  it("maps malformed JSON to HTTP_400", async () => {
    const response = await echo(post("{not json"), routeContext);

    expect(response.status).toBe(400);
    expect(await response.json()).toMatchObject({ code: "HTTP_400", title: "Bad Request" });
  });

  it("rejects a non-JSON content type with HTTP_415", async () => {
    const response = await echo(post("name=x", { "content-type": "application/x-www-form-urlencoded" }), routeContext);

    expect(response.status).toBe(415);
    expect(await response.json()).toMatchObject({ code: "HTTP_415" });
  });

  it("rejects a body over 64 KB declared by Content-Length before reading it", async () => {
    const response = await echo(
      post(JSON.stringify({ name: "x".repeat(MAX_BODY_BYTES) }), {
        "content-type": "application/json",
        "content-length": String(MAX_BODY_BYTES + 20),
      }),
      routeContext,
    );

    expect(response.status).toBe(413);
    expect(await response.json()).toMatchObject({ code: "HTTP_413" });
  });

  it("rejects a streamed body over 64 KB without Content-Length", async () => {
    const chunk = new TextEncoder().encode("x".repeat(16 * 1024));
    let sent = 0;
    const stream = new ReadableStream<Uint8Array>({
      pull(controller) {
        if (sent >= 10) {
          controller.close();
          return;
        }
        sent += 1;
        controller.enqueue(chunk);
      },
    });

    const response = await echo(post(stream), routeContext);

    expect(response.status).toBe(413);
    expect(sent).toBeLessThan(10);
  });

  it("accepts a body of exactly 64 KB", async () => {
    const prefix = '{"name":"a","pad":"';
    const suffix = '"}';
    const body = prefix + "x".repeat(MAX_BODY_BYTES - prefix.length - suffix.length) + suffix;

    const response = await echo(post(body), routeContext);

    expect(response.status).toBe(200);
  });

  it("answers HTTP_400 for JSON that cannot be bound and VALIDATION_FAILED for broken rules", async () => {
    const typed = apiRoute(async ({ readJson }) =>
      Response.json(await readJson(z.object({ name: z.string().min(1), kind: z.enum(["A", "B"]).nullish() }))),
    );
    for (const body of ['{"name":{}}', '{"name":["x"]}', '{"name":"x","kind":"C"}', "[]", '"text"', "null"]) {
      const response = await typed(post(body), routeContext);
      expect(await response.json(), body).toMatchObject({ code: "HTTP_400" });
    }
    for (const body of ["{}", '{"name":null}', '{"name":""}']) {
      const response = await typed(post(body), routeContext);
      expect(await response.json(), body).toMatchObject({ code: "VALIDATION_FAILED", fields: ["name"] });
    }
    const ok = await typed(post('{"name":"x","kind":null,"unknown":1}'), routeContext);
    expect(await ok.json()).toEqual({ name: "x", kind: null });
  });

  it("reads an optional body as null when it is missing or empty", async () => {
    const optional = apiRoute(async ({ readOptionalJson }) =>
      Response.json({ body: await readOptionalJson(z.object({ token: z.string().max(3).nullish() })) }),
    );

    expect(await (await optional(post(null, {}), routeContext)).json()).toEqual({ body: null });
    expect(await (await optional(post("", { "content-type": "application/json" }), routeContext)).json()).toEqual({ body: null });
    expect(await (await optional(post("null"), routeContext)).json()).toEqual({ body: null });
    expect(await (await optional(post('{"token":"abc"}'), routeContext)).json()).toEqual({ body: { token: "abc" } });
    expect((await optional(post('{"token":"abcd"}'), routeContext)).status).toBe(400);
    expect((await optional(post('{"token":"a"}', { "content-type": "text/plain" }), routeContext)).status).toBe(415);
  });
});
