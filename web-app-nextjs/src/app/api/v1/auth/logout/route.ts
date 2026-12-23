import { readRefreshCookie, REFRESH_REQUEST_HEADER } from "@/server/auth/refresh-cookie";
import { refreshRequest } from "@/server/auth/request-schemas";
import { clearedRefreshCookieHeaders, noContent } from "@/server/auth/session-response";
import { getServerEnv } from "@/server/env";
import { ApiError } from "@/server/http/api-error";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { logout } from "@/server/services/auth-service";
import { authDependencies } from "@/server/services/auth-dependencies";

/** Revokes the refresh token from the cookie (WEB, with `X-Refresh-Request: true`) or from the body (ANDROID). */
export const POST = apiRoute(async ({ request, readOptionalJson }) => {
  const body = await readOptionalJson(refreshRequest);
  const cookie = readRefreshCookie(request);
  const browser = cookie !== null;
  if (browser && request.headers.get(REFRESH_REQUEST_HEADER) !== "true") {
    throw new ApiError(403, "CSRF_VALIDATION_FAILED", "A solicitação de saída não pôde ser validada.");
  }
  await logout(authDependencies(), browser ? cookie : body?.refreshToken);
  return noContent(browser ? clearedRefreshCookieHeaders(getServerEnv().SECURE_COOKIES) : undefined);
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
