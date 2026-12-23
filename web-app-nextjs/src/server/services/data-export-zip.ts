import "server-only";
import { asc, eq } from "drizzle-orm";
import { habitInApp, habitLogInApp, subscriptionInApp } from "@/server/db/schema";
import type { Executor } from "./account-store";
import { findAccountById } from "./account-store";
import { csvFile, daysOfWeek, instant, localTime, userText, value, zipFiles, type CsvRow } from "./data-export-format";
import { goalPeriodsForExport } from "./habit-goal-history";

/**
 * Builds the export archive of the account, as Spring's
 * `DataExportZipFactory.create`: one CSV per kind of data, with the same
 * columns, headers and order. Hidden and archived habits are included. Runs
 * inside the generation transaction, so every file reads the same snapshot
 * of the account's rows.
 */
export async function buildDataExportZip(tx: Executor, accountId: string): Promise<Uint8Array> {
  const account = await findAccountById(tx, accountId);
  if (account === undefined) {
    throw new Error("Account not found");
  }
  const subscriptions = await tx
    .select()
    .from(subscriptionInApp)
    .where(eq(subscriptionInApp.accountId, accountId))
    .orderBy(asc(subscriptionInApp.createdAt), asc(subscriptionInApp.id));
  const habits = await tx
    .select()
    .from(habitInApp)
    .where(eq(habitInApp.accountId, accountId))
    .orderBy(asc(habitInApp.createdAt), asc(habitInApp.id));
  const goals = await goalPeriodsForExport(tx, accountId);
  const logs = await tx
    .select()
    .from(habitLogInApp)
    .where(eq(habitLogInApp.accountId, accountId))
    .orderBy(asc(habitLogInApp.recordDate), asc(habitLogInApp.createdAt), asc(habitLogInApp.id));

  const accountRows: CsvRow[] = [
    ["id", "email", "nome", "plano", "fuso_horario", "email_confirmado", "versao_termos_aceitos", "termos_aceitos_em",
      "criada_em", "atualizada_em"],
    [value(account.id), userText(account.email), userText(account.displayName), value(account.plan),
      value(account.timezone), value(account.emailConfirmed), value(account.termsVersion),
      instant(account.termsAcceptedAt), instant(account.createdAt), instant(account.updatedAt)],
  ];

  const subscriptionRows: CsvRow[] = [
    ["id", "estado", "provedor", "inicio_periodo", "fim_periodo", "cancelamento_ao_fim"],
    ...subscriptions.map((subscription) => [value(subscription.id), value(subscription.status),
      value(subscription.provider), instant(subscription.periodStartAt), instant(subscription.periodEndAt),
      value(subscription.cancelAtPeriodEnd)]),
  ];

  const habitRows: CsvRow[] = [
    ["id", "nome", "descricao", "categoria", "unidade", "meta_atual", "frequencia", "dias_da_semana", "contexto",
      "horario_preferido", "data_inicio", "arquivado_em", "ocultado_em", "motivo_ocultacao", "remocao_agendada_em",
      "criado_em", "atualizado_em"],
    ...habits.map((habit) => [value(habit.id), userText(habit.name), userText(habit.description),
      userText(habit.category), userText(habit.unit), value(habit.goal), value(habit.frequency),
      daysOfWeek(habit.daysOfWeekMask), userText(habit.context), localTime(habit.preferredTime),
      value(habit.startDate), instant(habit.archivedAt), instant(habit.hiddenAt), value(habit.hiddenReason),
      instant(habit.removalScheduledAt), instant(habit.createdAt), instant(habit.updatedAt)]),
  ];

  const goalRows: CsvRow[] = [
    ["id", "habito_id", "meta", "unidade", "valida_desde", "valida_ate"],
    ...goals.map((goal) => [value(goal.id), value(goal.habitId), value(goal.goal), userText(goal.unit),
      instant(goal.validFrom), instant(goal.validUntil)]),
  ];

  const logRows: CsvRow[] = [
    ["id", "habito_id", "data", "estado", "quantidade", "duracao_minutos", "observacao", "origem", "declarado_em",
      "atividade_em", "criado_em", "atualizado_em"],
    ...logs.map((log) => [value(log.id), value(log.habitId), value(log.recordDate), value(log.status),
      value(log.quantity), value(log.durationMinutes), userText(log.observation), value(log.source),
      instant(log.declaredAt), instant(log.occurredAt), instant(log.createdAt), instant(log.updatedAt)]),
  ];

  return zipFiles([
    ["conta.csv", csvFile(accountRows)],
    ["assinaturas.csv", csvFile(subscriptionRows)],
    ["habitos.csv", csvFile(habitRows)],
    ["metas.csv", csvFile(goalRows)],
    ["registros.csv", csvFile(logRows)],
  ]);
}
