import type { ApiProblem } from "./models";

/** `code` que a API usa quando a escolha do hábito ativo está pendente. */
export const ACTIVE_HABIT_CHOICE_REQUIRED = "ACTIVE_HABIT_CHOICE_REQUIRED";

/**
 * Falha de uma chamada à API. `status` é 0 quando não houve resposta (sem conexão, por exemplo).
 * `code` e `detail` vêm do Problem Details, quando a resposta tem um.
 */
export class ApiRequestError extends Error {
  readonly status: number;
  readonly code: string | undefined;
  readonly detail: string | undefined;
  readonly problem: ApiProblem | undefined;

  constructor(status: number, problem?: ApiProblem) {
    super(problem?.detail || problem?.title || (status ? `HTTP ${status}` : "Sem resposta da API"));
    this.name = "ApiRequestError";
    this.status = status;
    this.problem = problem;
    this.code = typeof problem?.code === "string" ? problem.code : undefined;
    this.detail = typeof problem?.detail === "string" && problem.detail.trim() ? problem.detail : undefined;
  }
}

/** Mensagem para a pessoa: o `detail` da API ou o texto próprio da tela, como na web Angular. */
export function errorMessage(error: unknown, fallback: string): string {
  return error instanceof ApiRequestError && error.detail ? error.detail : fallback;
}

/** Verdadeiro quando o erro é da API com o status e, se informado, o `code` indicados. */
export function isApiError(error: unknown, status: number, code?: string): error is ApiRequestError {
  return error instanceof ApiRequestError && error.status === status && (code === undefined || error.code === code);
}

/** Lê o corpo Problem Details de uma resposta de erro; corpos vazios ou que não são JSON viram `undefined`. */
export async function readProblem(response: Response): Promise<ApiProblem | undefined> {
  const type = response.headers.get("content-type") ?? "";
  if (!type.includes("json")) return undefined;
  try {
    const body: unknown = await response.json();
    return body && typeof body === "object" && !Array.isArray(body) ? (body as ApiProblem) : undefined;
  } catch {
    return undefined;
  }
}
