import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { habitRequest, toHabitData } from "@/server/habits/request-schemas";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { createHabit, listHabits } from "@/server/services/habit-service";

export const GET = authenticatedRoute(async ({ accountId }) => Response.json(await listHabits(getDb(), accountId)));

export const POST = authenticatedRoute(async ({ accountId, readJson }) => {
  const body = await readJson(habitRequest);
  return Response.json(await createHabit(getDb(), accountId, toHabitData(body)), { status: 201 });
});

export const { PUT, PATCH, DELETE } = methodNotAllowed(["GET", "POST"], ({ request }) => requireAccount(request));
