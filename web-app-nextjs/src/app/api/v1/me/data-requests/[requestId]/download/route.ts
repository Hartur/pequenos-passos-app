import { getDb } from "@/server/db/client";
import { authenticatedRoute, requireAccount } from "@/server/auth/require-account";
import { methodNotAllowed } from "@/server/http/method-not-allowed";
import { pathUuid } from "@/server/http/request-params";
import { downloadDataExport } from "@/server/services/data-export-service";

type Params = { requestId: string };

/**
 * Downloads the ZIP of a ready export with Spring's headers. The file name is
 * fixed and carries only the validated request id. The cache headers are
 * those Spring Security adds to every response: the file holds personal data.
 */
export const GET = authenticatedRoute<Params>(async ({ accountId, params, path }) => {
  const requestId = pathUuid((await params).requestId, "requestId", path);
  const { bytes, requestId: id } = await downloadDataExport(getDb(), accountId, requestId);
  return new Response(bytes as Uint8Array<ArrayBuffer>, {
    status: 200,
    headers: {
      "Content-Type": "application/zip",
      "Content-Disposition": `attachment; filename="dados-pequenos-passos-${id}.zip"`,
      "Content-Length": String(bytes.byteLength),
      "Cache-Control": "no-cache, no-store, max-age=0, must-revalidate",
      Pragma: "no-cache",
      Expires: "0",
    },
  });
});

export const { POST, PUT, PATCH, DELETE } = methodNotAllowed(["GET"], ({ request }) => requireAccount(request));
