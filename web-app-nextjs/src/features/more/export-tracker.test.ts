import { describe, expect, it } from "vitest";
import { createSessionStore } from "@/client/auth/session-store";
import { createExportTracker } from "./export-tracker";

describe("ExportTracker", () => {
  it("forgets the request when the person signs out", () => {
    const session = createSessionStore();
    session.signIn("token");
    const tracker = createExportTracker(session);
    tracker.set({ id: "a", status: "PENDING" });

    session.signIn("renewed");
    expect(tracker.get()).not.toBeNull();

    session.signOut("logout");
    expect(tracker.get()).toBeNull();
  });
});
