import { after } from "next/server";
import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid } from "@/server/http/request-params";
import { getDataExport, recoverDataExport } from "@/server/services/data-export-service";

type Params = { requestId: string };

/** Status of a data export of the account; a request whose generation was lost is recovered after the response. */
export const GET = authenticatedRoute<Params>(async ({ accountId, params, path }) => {
  const requestId = pathUuid((await params).requestId, "requestId", path);
  const db = getDb();
  const { response, stale } = await getDataExport(db, accountId, requestId);
  if (stale) {
    after(() => recoverDataExport(db, accountId, requestId));
  }
  return Response.json(response);
});

export const { POST, PUT, PATCH, DELETE } = methodNotAllowed(["GET"], ({ request }) => requireAccount(request));
