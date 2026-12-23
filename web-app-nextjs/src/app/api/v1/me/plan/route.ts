import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { getPlanUsage } from "@/server/services/plan-usage-service";

/** Current plan, its limits and today's usage in the account's time zone. */
export const GET = authenticatedRoute(async ({ accountId }) => Response.json(await getPlanUsage(getDb(), accountId)));

export const { POST, PUT, PATCH, DELETE } = methodNotAllowed(["GET"], ({ request }) => requireAccount(request));
