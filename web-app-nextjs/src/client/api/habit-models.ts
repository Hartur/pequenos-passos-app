/**
 * Tipos de hábitos, registros e relatório da API `/api/v1`, portados de
 * `web-app/src/app/features/feature-api.service.ts`. O contrato é o da especificação da API
 * (`backend-api/docs/especificacao.md`, seção 5).
 */

export type HabitFrequency = "DAILY" | "SELECTED_DAYS";

export interface Habit {
  id: string;
  name: string;
  description?: string;
  category?: string;
  unit?: string;
  goal?: number;
  frequency: HabitFrequency;
  /** De 1 (segunda-feira) a 7 (domingo); vazio quando `frequency` é `DAILY`. */
  daysOfWeek: number[];
  context?: string;
  /** `hh:mm:ss`. */
  preferredTime?: string;
  /** `aaaa-mm-dd`. */
  startDate: string;
  archivedAt?: string | null;
  /** A web não envia a versão de volta (sem conferência de concorrência, como a web Angular). */
  version?: number;
}

export type LogStatus = "DONE" | "PARTIALLY_DONE" | "NOT_DONE";

export interface HabitLog {
  id: string;
  habitId: string;
  /** Data local do registro, `aaaa-mm-dd`. */
  date: string;
  status: LogStatus;
  quantity?: number;
  durationMinutes?: number;
  observation?: string;
  occurredAt?: string;
  version?: number;
}

/** Corpo do `PUT /habits/{id}/logs/{logId}`; `id` vai no caminho. */
export type LogWrite = Omit<HabitLog, "habitId" | "version"> & { timezone: string };

/** Campos editáveis de um hábito; sem `id` cria um hábito. */
export type HabitWrite = Omit<Habit, "id" | "archivedAt" | "version"> & { id?: string };

export type ReportStatus = LogStatus | "NO_RECORD";

export interface DayReport {
  date: string;
  /** Status de cada registro do dia, do mais antigo para o mais recente; `NO_RECORD` sem registro. */
  statuses: ReportStatus[];
}

export interface HabitReport {
  id: string;
  name: string;
  frequency: HabitFrequency;
  daysOfWeek: number[];
  archived: boolean;
  days: DayReport[];
}

export interface DailyReport {
  from: string;
  to: string;
  habits: HabitReport[];
}
