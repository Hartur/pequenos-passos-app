import { after } from "next/server";
import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { requestDataExport, runDataExportGeneration } from "@/server/services/data-export-service";

/**
 * Requests a copy of the account's data. Answers `202` right away (the body,
 * if any, is ignored, as in Spring) and generates the ZIP after the response.
 */
export const POST = authenticatedRoute(async ({ accountId }) => {
  const db = getDb();
  const response = await requestDataExport(db, accountId);
  after(() => runDataExportGeneration(db, response.id, accountId));
  return Response.json(response, { status: 202 });
});

export const { GET, PUT, PATCH, DELETE } = methodNotAllowed(["POST"], ({ request }) => requireAccount(request));
