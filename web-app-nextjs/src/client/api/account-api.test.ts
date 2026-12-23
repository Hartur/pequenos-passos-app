import { describe, expect, it, vi } from "vitest";
import { createSessionStore } from "../auth/session-store";
import { dataExportStatus, downloadDataExport, subscribe, updateProfile } from "./account-api";
import { createApiClient } from "./api-client";
import { isApiError } from "./api-error";

const ID = "0b8f8c1e-6a52-4a3f-9d2b-3c1f0e7a9b10";

function setup(respond: (url: string) => Response) {
  const calls: Array<{ url: string; headers: Headers; method?: string }> = [];
  const fetch = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    calls.push({ url: String(input), headers: new Headers(init.headers), method: init.method });
    return respond(String(input));
  });
  const api = createApiClient({ session: createSessionStore(), navigate: vi.fn(), fetch: fetch as unknown as typeof globalThis.fetch });
  return { api, calls };
}

describe("account API", () => {
  it("downloads the export as a file, asking for a ZIP", async () => {
    const { api, calls } = setup(() => new Response(new Uint8Array([0x50, 0x4b, 3, 4]), { headers: { "content-type": "application/zip" } }));
    const blob = await downloadDataExport(api, ID);
    expect(new Uint8Array(await blob.arrayBuffer())).toEqual(new Uint8Array([0x50, 0x4b, 3, 4]));
    expect(calls[0].url).toBe(`/api/v1/me/data-requests/${ID}/download`);
    expect(calls[0].headers.get("Accept")).toBe("application/zip, application/problem+json");
  });

  it("never puts an id that is not a UUID in the path", async () => {
    const { api, calls } = setup(() => new Response(null, { status: 204 }));
    for (const id of ["../habits", "a/b", "x?y=1", ""]) {
      const error = await dataExportStatus(api, id).catch((err: unknown) => err);
      expect(isApiError(error, 404, "DATA_EXPORT_NOT_FOUND")).toBe(true);
      await expect(downloadDataExport(api, id)).rejects.toBeDefined();
    }
    expect(calls).toEqual([]);
  });

  it("announces profile and plan changes only after success", async () => {
    let ok = true;
    const { api } = setup(() =>
      ok
        ? Response.json({ status: "ACTIVE", paymentSimulated: true, hiddenHabitCount: 0 })
        : Response.json({ code: "X" }, { status: 409, headers: { "content-type": "application/problem+json" } }),
    );
    const listener = vi.fn();
    api.onAccountChanged(listener);
    await subscribe(api);
    await updateProfile(api, "Ana", "America/Sao_Paulo");
    expect(listener).toHaveBeenCalledTimes(2);
    ok = false;
    await expect(subscribe(api)).rejects.toBeDefined();
    expect(listener).toHaveBeenCalledTimes(2);
  });
});
