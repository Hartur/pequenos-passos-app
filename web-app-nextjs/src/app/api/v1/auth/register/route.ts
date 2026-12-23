import { registerRequest } from "@/server/auth/request-schemas";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { registerPending } from "@/server/services/auth-service";
import { authDependencies } from "@/server/services/auth-dependencies";

export const POST = apiRoute(async ({ readJson }) => {
  const body = await readJson(registerRequest);
  await registerPending(authDependencies(), {
    email: body.email,
    password: body.password,
    displayName: body.displayName ?? null,
    timezone: body.timezone ?? null,
    acceptedTermsVersion: body.acceptedTermsVersion ?? null,
  });
  return new Response(null, { status: 201 });
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
