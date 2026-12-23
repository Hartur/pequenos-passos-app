import { httpProblem, problemResponse } from "./problem-details";
import { apiRoute, type ApiContext } from "./route";

const METHODS = ["GET", "POST", "PUT", "PATCH", "DELETE"] as const;
type Method = (typeof METHODS)[number];

/**
 * Handlers answering `HTTP_405` Problem Details with an `Allow` header, like
 * Spring, for the methods a route file does not implement. `before` runs
 * first: protected routes pass `requireAccount`, because in Spring the
 * authentication filter answers before the method is checked.
 *
 * Usage: `export const { PATCH, DELETE } = methodNotAllowed(["GET", "POST"]);`
 */
export function methodNotAllowed(
  allowed: readonly Method[],
  before?: (context: ApiContext<unknown>) => Promise<unknown>,
): Record<Method, ReturnType<typeof apiRoute>> {
  const handler = apiRoute(async (context) => {
    await before?.(context);
    return problemResponse(
      httpProblem(405, `Method '${context.request.method}' is not supported.`, context.path),
      { Allow: allowed.join(", ") },
    );
  });
  return Object.fromEntries(METHODS.map((method) => [method, handler])) as Record<Method, typeof handler>;
}
