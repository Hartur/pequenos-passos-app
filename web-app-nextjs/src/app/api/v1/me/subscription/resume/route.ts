import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { resumeSubscription } from "@/server/services/subscription-service";

/** Undoes the cancellation before the period ends. Like Spring, any request body is ignored. */
export const POST = authenticatedRoute(async ({ accountId }) => Response.json(await resumeSubscription(getDb(), accountId)));

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"], ({ request }) => requireAccount(request));
