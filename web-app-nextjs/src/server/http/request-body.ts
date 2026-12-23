import type { z } from "zod";
import { httpProblem, validationProblem, type ProblemDetails } from "./problem-details";

/** Body size limit from section 11 of the API specification. */
export const MAX_BODY_BYTES = 64 * 1024;

/** A request that cannot be handled; carries the Problem Details to return. */
export class ProblemError extends Error {
  constructor(readonly problem: ProblemDetails) {
    super(problem.detail);
    this.name = "ProblemError";
  }
}

const READ_FAILED = "Failed to read request";

/**
 * Reads a JSON body with at most `maxBytes`, counting the bytes actually
 * received (so a missing or false `Content-Length` and chunked bodies are
 * also limited) before any parsing, and validates it with the schema.
 */
export async function readJsonBody<T>(
  request: Request,
  schema: z.ZodType<T>,
  instance: string,
  maxBytes: number = MAX_BODY_BYTES,
): Promise<T> {
  if (!isJsonContentType(request.headers.get("content-type"))) {
    throw new ProblemError(httpProblem(415, "Content-Type is not supported.", instance));
  }
  rejectDeclaredOversize(request, maxBytes, instance);
  const bytes = await readLimited(request, maxBytes, instance);
  return parseAndValidate(bytes, schema, instance);
}

/**
 * Like `readJsonBody`, for bodies Spring declares `@RequestBody(required = false)`:
 * a missing or empty body (or the JSON `null`) yields `null`. A non-empty body
 * still needs a JSON content type, the size limit and the schema.
 */
export async function readOptionalJsonBody<T>(
  request: Request,
  schema: z.ZodType<T>,
  instance: string,
  maxBytes: number = MAX_BODY_BYTES,
): Promise<T | null> {
  rejectDeclaredOversize(request, maxBytes, instance);
  if (request.body === null) {
    return null;
  }
  const bytes = await readLimited(request, maxBytes, instance);
  if (bytes.byteLength === 0) {
    return null;
  }
  if (!isJsonContentType(request.headers.get("content-type"))) {
    throw new ProblemError(httpProblem(415, "Content-Type is not supported.", instance));
  }
  return parseAndValidate(bytes, schema.nullable(), instance);
}

function rejectDeclaredOversize(request: Request, maxBytes: number, instance: string): void {
  const declaredLength = Number(request.headers.get("content-length"));
  if (Number.isFinite(declaredLength) && declaredLength > maxBytes) {
    throw new ProblemError(tooLarge(maxBytes, instance));
  }
}

function parseAndValidate<T>(bytes: Uint8Array, schema: z.ZodType<T>, instance: string): T {
  let text: string;
  try {
    text = new TextDecoder("utf-8", { fatal: true }).decode(bytes);
  } catch {
    throw new ProblemError(httpProblem(400, READ_FAILED, instance));
  }

  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    throw new ProblemError(httpProblem(400, READ_FAILED, instance));
  }

  const result = schema.safeParse(value);
  if (!result.success) {
    if (isUnreadable(result.error, value)) {
      throw new ProblemError(httpProblem(400, READ_FAILED, instance));
    }
    throw new ProblemError(validationProblem(result.error, instance));
  }
  return result.data;
}

/**
 * Tells JSON that Jackson could not bind (Spring answers `HTTP_400`) from
 * values that bind but break a rule (Spring answers `VALIDATION_FAILED`).
 * Unbindable: a body that is not an object, a present value of the wrong JSON
 * type (an object where text is expected, for example) and an unknown enum
 * constant. A missing or `null` field binds to `null`, so it is a rule failure.
 */
function isUnreadable(error: z.ZodError, body: unknown): boolean {
  return error.issues.some((issue) => {
    if (issue.path.length === 0) {
      return true;
    }
    if (issue.code !== "invalid_type" && issue.code !== "invalid_value") {
      return false;
    }
    const received = valueAt(body, issue.path);
    return received !== undefined && received !== null;
  });
}

function valueAt(value: unknown, path: readonly PropertyKey[]): unknown {
  let current = value;
  for (const segment of path) {
    if (current === null || typeof current !== "object") {
      return undefined;
    }
    current = (current as Record<PropertyKey, unknown>)[segment];
  }
  return current;
}

function isJsonContentType(contentType: string | null): boolean {
  if (contentType === null) {
    return false;
  }
  const mediaType = contentType.split(";")[0].trim().toLowerCase();
  return mediaType === "application/json" || /^application\/[a-z0-9.+-]+\+json$/.test(mediaType);
}

async function readLimited(request: Request, maxBytes: number, instance: string): Promise<Uint8Array> {
  if (request.body === null) {
    throw new ProblemError(httpProblem(400, READ_FAILED, instance));
  }
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) {
      break;
    }
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel().catch(() => {});
      throw new ProblemError(tooLarge(maxBytes, instance));
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return bytes;
}

function tooLarge(maxBytes: number, instance: string): ProblemDetails {
  return httpProblem(413, `O corpo da requisição excede o limite de ${maxBytes / 1024} KB.`, instance);
}
