import { HttpErrorResponse } from '@angular/common/http';

export function apiCode(error: unknown): string | undefined {
  return error instanceof HttpErrorResponse ? error.error?.code : undefined;
}

/** Mensagem neutra para uma recusa ao salvar ou excluir um registro. */
export function logErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && error.status === 0) {
    return 'Sem conexão. É preciso estar online para registrar.';
  }
  switch (apiCode(error)) {
    case 'PLAN_LIMIT_DAILY_LOGS': {
      const limit: number = (error as HttpErrorResponse).error.limit;
      return limit === 1
        ? 'O plano gratuito permite 1 registro por hábito por dia. O Premium amplia esse limite.'
        : `Este hábito já tem ${limit} registros neste dia, o máximo do plano.`;
    }
    case 'HABIT_ARCHIVED':
      return 'Este hábito foi arquivado e não aceita novos registros.';
    case 'ACTIVE_HABIT_CHOICE_REQUIRED':
      return 'Escolha um hábito para continuar.';
    default:
      return 'Não foi possível salvar. Tente novamente.';
  }
}
