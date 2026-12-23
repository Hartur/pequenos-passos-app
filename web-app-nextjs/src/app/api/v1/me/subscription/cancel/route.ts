import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { cancelSubscription } from "@/server/services/subscription-service";

/** Cancels the subscription at the end of the current period. Like Spring, any request body is ignored. */
export const POST = authenticatedRoute(async ({ accountId }) => Response.json(await cancelSubscription(getDb(), accountId)));

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"], ({ request }) => requireAccount(request));
