import { isDatabaseUp } from "@/server/health/database-health";
import { apiRoute } from "@/server/http/route";

/**
 * Public health endpoint, compatible with Spring Actuator's `/actuator/health`:
 * `{"status":"UP"}` (200) or `{"status":"DOWN"}` (503), without details.
 */
export const GET = apiRoute(async () => {
  const up = await isDatabaseUp();
  return Response.json(
    { status: up ? "UP" : "DOWN" },
    { status: up ? 200 : 503, headers: { "Cache-Control": "no-store" } },
  );
});
