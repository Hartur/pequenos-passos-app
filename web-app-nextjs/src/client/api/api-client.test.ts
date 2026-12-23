import { describe, expect, it, vi } from "vitest";
import { createSessionStore } from "../auth/session-store";
import { createApiClient } from "./api-client";
import { ApiRequestError, errorMessage, isApiError } from "./api-error";

type Handler = (url: string, init: RequestInit) => Response | Promise<Response>;

function json(status: number, body: unknown, type = "application/json"): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": type } });
}

function problem(status: number, code: string, detail?: string): Response {
  return json(status, { status, code, detail, title: "Erro" }, "application/problem+json");
}

function setup(handler: Handler) {
  const calls: Array<{ url: string; init: RequestInit; headers: Headers }> = [];
  const fetch = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = String(input);
    calls.push({ url, init, headers: new Headers(init.headers) });
    return handler(url, init);
  });
  const session = createSessionStore();
  const navigate = vi.fn();
  const api = createApiClient({ session, navigate, fetch: fetch as unknown as typeof globalThis.fetch });
  return { api, session, navigate, calls };
}

const session = (token: string) => json(200, { accessToken: token, accessTokenExpiresAt: "2026-12-22T00:15:00Z", refreshToken: null });

describe("createApiClient", () => {
  it("sends the in-memory token to the API, but not on session requests", async () => {
    const { api, calls } = setup((url) => (url.endsWith("/auth/login") ? session("token-1") : json(200, { id: "1" })));
    await api.login({ email: "pessoa@example.com", password: "SufficientPass123" });
    await api.profile();

    expect(calls[0].url).toBe("/api/v1/auth/login");
    expect(calls[0].headers.get("Authorization")).toBeNull();
    expect(JSON.parse(String(calls[0].init.body))).toEqual({ email: "pessoa@example.com", password: "SufficientPass123", clientType: "WEB" });
    expect(calls[1].url).toBe("/api/v1/me");
    expect(calls[1].headers.get("Authorization")).toBe("Bearer token-1");
    expect(calls[1].init.credentials).toBe("same-origin");
  });

  it("never stores the token in web storage", async () => {
    const setItem = vi.fn();
    vi.stubGlobal("localStorage", { setItem });
    vi.stubGlobal("sessionStorage", { setItem });
    try {
      const { api, session: store } = setup(() => session("token-1"));
      await api.login({ email: "pessoa@example.com", password: "SufficientPass123" });
      expect(store.getSnapshot()).toEqual({ status: "signed-in", accessToken: "token-1", reason: null });
      expect(setItem).not.toHaveBeenCalled();
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it("restores the session with the refresh cookie and the X-Refresh-Request header", async () => {
    const { api, session: store, calls } = setup(() => session("restored"));
    expect(await api.restoreSession()).toBe(true);
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe("/api/v1/auth/refresh");
    expect(calls[0].init.method).toBe("POST");
    expect(calls[0].init.body).toBeUndefined();
    expect(calls[0].headers.get("X-Refresh-Request")).toBe("true");
    expect(calls[0].headers.get("Authorization")).toBeNull();
    expect(store.getSnapshot().accessToken).toBe("restored");
  });

  it("marks the session as expired when it cannot be restored", async () => {
    const { api, session: store } = setup(() => problem(401, "INVALID_REFRESH_TOKEN"));
    expect(await api.restoreSession()).toBe(false);
    expect(store.getSnapshot()).toEqual({ status: "signed-out", accessToken: null, reason: "expired" });
  });

  it("refreshes once on 401 and retries the request with the new token", async () => {
    let meCalls = 0;
    const { api, session: store, calls } = setup((url) => {
      if (url.endsWith("/auth/refresh")) return session("new-token");
      meCalls += 1;
      return meCalls === 1 ? problem(401, "UNAUTHORIZED") : json(200, { id: "1" });
    });
    store.signIn("old-token");

    await expect(api.profile()).resolves.toEqual({ id: "1" });
    expect(calls.map((call) => call.url)).toEqual(["/api/v1/me", "/api/v1/auth/refresh", "/api/v1/me"]);
    expect(calls[0].headers.get("Authorization")).toBe("Bearer old-token");
    expect(calls[2].headers.get("Authorization")).toBe("Bearer new-token");
  });

  it("does not retry a second time when the retried request is also refused", async () => {
    const { api, session: store, calls } = setup((url) => (url.endsWith("/auth/refresh") ? session("new-token") : problem(401, "UNAUTHORIZED")));
    store.signIn("old-token");

    await expect(api.profile()).rejects.toMatchObject({ status: 401 });
    expect(calls.map((call) => call.url)).toEqual(["/api/v1/me", "/api/v1/auth/refresh", "/api/v1/me"]);
  });

  it("signs out as expired when the refresh fails after a 401, so the guard can send to the login", async () => {
    const { api, session: store, calls } = setup((url) => (url.endsWith("/auth/refresh") ? problem(401, "INVALID_REFRESH_TOKEN") : problem(401, "UNAUTHORIZED")));
    store.signIn("old-token");

    await expect(api.plan()).rejects.toBeInstanceOf(ApiRequestError);
    expect(calls).toHaveLength(2);
    expect(store.getSnapshot()).toEqual({ status: "signed-out", accessToken: null, reason: "expired" });
  });

  it("shares one refresh between simultaneous 401 responses", async () => {
    let refreshes = 0;
    let release!: () => void;
    const gate = new Promise<void>((resolve) => (release = resolve));
    const { api, session: store } = setup(async (url, init) => {
      if (url.endsWith("/auth/refresh")) {
        refreshes += 1;
        await gate;
        return session("new-token");
      }
      return new Headers(init.headers).get("Authorization") === "Bearer new-token" ? json(200, {}) : problem(401, "UNAUTHORIZED");
    });
    store.signIn("old-token");

    const pending = Promise.all([api.profile(), api.plan(), api.activeHabitChoice()]);
    await new Promise((resolve) => setTimeout(resolve, 0));
    release();
    await pending;
    expect(refreshes).toBe(1);
  });

  it("does not try to refresh when the login itself is refused", async () => {
    const { api, calls } = setup(() => problem(401, "INVALID_CREDENTIALS", "E-mail ou senha incorretos."));
    const error = await api.login({ email: "pessoa@example.com", password: "WrongPass12345" }).catch((e: unknown) => e);
    expect(calls).toHaveLength(1);
    expect(isApiError(error, 401, "INVALID_CREDENTIALS")).toBe(true);
    expect(errorMessage(error, "fallback")).toBe("E-mail ou senha incorretos.");
  });

  it("goes to the habit choice screen when the API requires it, and still fails the request", async () => {
    const { api, navigate } = setup(() => problem(409, "ACTIVE_HABIT_CHOICE_REQUIRED", "Escolha o hábito."));
    await expect(api.request("GET", "/habits")).rejects.toMatchObject({ status: 409, code: "ACTIVE_HABIT_CHOICE_REQUIRED" });
    expect(navigate).toHaveBeenCalledWith("/escolher-habito");
  });

  it("does not navigate on other conflicts", async () => {
    const { api, navigate } = setup(() => problem(409, "PLAN_LIMIT_REACHED"));
    await expect(api.request("POST", "/habits", { body: {} })).rejects.toMatchObject({ code: "PLAN_LIMIT_REACHED" });
    expect(navigate).not.toHaveBeenCalled();
  });

  it("sends the logout with the cookie header and signs out even if the API fails", async () => {
    const { api, session: store, calls } = setup(() => problem(500, "HTTP_500"));
    store.signIn("token");
    await expect(api.logout()).rejects.toBeInstanceOf(ApiRequestError);
    expect(calls[0].url).toBe("/api/v1/auth/logout");
    expect(calls[0].headers.get("X-Refresh-Request")).toBe("true");
    expect(store.getSnapshot()).toEqual({ status: "signed-out", accessToken: null, reason: "logout" });
  });

  it("returns undefined for 204 responses", async () => {
    const { api } = setup(() => new Response(null, { status: 204 }));
    await expect(api.confirmEmail("pessoa@example.com", "01234")).resolves.toBeUndefined();
  });
});

describe("error mapping", () => {
  it("maps a Problem Details body to status, code and detail", async () => {
    const { api } = setup(() => problem(400, "INVALID_EMAIL_CONFIRMATION_CODE", "Código inválido ou expirado."));
    const error = await api.confirmEmail("pessoa@example.com", "99999").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiRequestError);
    expect(error).toMatchObject({ status: 400, code: "INVALID_EMAIL_CONFIRMATION_CODE", detail: "Código inválido ou expirado." });
  });

  it("uses the screen's own message when the body is not JSON or has no detail", async () => {
    const { api } = setup(() => new Response("<html>bad gateway</html>", { status: 502, headers: { "content-type": "text/html" } }));
    const error = await api.profile().catch((e: unknown) => e);
    expect(error).toMatchObject({ status: 502, code: undefined, detail: undefined });
    expect(errorMessage(error, "Não foi possível carregar.")).toBe("Não foi possível carregar.");
    expect(errorMessage(new Error("boom"), "Texto da tela.")).toBe("Texto da tela.");
  });

  it("reports network failures as status 0", async () => {
    const { api } = setup(() => {
      throw new TypeError("Failed to fetch");
    });
    await expect(api.requestPasswordReset("pessoa@example.com")).rejects.toMatchObject({ status: 0 });
  });
});
