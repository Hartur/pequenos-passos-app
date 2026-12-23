/**
 * Stand-in for `next/server` in tests that call route handlers directly,
 * outside Next's request scope. `after()` tasks run in the background, like
 * after a response; `flushAfter()` waits for them.
 *
 * Usage, at the top of a test file:
 * `vi.mock("next/server", async () => (await import("../support/next-server-mock")).nextServerMock);`
 */
const pending: Promise<unknown>[] = [];

export const nextServerMock = {
  connection: async () => {},
  after: (task: () => unknown) => {
    pending.push(Promise.resolve().then(task));
  },
};

export async function flushAfter(): Promise<void> {
  while (pending.length > 0) {
    await Promise.allSettled(pending.splice(0));
  }
}
