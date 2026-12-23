import { passwordResetConfirmation } from "@/server/auth/request-schemas";
import { noContent } from "@/server/auth/session-response";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { authDependencies } from "@/server/services/auth-dependencies";
import { confirmPasswordReset } from "@/server/services/password-reset-service";

export const POST = apiRoute(async ({ readJson }) => {
  const body = await readJson(passwordResetConfirmation);
  await confirmPasswordReset(authDependencies(), body.email, body.code, body.newPassword);
  return noContent();
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
