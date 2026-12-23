import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid, requiredQueryDate } from "@/server/http/request-params";
import { listLogs } from "@/server/services/habit-log-service";

/** Logs of the habit in the period `from`..`to` (inclusive). */
export const GET = authenticatedRoute<{ habitId: string }>(async ({ accountId, params, path, request }) => {
  const habitId = pathUuid((await params).habitId, "habitId", path);
  const url = new URL(request.url);
  const from = requiredQueryDate(url, "from", path);
  const to = requiredQueryDate(url, "to", path);
  return Response.json(await listLogs(getDb(), accountId, habitId, from, to));
});

export const { POST, PUT, PATCH, DELETE } = methodNotAllowed(["GET"], ({ request }) => requireAccount(request));
