import { emailConfirmationRequest } from "@/server/auth/request-schemas";
import { noContent } from "@/server/auth/session-response";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { authDependencies } from "@/server/services/auth-dependencies";
import { confirmEmail } from "@/server/services/email-confirmation-service";

export const POST = apiRoute(async ({ readJson }) => {
  const body = await readJson(emailConfirmationRequest);
  await confirmEmail(authDependencies(), body.email, body.code);
  return noContent();
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
