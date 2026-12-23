import { z } from "zod";
import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { noContent } from "@/server/auth/session-response";
import { jsonUuid, required } from "@/server/http/json-values";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { chooseActiveHabit, getActiveHabitChoice } from "@/server/services/active-habit-choice-service";

/** Spring's `ActiveHabitChoiceRequest(@NotNull UUID habitId)`. */
const activeHabitChoiceRequest = z.object({ habitId: required(jsonUuid()) });

/** Whether the choice is pending, and the habits that were active. */
export const GET = authenticatedRoute(async ({ accountId }) =>
  Response.json(await getActiveHabitChoice(getDb(), accountId)),
);

/** Records the habit kept on the free plan; accepted once per plan change. */
export const POST = authenticatedRoute(async ({ accountId, readJson }) => {
  const { habitId } = await readJson(activeHabitChoiceRequest);
  await chooseActiveHabit(getDb(), accountId, habitId);
  return noContent();
});

export const { PUT, PATCH, DELETE } = methodNotAllowed(["GET", "POST"], ({ request }) => requireAccount(request));
