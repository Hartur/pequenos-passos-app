import { httpProblem, problemResponse } from "@/server/http/problem-details";
import { apiRoute } from "@/server/http/route";

/** Unknown API routes answer with Problem Details `HTTP_404`, like Spring, instead of the HTML page. */
const notFound = apiRoute(async ({ path }) =>
  problemResponse(httpProblem(404, "Nenhum recurso encontrado para este caminho.", path)),
);

export { notFound as GET, notFound as POST, notFound as PUT, notFound as PATCH, notFound as DELETE };
