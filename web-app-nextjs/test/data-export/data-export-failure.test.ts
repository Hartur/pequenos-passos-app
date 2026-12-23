import { describe, expect, it, vi } from "vitest";
import * as requests from "@/app/api/v1/me/data-requests/route";
import { call, setupApiTestDatabase } from "../support/api";
import { flushAfter } from "../support/next-server-mock";
import { createAccount } from "../habits/support";

vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);
vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);
vi.mock("@/server/services/data-export-zip", () => ({
  buildDataExportZip: async () => {
    throw new TypeError("secret habit content and person@example.com");
  },
}));

const harness = setupApiTestDatabase();

describe("data export generation failure", () => {
  it("marks the request FAILED, logs no personal data and lets the person request again", async () => {
    const account = await createAccount(harness.database);
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    try {
      const requested = await call(requests.POST, "POST", "/api/v1/me/data-requests", { token: account.token, body: {} });
      expect(requested.status).toBe(202);
      const { id } = await requested.json();
      await flushAfter();

      const [row] = await harness.database.client<{ status: string; file_bytes: Buffer | null }[]>`
        SELECT status, file_bytes FROM app.data_export_request WHERE id = ${id}`;
      expect(row).toEqual({ status: "FAILED", file_bytes: null });
      const logged = warn.mock.calls.flat().join("\n");
      expect(logged).toContain(`requestId=${id}`);
      expect(logged).toContain("errorType=TypeError");
      expect(logged).not.toContain("secret");
      expect(logged).not.toContain("example.com");
    } finally {
      warn.mockRestore();
    }

    const retried = await call(requests.POST, "POST", "/api/v1/me/data-requests", { token: account.token, body: {} });
    expect(retried.status).toBe(202);
  });
});
