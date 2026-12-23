import { ApiRequestError } from "@/client/api/api-error";

const OFFLINE = "Sem conexão. Tente novamente quando estiver online.";

const isOffline = (error: unknown) => error instanceof ApiRequestError && error.status === 0;
const hasCode = (error: unknown, code: string) => error instanceof ApiRequestError && error.code === code;

/** Mensagens das telas de conta, iguais às do Angular. */
export function passwordChangeError(error: unknown): string {
  if (hasCode(error, "INVALID_CREDENTIALS")) return "A senha atual não confere.";
  if (isOffline(error)) return OFFLINE;
  return "Não foi possível alterar a senha. Confira os requisitos e tente novamente.";
}

export function accountDeletionError(error: unknown): string {
  if (hasCode(error, "INVALID_CREDENTIALS")) return "A senha não confere.";
  if (isOffline(error)) return OFFLINE;
  return "Não foi possível excluir a conta. Tente novamente.";
}

export function profileError(error: unknown): string {
  return hasCode(error, "INVALID_TIMEZONE")
    ? "Fuso horário inválido. Use um nome como America/Sao_Paulo."
    : "Não foi possível atualizar o perfil.";
}

export type ExportFailure = { message: string; forget: boolean };

/** Erro da solicitação de dados; `forget` apaga a solicitação que deixou de existir. */
export function dataExportError(error: unknown, fallback: string): ExportFailure {
  if (hasCode(error, "DATA_EXPORT_RATE_LIMITED")) {
    return { message: "Já houve uma solicitação nas últimas 24 horas. Tente novamente mais tarde.", forget: false };
  }
  if (hasCode(error, "DATA_EXPORT_EXPIRED") || hasCode(error, "DATA_EXPORT_NOT_FOUND")) {
    return { message: "Essa solicitação não está mais disponível. Faça um novo pedido.", forget: true };
  }
  return { message: fallback, forget: false };
}

