import { ACTIVE_HABIT_CHOICE_REQUIRED, ApiRequestError, readProblem } from "./api-error";
import type {
  ActiveHabitChoice,
  LoginRequest,
  PlanInfo,
  Profile,
  RegisterRequest,
  SessionResponse,
} from "./models";
import type { SessionStore } from "../auth/session-store";

export const API_BASE_PATH = "/api/v1";

/** Pedidos que abrem ou encerram a sessão: não levam o access token nem tentam renovar a sessão em 401. */
const SESSION_PATHS = /^\/auth\/(login|register|refresh|logout)$/;

type Method = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

export interface RequestOptions {
  body?: unknown;
  signal?: AbortSignal;
  headers?: Record<string, string>;
  /** `"blob"` lê o corpo de sucesso como arquivo (downloads); o padrão é JSON ou texto. */
  responseType?: "json" | "blob";
}

export interface ApiClientOptions {
  session: SessionStore;
  /** Navegação interna (o `router.replace` do Next.js); usada para levar à escolha do hábito. */
  navigate: (path: string) => void;
  fetch?: typeof fetch;
}

export type ApiClient = ReturnType<typeof createApiClient>;

/**
 * Cliente da API para o navegador, porte do `Auth` e do `authInterceptor` do Angular:
 *
 * - envia `Authorization: Bearer` com o token em memória, exceto nos pedidos de sessão;
 * - em `401`, renova a sessão **uma vez** (`POST /auth/refresh` com o cookie e `X-Refresh-Request: true`)
 *   e repete o pedido; renovações simultâneas compartilham o mesmo pedido de refresh. Se a renovação
 *   falhar, a sessão passa a `signed-out` (`expired`), e a guarda das telas internas leva ao login,
 *   voltando depois para a mesma página;
 * - em `409` com `code` `ACTIVE_HABIT_CHOICE_REQUIRED`, leva à tela de escolha do hábito;
 * - erros viram `ApiRequestError`, com o `code` e o `detail` do Problem Details.
 */
export function createApiClient({ session, navigate, fetch: fetchImpl }: ApiClientOptions) {
  const doFetch: typeof fetch = fetchImpl ?? ((input, init) => globalThis.fetch(input, init));
  let refreshing: Promise<boolean> | null = null;
  const accountListeners = new Set<() => void>();

  async function send(method: Method, path: string, options: RequestOptions, token: string | null): Promise<Response> {
    const headers: Record<string, string> = { Accept: "application/json, application/problem+json", ...options.headers };
    if (options.body !== undefined) headers["Content-Type"] = "application/json";
    if (token && !SESSION_PATHS.test(path)) headers.Authorization = `Bearer ${token}`;
    try {
      return await doFetch(`${API_BASE_PATH}${path}`, {
        method,
        headers,
        body: options.body === undefined ? undefined : JSON.stringify(options.body),
        credentials: "same-origin",
        cache: "no-store",
        signal: options.signal,
      });
    } catch (error) {
      if (options.signal?.aborted) throw error;
      throw new ApiRequestError(0);
    }
  }

  async function parse<T>(response: Response, responseType: RequestOptions["responseType"] = "json"): Promise<T> {
    if (response.status === 204) return undefined as T;
    if (responseType === "blob") return (await response.blob()) as T;
    const text = await response.text();
    if (!text) return undefined as T;
    const type = response.headers.get("content-type") ?? "";
    return (type.includes("json") ? JSON.parse(text) : text) as T;
  }

  /** Renova o access token pelo cookie. Responde se a sessão foi renovada. */
  function refresh(): Promise<boolean> {
    refreshing ??= (async () => {
      try {
        const response = await send("POST", "/auth/refresh", { headers: { "X-Refresh-Request": "true" } }, null);
        if (!response.ok) throw new ApiRequestError(response.status);
        const body = await parse<SessionResponse>(response);
        if (!body?.accessToken) throw new ApiRequestError(response.status);
        session.signIn(body.accessToken);
        return true;
      } catch {
        session.signOut("expired");
        return false;
      } finally {
        refreshing = null;
      }
    })();
    return refreshing;
  }

  async function request<T>(method: Method, path: string, options: RequestOptions = {}): Promise<T> {
    const isSessionRequest = SESSION_PATHS.test(path);
    let response = await send(method, path, options, session.getSnapshot().accessToken);
    if (response.status === 401 && !isSessionRequest) {
      if (await refresh()) {
        response = await send(method, path, options, session.getSnapshot().accessToken);
      }
    }
    if (!response.ok) {
      const error = new ApiRequestError(response.status, await readProblem(response));
      // O plano pode mudar com a página aberta: a escolha do hábito passa a ser obrigatória.
      if (error.status === 409 && error.code === ACTIVE_HABIT_CHOICE_REQUIRED) navigate("/escolher-habito");
      throw error;
    }
    return parse<T>(response, options.responseType);
  }

  /** Avisa quem mostra dados da conta (nome e plano na navegação) que eles mudaram. */
  function notifyAccountChanged(): void {
    for (const listener of accountListeners) listener();
  }

  return {
    session,
    request,
    refresh,
    notifyAccountChanged,
    onAccountChanged(listener: () => void): () => void {
      accountListeners.add(listener);
      return () => accountListeners.delete(listener);
    },

    /** Recupera a sessão ao abrir a página, pelo cookie de refresh. */
    restoreSession(): Promise<boolean> {
      const { accessToken } = session.getSnapshot();
      return accessToken ? Promise.resolve(true) : refresh();
    },

    // Autenticação
    register: (payload: RegisterRequest) =>
      request<void>("POST", "/auth/register", { body: { ...payload, clientType: "WEB" } }),
    async login(payload: LoginRequest): Promise<void> {
      const body = await request<SessionResponse>("POST", "/auth/login", { body: { ...payload, clientType: "WEB" } });
      session.signIn(body.accessToken);
    },
    async logout(): Promise<void> {
      try {
        await request<void>("POST", "/auth/logout", { headers: { "X-Refresh-Request": "true" } });
      } finally {
        session.signOut("logout");
      }
    },
    confirmEmail: (email: string, code: string) =>
      request<void>("POST", "/auth/email-confirmations/confirm", { body: { email, code } }),
    /** Sempre responde 204, exista ou não uma conta pendente para o e-mail. */
    resendEmailConfirmation: (email: string) => request<void>("POST", "/auth/email-confirmations", { body: { email } }),
    requestPasswordReset: (email: string) => request<void>("POST", "/auth/password-resets", { body: { email } }),
    confirmPasswordReset: (email: string, code: string, newPassword: string) =>
      request<void>("POST", "/auth/password-resets/confirm", { body: { email, code, newPassword } }),

    // Conta
    profile: (signal?: AbortSignal) => request<Profile>("GET", "/me", { signal }),
    plan: (signal?: AbortSignal) => request<PlanInfo>("GET", "/me/plan", { signal }),
    activeHabitChoice: (signal?: AbortSignal) => request<ActiveHabitChoice>("GET", "/me/active-habit", { signal }),
  };
}
