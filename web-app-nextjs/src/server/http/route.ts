import "server-only";
import { randomUUID } from "node:crypto";
import { connection } from "next/server";
import type { z } from "zod";
import { ApiError, ResponseError } from "./api-error";
import { internalErrorProblem, problemResponse, validationProblem } from "./problem-details";
import { ProblemError, readJsonBody, readOptionalJsonBody } from "./request-body";

export const REQUEST_ID_HEADER = "X-Request-Id";

/**
 * The cache headers Spring Security writes on every response, so that no
 * browser or proxy keeps personal data. Like its `CacheControlHeadersWriter`,
 * they are skipped when the handler already set one of them.
 */
const NO_CACHE_HEADERS: Readonly<Record<string, string>> = {
  "Cache-Control": "no-cache, no-store, max-age=0, must-revalidate",
  Pragma: "no-cache",
  Expires: "0",
};

export interface ApiContext<Params> {
  request: Request;
  /** Route parameters, still unvalidated: validate them with `parse`. */
  params: Promise<Params>;
  /** Identifier returned in `X-Request-Id` and written in the error logs. */
  requestId: string;
  /** Request path, used as the Problem Details `instance`. */
  path: string;
  /** Reads the JSON body (64 KB limit) and validates it; invalid bodies become Problem Details. */
  readJson<T>(schema: z.ZodType<T>): Promise<T>;
  /** Like `readJson` for an optional body (`@RequestBody(required = false)`): no body yields `null`. */
  readOptionalJson<T>(schema: z.ZodType<T>): Promise<T | null>;
  /** Validates a value (query, route parameters...) and fails with `VALIDATION_FAILED`. */
  parse<T>(schema: z.ZodType<T>, value: unknown): T;
}

type RouteContext<Params> = { params: Promise<Params> };

/**
 * Wraps a route handler: every response gets a fresh `X-Request-Id` and the
 * no-cache headers of Spring Security (`401`, `405` and errors included), expected
 * errors become Problem Details like the Spring API, and unexpected errors
 * become `INTERNAL_ERROR` without stack traces or SQL in the response.
 */
export function apiRoute<Params = unknown>(
  handler: (context: ApiContext<Params>) => Promise<Response>,
) {
  return async (request: Request, routeContext: RouteContext<Params>): Promise<Response> => {
    // Route handlers depend on the request: never prerender them at build time.
    await connection();

    const requestId = randomUUID();
    const path = new URL(request.url).pathname;
    const context: ApiContext<Params> = {
      request,
      params: routeContext.params,
      requestId,
      path,
      readJson: (schema) => readJsonBody(request, schema, path),
      readOptionalJson: (schema) => readOptionalJsonBody(request, schema, path),
      parse: (schema, value) => {
        const result = schema.safeParse(value);
        if (!result.success) {
          throw new ProblemError(validationProblem(result.error, path));
        }
        return result.data;
      },
    };

    let response: Response;
    try {
      response = await handler(context);
    } catch (error) {
      response = errorResponse(error, path, requestId);
    }
    return withApiHeaders(response, requestId);
  };
}

function errorResponse(error: unknown, path: string, requestId: string): Response {
  if (error instanceof ApiError) {
    return problemResponse(error.toProblem(path));
  }
  if (error instanceof ProblemError) {
    return problemResponse(error.problem);
  }
  if (error instanceof ResponseError) {
    return error.toResponse();
  }
  logUnexpected(error, requestId);
  return problemResponse(internalErrorProblem(path));
}

function logUnexpected(error: unknown, requestId: string): void {
  console.error(`[requestId=${requestId}] Unexpected error while handling request: ${describeErrorForLog(error)}`);
}

/**
 * Describes an error for the logs without request bodies, headers or tokens.
 * Database errors are reduced to their class, SQLSTATE and stack frames:
 * Drizzle wraps driver errors in `DrizzleQueryError`, whose message carries
 * the SQL and its parameters (e-mails, hashes), and PostgreSQL messages can
 * quote input values. Also used by the scheduled jobs.
 */
export function describeErrorForLog(error: unknown): string {
  if (!(error instanceof Error)) {
    return "non-error value thrown";
  }
  const chain = causeChain(error);
  const databaseError = chain.find(isPostgresError);
  if (databaseError !== undefined || chain.some(isDrizzleQueryError)) {
    const names = chain.map((item) => (item.name === "Error" ? item.constructor.name : item.name)).join(" <- ");
    const sqlState = databaseError === undefined ? "unknown" : String((databaseError as Error & { code?: unknown }).code);
    return `${names} (SQLSTATE ${sqlState})\n${stackFrames(error)}`;
  }
  return error.stack ?? `${error.name}: ${error.message}`;
}

function causeChain(error: Error): Error[] {
  const chain: Error[] = [];
  for (let current: unknown = error; current instanceof Error && chain.length < 10; current = current.cause) {
    chain.push(current);
  }
  return chain;
}

function isPostgresError(error: Error): boolean {
  return typeof (error as { code?: unknown }).code === "string" && "severity" in error;
}

function isDrizzleQueryError(error: Error): boolean {
  return "query" in error && "params" in error;
}

/** Only the `at ...` lines: the first lines of a stack repeat the message, which may span several lines. */
function stackFrames(error: Error): string {
  return (error.stack ?? "")
    .split("\n")
    .filter((line) => /^\s+at /.test(line))
    .join("\n");
}

function withApiHeaders(response: Response, requestId: string): Response {
  const headers = new Headers(response.headers);
  headers.set(REQUEST_ID_HEADER, requestId);
  if (!Object.keys(NO_CACHE_HEADERS).some((name) => headers.has(name))) {
    for (const [name, value] of Object.entries(NO_CACHE_HEADERS)) {
      headers.set(name, value);
    }
  }
  return new Response(response.body, { status: response.status, statusText: response.statusText, headers });
}
