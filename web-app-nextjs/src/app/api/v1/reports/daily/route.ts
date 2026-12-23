import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { requiredQueryDate } from "@/server/http/request-params";
import { getDailyReport } from "@/server/services/daily-report-service";

/** Simple report by habit and day for `from`..`to` (inclusive, at most 366 days). */
export const GET = authenticatedRoute(async ({ accountId, path, request }) => {
  const url = new URL(request.url);
  const from = requiredQueryDate(url, "from", path);
  const to = requiredQueryDate(url, "to", path);
  return Response.json(await getDailyReport(getDb(), accountId, from, to));
});

export const { POST, PUT, PATCH, DELETE } = methodNotAllowed(["GET"], ({ request }) => requireAccount(request));
