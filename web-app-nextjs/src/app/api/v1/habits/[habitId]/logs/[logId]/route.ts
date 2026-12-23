import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { noContent } from "@/server/auth/session-response";
import { logRequest, toLogData } from "@/server/habits/request-schemas";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid } from "@/server/http/request-params";
import { deleteLog, upsertLog } from "@/server/services/habit-log-service";

type Params = { habitId: string; logId: string };

/** Creates (201) or corrects (200) the log with the client's id. */
export const PUT = authenticatedRoute<Params>(async ({ accountId, params, path, readJson }) => {
  const { habitId: rawHabitId, logId: rawLogId } = await params;
  const habitId = pathUuid(rawHabitId, "habitId", path);
  const logId = pathUuid(rawLogId, "logId", path);
  const body = await readJson(logRequest);
  const result = await upsertLog(getDb(), accountId, habitId, logId, toLogData(body));
  return Response.json(result.log, { status: result.created ? 201 : 200 });
});

export const DELETE = authenticatedRoute<Params>(async ({ accountId, params, path }) => {
  const { habitId: rawHabitId, logId: rawLogId } = await params;
  await deleteLog(getDb(), accountId, pathUuid(rawHabitId, "habitId", path), pathUuid(rawLogId, "logId", path));
  return noContent();
});

export const { GET, POST, PATCH } = methodNotAllowed(["PUT", "DELETE"], ({ request }) => requireAccount(request));
