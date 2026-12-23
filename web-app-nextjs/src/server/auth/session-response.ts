import "server-only";
import { dateToInstantJson } from "@/server/http/instant";
import type { SessionTokens } from "@/server/services/auth-service";
import { clearRefreshCookie, refreshCookie } from "./refresh-cookie";

export type ClientType = "WEB" | "ANDROID";

/**
 * Clients from a browser always get the WEB session: browsers send `Origin`
 * on these POSTs, and page script must never opt into a refresh token in the
 * body. Without `Origin`, the requested type applies (WEB by default).
 */
export function resolveClientType(requested: ClientType | null | undefined, request: Request): ClientType {
  const origin = request.headers.get("origin");
  if (origin !== null && origin.trim() !== "") {
    return "WEB";
  }
  return requested ?? "WEB";
}

/**
 * Body of login and refresh, like Spring's SessionResponse. WEB receives the
 * refresh token only in the HttpOnly cookie (`refreshToken: null` in the body);
 * ANDROID receives it in the body and no cookie.
 */
export function sessionResponse(clientType: ClientType, tokens: SessionTokens, secureCookies: boolean): Response {
  const headers = new Headers();
  let bodyRefreshToken: string | null = tokens.refreshToken;
  if (clientType === "WEB") {
    headers.append("Set-Cookie", refreshCookie(tokens.refreshToken, secureCookies));
    bodyRefreshToken = null;
  }
  return Response.json(
    {
      accessToken: tokens.accessToken,
      accessTokenExpiresAt: dateToInstantJson(tokens.accessTokenExpiresAt),
      refreshToken: bodyRefreshToken,
    },
    { status: 200, headers },
  );
}

export function noContent(headers?: HeadersInit): Response {
  return new Response(null, { status: 204, headers });
}

export function clearedRefreshCookieHeaders(secureCookies: boolean): Headers {
  const headers = new Headers();
  headers.append("Set-Cookie", clearRefreshCookie(secureCookies));
  return headers;
}
