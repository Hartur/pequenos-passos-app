import { requireAccount, authenticatedRoute } from "@/server/auth/require-account";
import { deleteAccountRequest, updateAccountRequest } from "@/server/auth/request-schemas";
import { noContent } from "@/server/auth/session-response";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { deleteAccount, getAccount, updateProfile } from "@/server/services/account-service";
import { authDependencies } from "@/server/services/auth-dependencies";

export const GET = authenticatedRoute(async ({ accountId }) => Response.json(await getAccount(authDependencies(), accountId)));

export const PUT = authenticatedRoute(async ({ accountId, readJson }) => {
  const body = await readJson(updateAccountRequest);
  return Response.json(await updateProfile(authDependencies(), accountId, body.displayName, body.timezone));
});

export const DELETE = authenticatedRoute(async ({ accountId, readJson }) => {
  const body = await readJson(deleteAccountRequest);
  await deleteAccount(authDependencies(), accountId, body.password);
  return noContent();
});

export const { POST, PATCH } = methodNotAllowed(["GET", "PUT", "DELETE"], ({ request }) => requireAccount(request));
