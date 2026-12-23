import { apiCode, isOffline, problemLimit } from "@/client/api/habits-api";

/** Os dados mudaram em outro lugar: a tela recarrega e explica. */
export const VERSION_CONFLICT = "VERSION_CONFLICT";

/** Mensagem neutra para uma recusa ao salvar ou excluir um registro. */
export function logErrorMessage(error: unknown): string {
  if (isOffline(error)) return "Sem conexão. É preciso estar online para registrar.";
  switch (apiCode(error)) {
    case "PLAN_LIMIT_DAILY_LOGS": {
      const limit = problemLimit(error);
      if (limit === 1) return "O plano gratuito permite 1 registro por hábito por dia. O Premium amplia esse limite.";
      return limit === undefined
        ? "Este hábito já tem o máximo de registros do plano neste dia."
        : `Este hábito já tem ${limit} registros neste dia, o máximo do plano.`;
    }
    case "HABIT_ARCHIVED":
      return "Este hábito foi arquivado e não aceita novos registros.";
    case "ACTIVE_HABIT_CHOICE_REQUIRED":
      return "Escolha um hábito para continuar.";
    case VERSION_CONFLICT:
      return "Este registro foi alterado em outro lugar. Os dados foram atualizados; confira e tente novamente.";
    default:
      return "Não foi possível salvar. Tente novamente.";
  }
}

/** Recusas que indicam que os dados na tela estão desatualizados. */
export function shouldReloadAfter(error: unknown): boolean {
  const code = apiCode(error);
  return code === "PLAN_LIMIT_DAILY_LOGS" || code === "HABIT_ARCHIVED" || code === VERSION_CONFLICT;
}
