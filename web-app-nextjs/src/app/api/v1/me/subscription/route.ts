import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { getSubscription, subscribe } from "@/server/services/subscription-service";

/** The latest subscription, with the simulated-payment notice and the hidden habits. */
export const GET = authenticatedRoute(async ({ accountId }) => Response.json(await getSubscription(getDb(), accountId)));

/** Subscribes to premium. Like Spring, any request body is ignored. */
export const POST = authenticatedRoute(async ({ accountId }) => Response.json(await subscribe(getDb(), accountId)));

export const { PUT, PATCH, DELETE } = methodNotAllowed(["GET", "POST"], ({ request }) => requireAccount(request));
