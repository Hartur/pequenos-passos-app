import { readRefreshCookie, REFRESH_REQUEST_HEADER } from "@/server/auth/refresh-cookie";
import { refreshRequest } from "@/server/auth/request-schemas";
import { sessionResponse } from "@/server/auth/session-response";
import { getServerEnv } from "@/server/env";
import { ApiError } from "@/server/http/api-error";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { refresh } from "@/server/services/auth-service";
import { authDependencies } from "@/server/services/auth-dependencies";

/**
 * The cookie decides the mode: with `refresh_token` it is a browser (WEB)
 * refresh, which also needs `X-Refresh-Request: true` against CSRF; without
 * it, the token comes in the body (ANDROID).
 */
export const POST = apiRoute(async ({ request, readOptionalJson }) => {
  const body = await readOptionalJson(refreshRequest);
  const cookie = readRefreshCookie(request);
  const browser = cookie !== null;
  if (browser && request.headers.get(REFRESH_REQUEST_HEADER) !== "true") {
    throw new ApiError(403, "CSRF_VALIDATION_FAILED", "A solicitação de renovação não pôde ser validada.");
  }
  const tokens = await refresh(authDependencies(), browser ? cookie : body?.refreshToken);
  return sessionResponse(browser ? "WEB" : "ANDROID", tokens, getServerEnv().SECURE_COOKIES);
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
