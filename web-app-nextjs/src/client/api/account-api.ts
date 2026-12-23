import type { ApiClient } from "./api-client";
import { ApiRequestError } from "./api-error";
import type { Profile, Subscription } from "./models";

/**
 * Chamadas de conta, assinatura, escolha do hábito e dados pela LGPD, portadas do `FeatureApi` do
 * Angular. Ficam fora do objeto de `createApiClient` para que cada área acrescente as suas sem
 * mexer no cliente. As alterações de perfil e de plano avisam `notifyAccountChanged()`, como o
 * `accountChanged` do Angular, para a navegação e a tela Mais recarregarem nome e plano.
 */

/** Solicitação de dados pela LGPD (`/me/data-requests`). */
export interface ExportRequest {
  id: string;
  status: "PENDING" | "READY" | "FAILED";
  expiresAt?: string;
}

/** Nome fixo do arquivo baixado; nunca vem da resposta nem de dados digitados. */
export const EXPORT_FILE_NAME = "meus-dados-pequenos-passos.zip";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * Caminho de uma solicitação de dados. O id vem da API, mas é conferido antes de entrar na URL: um
 * valor fora do formato é tratado como solicitação inexistente, sem pedido algum.
 */
function exportPath(id: string): string {
  if (!UUID.test(id)) throw new ApiRequestError(404, { status: 404, code: "DATA_EXPORT_NOT_FOUND" });
  return `/me/data-requests/${encodeURIComponent(id)}`;
}

async function notifying<T>(api: ApiClient, request: Promise<T>): Promise<T> {
  const result = await request;
  api.notifyAccountChanged();
  return result;
}

// Perfil e conta
export const updateProfile = (api: ApiClient, displayName: string, timezone: string) =>
  notifying(api, api.request<Profile>("PUT", "/me", { body: { displayName, timezone } }));

/** A API revoga todas as sessões ao trocar a senha. */
export const changePassword = (api: ApiClient, currentPassword: string, newPassword: string) =>
  api.request<void>("PUT", "/me/password", { body: { currentPassword, newPassword } });

export const deleteAccount = (api: ApiClient, password: string) =>
  api.request<void>("DELETE", "/me", { body: { password } });

// Assinatura (pagamento simulado até a etapa 13)
export const getSubscription = (api: ApiClient, signal?: AbortSignal) =>
  api.request<Subscription>("GET", "/me/subscription", { signal });
export const subscribe = (api: ApiClient) =>
  notifying(api, api.request<Subscription>("POST", "/me/subscription", { body: {} }));
export const cancelSubscription = (api: ApiClient) =>
  notifying(api, api.request<Subscription>("POST", "/me/subscription/cancel", { body: {} }));
export const resumeSubscription = (api: ApiClient) =>
  notifying(api, api.request<Subscription>("POST", "/me/subscription/resume", { body: {} }));

// Escolha do hábito após o fim do premium (a consulta é `api.activeHabitChoice`)
export const chooseActiveHabit = (api: ApiClient, habitId: string) =>
  notifying(api, api.request<void>("POST", "/me/active-habit", { body: { habitId } }));

// Dados pela LGPD
export const requestDataExport = (api: ApiClient) =>
  api.request<ExportRequest>("POST", "/me/data-requests", { body: {} });

export async function dataExportStatus(api: ApiClient, id: string): Promise<ExportRequest> {
  return api.request<ExportRequest>("GET", exportPath(id));
}

/** Baixa o ZIP com o token de acesso, sem expor um link que dependa da sessão. */
export async function downloadDataExport(api: ApiClient, id: string): Promise<Blob> {
  return api.request<Blob>("GET", `${exportPath(id)}/download`, {
    responseType: "blob",
    headers: { Accept: "application/zip, application/problem+json" },
  });
}
