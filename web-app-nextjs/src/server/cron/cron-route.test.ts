import { describe, expect, it, vi } from "vitest";
import type { Database } from "@/server/db/client";
import { runCronTasks } from "./cron-route";

describe("runCronTasks", () => {
  it("runs every task in order even after one fails, and reports the failure", async () => {
    const error = vi.spyOn(console, "error").mockImplementation(() => {});
    const order: string[] = [];
    const results = await runCronTasks(
      [
        { name: "first", run: async () => (order.push("first"), { done: 1 }) },
        { name: "broken", run: async () => { order.push("broken"); throw new Error("falha"); } },
        { name: "last", run: async () => (order.push("last"), { done: 2 }) },
      ],
      {} as Database,
      BigInt(0),
    );

    expect(order).toEqual(["first", "broken", "last"]);
    expect(results).toEqual([
      { name: "first", ok: true, counts: { done: 1 } },
      { name: "broken", ok: false, counts: {} },
      { name: "last", ok: true, counts: { done: 2 } },
    ]);
    expect(error).toHaveBeenCalledTimes(1);
    error.mockRestore();
  });
});
