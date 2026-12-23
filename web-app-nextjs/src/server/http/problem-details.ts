import type { z } from "zod";

/**
 * Problem Details (RFC 9457) in the same shape and field order the Spring API
 * emits: `detail`, `instance` (the request path), `status`, `title`, then a
 * stable `code` and any extra properties at the top level. Like Spring, `type`
 * is omitted: RFC 9457 reads a missing `type` as `about:blank`.
 */
export interface ProblemDetails {
  detail: string;
  instance: string;
  status: number;
  title: string;
  code: string;
  [property: string]: unknown;
}

export const PROBLEM_CONTENT_TYPE = "application/problem+json";

export const API_ERROR_TITLE = "Não foi possível concluir a solicitação.";
export const VALIDATION_FAILED = "VALIDATION_FAILED";
export const INTERNAL_ERROR = "INTERNAL_ERROR";

/** Reason phrases used by Spring as the title of framework errors (`HTTP_<status>`). */
const REASON_PHRASES: Record<number, string> = {
  400: "Bad Request",
  404: "Not Found",
  405: "Method Not Allowed",
  413: "Content Too Large",
  415: "Unsupported Media Type",
};

/** Properties that extra values can never override. */
const RESERVED = new Set(["type", "title", "status", "detail", "instance", "code"]);

export interface ProblemInit {
  status: number;
  title: string;
  detail: string;
  code: string;
  instance: string;
  properties?: Readonly<Record<string, unknown>>;
}

export function problemDetails(init: ProblemInit): ProblemDetails {
  const problem: ProblemDetails = {
    detail: init.detail,
    instance: init.instance,
    status: init.status,
    title: init.title,
    code: init.code,
  };
  for (const [key, value] of Object.entries(init.properties ?? {})) {
    if (!RESERVED.has(key)) {
      problem[key] = value;
    }
  }
  return problem;
}

export function problemResponse(problem: ProblemDetails, headers?: HeadersInit): Response {
  const responseHeaders = new Headers(headers);
  responseHeaders.set("Content-Type", PROBLEM_CONTENT_TYPE);
  return new Response(JSON.stringify(problem), { status: problem.status, headers: responseHeaders });
}

/** Framework-level error (bad JSON, unknown route, body too large...), coded `HTTP_<status>` like Spring. */
export function httpProblem(status: number, detail: string, instance: string): ProblemDetails {
  return problemDetails({
    status,
    title: REASON_PHRASES[status] ?? "Error",
    detail,
    code: `HTTP_${status}`,
    instance,
  });
}

export function internalErrorProblem(instance: string): ProblemDetails {
  return problemDetails({
    status: 500,
    title: "Erro interno.",
    detail: "Ocorreu um erro interno. Tente novamente mais tarde.",
    code: INTERNAL_ERROR,
    instance,
  });
}

/**
 * `VALIDATION_FAILED` with the distinct names of the invalid fields, as the
 * Spring handler does. Rejected values are never included: they may contain
 * passwords or e-mails.
 */
export function validationProblem(error: z.ZodError, instance: string): ProblemDetails {
  return problemDetails({
    status: 400,
    title: API_ERROR_TITLE,
    detail: "Os dados enviados são inválidos.",
    code: VALIDATION_FAILED,
    instance,
    properties: { fields: invalidFields(error) },
  });
}

/** Converts Zod paths to Spring field paths: `items[0].name`. */
export function invalidFields(error: z.ZodError): string[] {
  const fields = error.issues.map((issue) =>
    issue.path.reduce<string>((path, segment) => {
      if (typeof segment === "number") {
        return `${path}[${segment}]`;
      }
      const name = String(segment);
      return path === "" ? name : `${path}.${name}`;
    }, ""),
  );
  return [...new Set(fields)];
}
