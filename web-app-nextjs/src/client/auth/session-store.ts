/**
 * Estado da sessão no navegador. O access token fica **só em memória** (nunca em `localStorage`,
 * `sessionStorage` ou cookie legível); a sessão é recuperada pelo refresh token no cookie `HttpOnly`.
 *
 * - `unknown`: ainda não se tentou recuperar a sessão nesta página;
 * - `signed-in`: há access token;
 * - `signed-out`: não há sessão. `reason` diz se a pessoa saiu (`logout`) ou se a sessão não pôde
 *   ser recuperada ou expirou (`expired`), caso em que as telas internas levam ao login com retorno.
 */
export type SessionStatus = "unknown" | "signed-in" | "signed-out";
export type SignOutReason = "logout" | "expired";

export interface SessionSnapshot {
  readonly status: SessionStatus;
  readonly accessToken: string | null;
  readonly reason: SignOutReason | null;
}

export interface SessionStore {
  getSnapshot(): SessionSnapshot;
  subscribe(listener: () => void): () => void;
  signIn(accessToken: string): void;
  signOut(reason: SignOutReason): void;
}

export const UNKNOWN_SESSION: SessionSnapshot = Object.freeze({ status: "unknown", accessToken: null, reason: null });

export function createSessionStore(): SessionStore {
  let snapshot: SessionSnapshot = UNKNOWN_SESSION;
  const listeners = new Set<() => void>();

  function set(next: SessionSnapshot): void {
    if (next.status === snapshot.status && next.accessToken === snapshot.accessToken && next.reason === snapshot.reason) {
      return;
    }
    snapshot = next;
    for (const listener of listeners) listener();
  }

  return {
    getSnapshot: () => snapshot,
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    signIn: (accessToken) => set({ status: "signed-in", accessToken, reason: null }),
    signOut: (reason) => set({ status: "signed-out", accessToken: null, reason }),
  };
}
