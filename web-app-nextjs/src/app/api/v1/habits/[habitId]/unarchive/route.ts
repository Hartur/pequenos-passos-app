import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid } from "@/server/http/request-params";
import { unarchiveHabit } from "@/server/services/habit-service";

export const POST = authenticatedRoute<{ habitId: string }>(async ({ accountId, params, path }) => {
  const habitId = pathUuid((await params).habitId, "habitId", path);
  return Response.json(await unarchiveHabit(getDb(), accountId, habitId));
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"], ({ request }) => requireAccount(request));
