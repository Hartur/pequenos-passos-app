import { describe, expect, it } from "vitest";
import { isAuthorizedCronRequest } from "./cron-auth";

const SECRET = "a1".repeat(32);

describe("isAuthorizedCronRequest", () => {
  it("accepts only the exact bearer header", () => {
    expect(isAuthorizedCronRequest(`Bearer ${SECRET}`, SECRET)).toBe(true);
    for (const header of [null, "", SECRET, `bearer ${SECRET}`, `Bearer ${SECRET} `, `Bearer ${SECRET}x`, "Bearer "]) {
      expect(isAuthorizedCronRequest(header, SECRET)).toBe(false);
    }
  });

  it("refuses every call when the secret is not configured", () => {
    for (const secret of [undefined, ""]) {
      expect(isAuthorizedCronRequest("Bearer ", secret)).toBe(false);
      expect(isAuthorizedCronRequest("Bearer undefined", secret)).toBe(false);
    }
  });
});
