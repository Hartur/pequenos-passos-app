import "server-only";
import { REFRESH_TOKEN_SECONDS } from "./refresh-token";

/** Same cookie as Spring's AuthController: name, path, lifetime and attributes. */
export const REFRESH_COOKIE_NAME = "refresh_token";
export const REFRESH_COOKIE_PATH = "/api/v1/auth";
export const REFRESH_REQUEST_HEADER = "X-Refresh-Request";

/** Refresh tokens are Base64url; anything else in the cookie is ignored as malformed. */
const TOKEN_VALUE = /^[A-Za-z0-9_-]*$/;

export function refreshCookie(token: string, secure: boolean, now: Date = new Date()): string {
  if (!TOKEN_VALUE.test(token)) {
    throw new Error("Refresh token is not Base64url");
  }
  const expires = new Date(now.getTime() + REFRESH_TOKEN_SECONDS * 1000);
  return serialize(token, REFRESH_TOKEN_SECONDS, expires, secure);
}

export function clearRefreshCookie(secure: boolean): string {
  return serialize("", 0, new Date(0), secure);
}

function serialize(value: string, maxAge: number, expires: Date, secure: boolean): string {
  const attributes = [
    `${REFRESH_COOKIE_NAME}=${value}`,
    `Path=${REFRESH_COOKIE_PATH}`,
    `Max-Age=${maxAge}`,
    `Expires=${expires.toUTCString()}`,
  ];
  if (secure) {
    attributes.push("Secure");
  }
  attributes.push("HttpOnly", "SameSite=Strict");
  return attributes.join("; ");
}

/**
 * The `refresh_token` cookie of the request, or `null` when absent. Read from
 * the `Cookie` header so it works the same inside and outside Next's request
 * scope. Like Spring's `@CookieValue`, the first occurrence wins.
 */
export function readRefreshCookie(request: Request): string | null {
  const header = request.headers.get("cookie");
  if (header === null) {
    return null;
  }
  for (const pair of header.split(";")) {
    const separator = pair.indexOf("=");
    if (separator === -1) {
      continue;
    }
    if (pair.slice(0, separator).trim() === REFRESH_COOKIE_NAME) {
      return pair.slice(separator + 1).trim();
    }
  }
  return null;
}
