import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { changePasswordRequest } from "@/server/auth/request-schemas";
import { noContent } from "@/server/auth/session-response";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { changePassword } from "@/server/services/auth-service";
import { authDependencies } from "@/server/services/auth-dependencies";

/** Changes the password and revokes every session of the account. */
export const PUT = authenticatedRoute(async ({ accountId, readJson }) => {
  const body = await readJson(changePasswordRequest);
  await changePassword(authDependencies(), accountId, body.currentPassword, body.newPassword);
  return noContent();
});

export const { GET, POST, PATCH, DELETE } = methodNotAllowed(["PUT"], ({ request }) => requireAccount(request));
