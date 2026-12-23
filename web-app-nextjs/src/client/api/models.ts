/**
 * Tipos das respostas da API `/api/v1`, portados de `web-app/src/app/core/api/api.models.ts`
 * e de `web-app/src/app/features/feature-api.service.ts`. O contrato é o da especificação da API
 * (`backend-api/docs/especificacao.md`). As fases seguintes acrescentam aqui os tipos de hábitos,
 * registros e relatórios.
 */

/** Corpo Problem Details (RFC 9457) com o `code` estável da API. */
export interface ApiProblem {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  code?: string;
}

export type ClientType = "WEB" | "ANDROID";

/** Resposta de login e refresh. Na web, `refreshToken` vem nulo: o refresh token fica no cookie `HttpOnly`. */
export interface SessionResponse {
  accessToken: string;
  accessTokenExpiresAt: string;
  refreshToken: string | null;
}

export interface AccountResponse {
  id: string;
  email: string;
  displayName: string | null;
  timezone: string;
  emailConfirmed: boolean;
  createdAt: string;
  updatedAt: string;
}

/** Perfil de `GET /me`, como a web o consome. */
export interface Profile {
  id: string;
  email: string;
  displayName: string;
  timezone: string;
  plan?: string;
}

export type PlanType = "FREE" | "PREMIUM";

export interface PlanInfo {
  plan: PlanType;
  limits: Record<string, number>;
  usage: { activeHabits: number; dailyLogs: number };
}

export interface Subscription {
  status: string;
  periodEndAt?: string;
  cancelAtPeriodEnd?: boolean;
  paymentSimulated: boolean;
  hiddenHabitCount: number;
  removalAt?: string;
  paymentNotice?: string;
}

export interface ActiveHabitChoiceCandidate {
  id: string;
  name: string;
  category?: string;
  lastLogDate?: string;
  removalScheduledAt?: string;
}

/** `GET /me/active-habit`: escolha do hábito que continua ativo após o fim do premium. */
export interface ActiveHabitChoice {
  pending: boolean;
  removalAt?: string;
  candidates: ActiveHabitChoiceCandidate[];
}

export interface RegisterRequest {
  email: string;
  password: string;
  displayName: string;
  timezone: string;
  acceptedTermsVersion: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}
