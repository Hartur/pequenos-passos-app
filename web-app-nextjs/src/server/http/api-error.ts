import { API_ERROR_TITLE, problemDetails, type ProblemDetails } from "./problem-details";

/**
 * Expected business error, the counterpart of the Spring `ApiException`.
 * Rendered as Problem Details with the given status, `code`, `detail` and
 * extra properties (for example the plan limits).
 */
export class ApiError extends Error {
  readonly properties: Readonly<Record<string, unknown>>;

  constructor(
    readonly status: number,
    readonly code: string,
    detail: string,
    properties: Record<string, unknown> = {},
  ) {
    super(detail);
    this.name = "ApiError";
    this.properties = Object.freeze({ ...properties });
  }

  toProblem(instance: string): ProblemDetails {
    return problemDetails({
      status: this.status,
      title: API_ERROR_TITLE,
      detail: this.message,
      code: this.code,
      instance,
      properties: this.properties,
    });
  }
}

/**
 * Error answered with a fixed response instead of Problem Details, for the
 * few cases where Spring does not send a body (the 401 of its authentication
 * entry point, for example).
 */
export class ResponseError extends Error {
  constructor(private readonly build: () => Response) {
    super("Request answered with a fixed response");
    this.name = "ResponseError";
  }

  toResponse(): Response {
    return this.build();
  }
}
