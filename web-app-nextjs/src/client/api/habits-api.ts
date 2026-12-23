import { ApiRequestError } from "./api-error";
import type { ApiClient } from "./api-client";
import type { DailyReport, Habit, HabitLog, HabitWrite, LogWrite } from "./habit-models";

/**
 * Chamadas de hábitos, registros e relatório, sobre o `request` do cliente da API. Ficam fora de
 * `api-client.ts` para que cada tela acrescente as suas sem mexer no cliente comum.
 *
 * Os identificadores entram no caminho sempre codificados; as telas usam os ids que a própria API
 * devolveu, nunca o texto da URL do navegador.
 */
const segment = (value: string) => encodeURIComponent(value);
const range = (from: string, to: string) => new URLSearchParams({ from, to }).toString();

export function listHabits(api: ApiClient, signal?: AbortSignal): Promise<Habit[]> {
  return api.request<Habit[]>("GET", "/habits", { signal });
}

/** Cria (sem `id`) ou substitui o hábito inteiro: todos os campos editáveis precisam ir no corpo. */
export function saveHabit(api: ApiClient, habit: HabitWrite): Promise<Habit> {
  return habit.id
    ? api.request<Habit>("PUT", `/habits/${segment(habit.id)}`, { body: habit })
    : api.request<Habit>("POST", "/habits", { body: habit });
}

export function archiveHabit(api: ApiClient, id: string): Promise<Habit> {
  return api.request<Habit>("POST", `/habits/${segment(id)}/archive`, { body: {} });
}

export function unarchiveHabit(api: ApiClient, id: string): Promise<Habit> {
  return api.request<Habit>("POST", `/habits/${segment(id)}/unarchive`, { body: {} });
}

export function deleteHabit(api: ApiClient, id: string): Promise<void> {
  return api.request<void>("DELETE", `/habits/${segment(id)}`);
}

export function listLogs(api: ApiClient, habitId: string, from: string, to: string, signal?: AbortSignal): Promise<HabitLog[]> {
  return api.request<HabitLog[]>("GET", `/habits/${segment(habitId)}/logs?${range(from, to)}`, { signal });
}

/** Cria ou substitui o registro `log.id` (gerado pelo cliente). Campos opcionais omitidos são apagados pela API. */
export function saveLog(api: ApiClient, habitId: string, log: LogWrite): Promise<HabitLog> {
  const { id, ...body } = log;
  return api.request<HabitLog>("PUT", `/habits/${segment(habitId)}/logs/${segment(id)}`, {
    body: { ...body, source: "WEB" },
  });
}

export function deleteLog(api: ApiClient, habitId: string, logId: string): Promise<void> {
  return api.request<void>("DELETE", `/habits/${segment(habitId)}/logs/${segment(logId)}`);
}

export function dailyReport(api: ApiClient, from: string, to: string, signal?: AbortSignal): Promise<DailyReport> {
  return api.request<DailyReport>("GET", `/reports/daily?${range(from, to)}`, { signal });
}

/** `code` do Problem Details de uma falha da API. */
export function apiCode(error: unknown): string | undefined {
  return error instanceof ApiRequestError ? error.code : undefined;
}

/** Valor do limite que a API envia nas recusas por limite de plano (`limit`). */
export function problemLimit(error: unknown): number | undefined {
  if (!(error instanceof ApiRequestError)) return undefined;
  const limit = (error.problem as { limit?: unknown } | undefined)?.limit;
  return typeof limit === "number" && Number.isFinite(limit) ? limit : undefined;
}

/** Sem resposta da API: a pessoa está sem conexão (ou o servidor não respondeu). */
export function isOffline(error: unknown): boolean {
  return error instanceof ApiRequestError && error.status === 0;
}
