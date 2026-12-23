import "server-only";
import { unauthorizedResponse } from "@/server/auth/require-account";
import { getDb, type Database } from "@/server/db/client";
import { getServerEnv } from "@/server/env";
import { ResponseError } from "@/server/http/api-error";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute, describeErrorForLog, type ApiContext } from "@/server/http/route";
import type { EpochMicros } from "@/server/time/micro-instant";
import { isAuthorizedCronRequest } from "./cron-auth";

/** Counts reported by a task, such as `{ removed: 2 }`: technical numbers only, never personal data. */
export type CronCounts = Record<string, number>;

/** One step of a cron route. */
export interface CronTask {
  name: string;
  run(db: Database, now: EpochMicros): Promise<CronCounts>;
}

export interface CronTaskResult {
  name: string;
  ok: boolean;
  counts: CronCounts;
}

function requireCronSecret({ request }: ApiContext<unknown>): Promise<void> {
  if (!isAuthorizedCronRequest(request.headers.get("authorization"), getServerEnv().CRON_SECRET)) {
    throw new ResponseError(unauthorizedResponse);
  }
  return Promise.resolve();
}

/** Runs the tasks in order; a failing task is logged (database errors without SQL or parameters) and the next ones still run. */
export async function runCronTasks(tasks: readonly CronTask[], db: Database, now: EpochMicros): Promise<CronTaskResult[]> {
  const results: CronTaskResult[] = [];
  for (const task of tasks) {
    try {
      results.push({ name: task.name, ok: true, counts: await task.run(db, now) });
    } catch (error) {
      console.error(`Falha na tarefa agendada ${task.name}: ${describeErrorForLog(error)}`);
      results.push({ name: task.name, ok: false, counts: {} });
    }
  }
  return results;
}

/**
 * Handlers of a cron route: `GET` (what the Vercel cron calls) requires
 * `Authorization: Bearer <CRON_SECRET>` and answers 401 without a body
 * otherwise; other methods answer `HTTP_405` after the same check. The
 * response carries only task names and counts, and is 500 if a task failed.
 */
export function cronRoute(tasks: readonly CronTask[]) {
  const GET = apiRoute(async (context) => {
    await requireCronSecret(context);
    const now = BigInt(Date.now()) * BigInt(1000);
    const results = await runCronTasks(tasks, getDb(), now);
    return Response.json({ tasks: results }, { status: results.every((result) => result.ok) ? 200 : 500 });
  });
  return { ...methodNotAllowed(["GET"], requireCronSecret), GET };
}
