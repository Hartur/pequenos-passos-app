import { requireAccount } from "@/server/auth/require-account";
import { httpProblem, problemResponse } from "@/server/http/problem-details";
import { apiRoute } from "@/server/http/route";

/**
 * Unknown API routes answer with Problem Details `HTTP_404`, like Spring,
 * instead of the HTML page. In Spring every path outside the public auth
 * endpoints needs authentication first, so without a valid token the answer
 * is the bodiless 401.
 */
const notFound = apiRoute(async ({ request, path }) => {
  await requireAccount(request);
  return problemResponse(httpProblem(404, "Nenhum recurso encontrado para este caminho.", path));
});

export { notFound as GET, notFound as POST, notFound as PUT, notFound as PATCH, notFound as DELETE };
