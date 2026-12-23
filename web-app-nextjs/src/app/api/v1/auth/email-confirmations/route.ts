import { emailRequest } from "@/server/auth/request-schemas";
import { noContent } from "@/server/auth/session-response";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { authDependencies } from "@/server/services/auth-dependencies";
import { resendEmailConfirmation } from "@/server/services/email-confirmation-service";

/** Always 204, whether or not the account exists, is confirmed or may receive a new code now. */
export const POST = apiRoute(async ({ readJson }) => {
  const body = await readJson(emailRequest);
  await resendEmailConfirmation(authDependencies(), body.email);
  return noContent();
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
