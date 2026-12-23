import { resolveClientType, sessionResponse } from "@/server/auth/session-response";
import { loginRequest } from "@/server/auth/request-schemas";
import { getServerEnv } from "@/server/env";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { apiRoute } from "@/server/http/route";
import { login } from "@/server/services/auth-service";
import { authDependencies } from "@/server/services/auth-dependencies";

export const POST = apiRoute(async ({ request, readJson }) => {
  const body = await readJson(loginRequest);
  const tokens = await login(authDependencies(), body.email, body.password);
  return sessionResponse(resolveClientType(body.clientType, request), tokens, getServerEnv().SECURE_COOKIES);
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"]);
