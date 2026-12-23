import { createHash, createHmac } from "node:crypto";
import bcrypt from "bcryptjs";
import { describe, expect, it } from "vitest";
import { accessTokenKey, issueAccessToken, verifyAccessToken } from "./access-token";
import { hashPassword, verifyAgainstDummyHash, verifyPassword } from "./password-hasher";
import { clearRefreshCookie, readRefreshCookie, refreshCookie } from "./refresh-cookie";
import { hashRefreshToken, newRefreshToken } from "./refresh-token";

const SECRET = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
const key = accessTokenKey(SECRET);
const ACCOUNT = "6f1c2d3e-4b5a-4978-8a6b-5c4d3e2f1a0b";

function base64url(value: Buffer | string): string {
  return Buffer.from(value).toString("base64url");
}

/** A token built the way Spring's AccessTokenService builds it. */
function springToken(claims: Record<string, unknown>, header: Record<string, unknown> = { typ: "JWT", alg: "HS256" }): string {
  const content = `${base64url(JSON.stringify(header))}.${base64url(JSON.stringify(claims))}`;
  const signature = createHmac("sha256", Buffer.from(SECRET, "base64")).update(content).digest();
  return `${content}.${base64url(signature)}`;
}

const now = () => Math.floor(Date.now() / 1000);

describe("access tokens", () => {
  it("round-trip with Spring's claims and header", async () => {
    const issued = await issueAccessToken(key, ACCOUNT);
    const [header, payload] = issued.value.split(".").slice(0, 2).map((part) => JSON.parse(Buffer.from(part, "base64url").toString()));

    expect(header).toEqual({ alg: "HS256", typ: "JWT" });
    expect(Object.keys(payload).sort()).toEqual(["exp", "iat", "iss", "jti", "sub"]);
    expect(payload).toMatchObject({ iss: "pequenos-passos-api", sub: ACCOUNT });
    expect(payload.exp - payload.iat).toBe(900);
    expect(await verifyAccessToken(key, issued.value)).toBe(ACCOUNT);
  });

  it("accept a token signed by Spring with the same secret", async () => {
    const token = springToken({ iss: "pequenos-passos-api", sub: ACCOUNT, iat: now(), exp: now() + 900, jti: "x" });

    expect(await verifyAccessToken(key, token)).toBe(ACCOUNT);
  });

  it("reject other algorithms, issuers, types, expired tokens and bad subjects", async () => {
    const claims = { iss: "pequenos-passos-api", sub: ACCOUNT, iat: now(), exp: now() + 900 };
    const unsigned = `${base64url(JSON.stringify({ alg: "none", typ: "JWT" }))}.${base64url(JSON.stringify(claims))}.`;

    expect(await verifyAccessToken(key, unsigned)).toBeNull();
    expect(await verifyAccessToken(key, springToken(claims, { alg: "HS512", typ: "JWT" }))).toBeNull();
    expect(await verifyAccessToken(key, springToken(claims, { alg: "HS256" }))).toBeNull();
    expect(await verifyAccessToken(key, springToken({ ...claims, iss: "other" }))).toBeNull();
    expect(await verifyAccessToken(key, springToken({ ...claims, exp: now() }))).toBeNull();
    expect(await verifyAccessToken(key, springToken({ ...claims, exp: undefined }))).toBeNull();
    expect(await verifyAccessToken(key, springToken({ ...claims, sub: "not-a-uuid" }))).toBeNull();
    expect(await verifyAccessToken(accessTokenKey(Buffer.alloc(32, 1).toString("base64")), springToken(claims))).toBeNull();
    expect(await verifyAccessToken(key, "garbage")).toBeNull();
  });
});

describe("refresh tokens", () => {
  it("are 32 random bytes in Base64url, stored as SHA-256 hex", () => {
    const token = newRefreshToken();

    expect(token).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(newRefreshToken()).not.toBe(token);
    expect(hashRefreshToken(token)).toBe(createHash("sha256").update(token).digest("hex"));
  });

  it("travel in Spring's cookie", () => {
    const now = new Date("2026-01-01T00:00:00Z");

    expect(refreshCookie("abc", true, now)).toBe(
      "refresh_token=abc; Path=/api/v1/auth; Max-Age=2592000; Expires=Sat, 31 Jan 2026 00:00:00 GMT; Secure; HttpOnly; SameSite=Strict",
    );
    expect(clearRefreshCookie(false)).toBe(
      "refresh_token=; Path=/api/v1/auth; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; HttpOnly; SameSite=Strict",
    );
    expect(() => refreshCookie("a;b", true)).toThrow();
  });

  it("are read from the Cookie header", () => {
    const request = (cookie?: string) => new Request("http://localhost/", cookie ? { headers: { cookie } } : {});

    expect(readRefreshCookie(request("a=1; refresh_token=abc; b=2"))).toBe("abc");
    expect(readRefreshCookie(request("refresh_token="))).toBe("");
    expect(readRefreshCookie(request("other=1"))).toBeNull();
    expect(readRefreshCookie(request())).toBeNull();
  });
});

describe("passwords", () => {
  // Produced by Spring Security's BCryptPasswordEncoder(10) for "SufficientPass123".
  const SPRING_HASH = "$2a$10$Y1olCgVSjGpyWIevgGCNN.TR1OKwjcsermW1EgMAE1IUWWOFBvn52";

  it("verify a hash produced by Spring", async () => {
    expect(await verifyPassword("SufficientPass123", SPRING_HASH)).toBe(true);
    expect(await verifyPassword("SufficientPass124", SPRING_HASH)).toBe(false);
    expect(await verifyPassword("SufficientPass123", "not a hash")).toBe(false);
  });

  it("are hashed with Spring's prefix and strength", async () => {
    const hash = await hashPassword("SufficientPass123");

    expect(hash).toMatch(/^\$2a\$12\$[./0-9A-Za-z]{53}$/);
    expect(bcrypt.getRounds(hash)).toBe(12);
    expect(await verifyPassword("SufficientPass123", hash)).toBe(true);
  });

  it("spend a hash check for unknown accounts", async () => {
    expect(await verifyAgainstDummyHash("anything")).toBe(false);
  });
});
