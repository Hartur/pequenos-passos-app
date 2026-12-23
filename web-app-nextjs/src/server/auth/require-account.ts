import "server-only";
import { getServerEnv } from "@/server/env";
import { ResponseError } from "@/server/http/api-error";
import { apiRoute, type ApiContext } from "@/server/http/route";
import { accessTokenKey, verifyAccessToken } from "./access-token";

const BEARER_PREFIX = "Bearer ";

let cachedKey: { secret: string; key: Uint8Array } | undefined;

/** The access token signing key from SECURITY_JWT_SECRET. */
export function getAccessTokenKey(): Uint8Array {
  const secret = getServerEnv().SECURITY_JWT_SECRET;
  if (cachedKey?.secret !== secret) {
    cachedKey = { secret, key: accessTokenKey(secret) };
  }
  return cachedKey.key;
}

/**
 * Spring's entry point (`HttpStatusEntryPoint(UNAUTHORIZED)`) answers only the
 * status: no body and no Problem Details. Clients react to the 401 status.
 */
export function unauthorizedResponse(): Response {
  return new Response(null, { status: 401 });
}

/**
 * The authenticated account id from `Authorization: Bearer <access token>`.
 * Without a valid token it throws, and `apiRoute` answers 401 with no body,
 * as Spring does. Like Spring's filter it checks only the token, not the
 * database: services answer `INVALID_CREDENTIALS` for an account that no
 * longer exists. The `Bearer ` prefix is case-sensitive, as in Spring.
 */
export async function requireAccount(request: Request): Promise<string> {
  const authorization = request.headers.get("authorization");
  if (authorization?.startsWith(BEARER_PREFIX)) {
    const accountId = await verifyAccessToken(getAccessTokenKey(), authorization.slice(BEARER_PREFIX.length));
    if (accountId !== null) {
      return accountId;
    }
  }
  throw new ResponseError(unauthorizedResponse);
}

export interface AuthenticatedContext<Params> extends ApiContext<Params> {
  /** Id of the account of the access token. Filter every query by it. */
  accountId: string;
}

/**
 * `apiRoute` for protected endpoints: authenticates before anything else
 * (before reading the body, as Spring's filter does) and hands the account id
 * to the handler. Per-request account checks go in the services, which
 * receive the account id.
 */
export function authenticatedRoute<Params = unknown>(
  handler: (context: AuthenticatedContext<Params>) => Promise<Response>,
) {
  return apiRoute<Params>(async (context) => {
    const accountId = await requireAccount(context.request);
    return handler({ ...context, accountId });
  });
}
