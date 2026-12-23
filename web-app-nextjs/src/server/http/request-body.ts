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
  const declaredLength = Number(request.headers.get("content-length"));
  if (Number.isFinite(declaredLength) && declaredLength > maxBytes) {
    throw new ProblemError(tooLarge(maxBytes, instance));
  }

  const bytes = await readLimited(request, maxBytes, instance);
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
    throw new ProblemError(validationProblem(result.error, instance));
  }
  return result.data;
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
