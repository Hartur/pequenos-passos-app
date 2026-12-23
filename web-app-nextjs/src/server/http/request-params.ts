import { parseLocalDate, type LocalDate } from "@/domain/time/local-date";
import { isUuid } from "./json-values";
import { httpProblem } from "./problem-details";
import { ProblemError } from "./request-body";

/**
 * Route parameters and query strings as Spring binds them: a value that
 * cannot be converted, or a missing required parameter, is a framework error
 * (`HTTP_400`), not a `VALIDATION_FAILED`.
 */

function conversionFailed(name: string, value: string, instance: string): ProblemError {
  return new ProblemError(httpProblem(400, `Failed to convert '${name}' with value: '${value}'`, instance));
}

/** A `@PathVariable UUID`, lowercased. */
export function pathUuid(value: string | undefined, name: string, instance: string): string {
  const text = value ?? "";
  if (!isUuid(text)) {
    throw conversionFailed(name, text, instance);
  }
  return text.toLowerCase();
}

/** A required `@RequestParam @DateTimeFormat(iso = DATE) LocalDate`. */
export function requiredQueryDate(url: URL, name: string, instance: string): LocalDate {
  const value = url.searchParams.get(name);
  if (value === null || value.trim() === "") {
    throw new ProblemError(httpProblem(400, `Required parameter '${name}' is not present.`, instance));
  }
  const date = parseLocalDate(value.trim());
  if (date === null) {
    throw conversionFailed(name, value, instance);
  }
  return date;
}
