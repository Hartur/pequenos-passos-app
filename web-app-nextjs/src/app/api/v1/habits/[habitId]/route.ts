import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { noContent } from "@/server/auth/session-response";
import { habitRequest, toHabitData } from "@/server/habits/request-schemas";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid } from "@/server/http/request-params";
import { deleteHabit, getHabit, updateHabit } from "@/server/services/habit-service";

type Params = { habitId: string };

export const GET = authenticatedRoute<Params>(async ({ accountId, params, path }) => {
  const habitId = pathUuid((await params).habitId, "habitId", path);
  return Response.json(await getHabit(getDb(), accountId, habitId));
});

export const PUT = authenticatedRoute<Params>(async ({ accountId, params, path, readJson }) => {
  const habitId = pathUuid((await params).habitId, "habitId", path);
  const body = await readJson(habitRequest);
  return Response.json(await updateHabit(getDb(), accountId, habitId, toHabitData(body)));
});

export const DELETE = authenticatedRoute<Params>(async ({ accountId, params, path }) => {
  const habitId = pathUuid((await params).habitId, "habitId", path);
  await deleteHabit(getDb(), accountId, habitId);
  return noContent();
});

export const { POST, PATCH } = methodNotAllowed(["GET", "PUT", "DELETE"], ({ request }) => requireAccount(request));
