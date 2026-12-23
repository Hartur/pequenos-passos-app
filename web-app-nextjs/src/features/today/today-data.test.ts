import { describe, expect, it, vi } from "vitest";
import { createApiClient } from "@/client/api/api-client";
import { createSessionStore } from "@/client/auth/session-store";
import { loadToday, weekStates, type TodaySnapshot } from "./today-data";

const habit = (id: string, startDate = "2026-12-01") => ({ id, name: id, frequency: "DAILY" as const, daysOfWeek: [], startDate });

function json(body: unknown): Response {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

describe("today data", () => {
  it("loads the week report and the records of each scheduled habit", async () => {
    const urls: string[] = [];
    const fetch = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      urls.push(url);
      if (url === "/api/v1/habits") return json([habit("a"), habit("future", "2026-12-20")]);
      if (url.startsWith("/api/v1/reports/daily")) return json({ habits: [] });
      return json([]);
    });
    const api = createApiClient({ session: createSessionStore(), navigate: vi.fn(), fetch: fetch as unknown as typeof globalThis.fetch });

    const snapshot = await loadToday(api, "2026-12-16");

    expect(urls).toContain("/api/v1/reports/daily?from=2026-12-14&to=2026-12-20");
    expect(urls).toContain("/api/v1/habits/a/logs?from=2026-12-16&to=2026-12-16");
    expect(urls.some((url) => url.includes("/habits/future/logs"))).toBe(false);
    expect(snapshot.items.map((item) => item.habit.id)).toEqual(["a"]);
  });

  it("takes the last status of each day, using the loaded records for the selected one", () => {
    const snapshot: TodaySnapshot = {
      date: "2026-12-15",
      habits: [habit("a")],
      items: [{ habit: habit("a"), logs: [{ id: "1", habitId: "a", date: "2026-12-15", status: "NOT_DONE" }] }],
      report: [
        {
          id: "a",
          name: "a",
          frequency: "DAILY",
          daysOfWeek: [],
          archived: false,
          days: [
            { date: "2026-12-14", statuses: ["NOT_DONE", "DONE"] },
            { date: "2026-12-15", statuses: ["DONE"] },
          ],
        },
      ],
    };

    expect(weekStates(snapshot, ["2026-12-14", "2026-12-15", "2026-12-16"])).toEqual(["done", "not-done", "none"]);
  });
});
