import { describe, expect, it } from "vitest";
import type { PlanInfo, Profile } from "../api/models";
import { accountLabels } from "./account-labels";

const profile = (displayName: string): Profile => ({ id: "1", email: "pessoa@example.com", displayName, timezone: "America/Sao_Paulo" });
const plan = (type: PlanInfo["plan"]): PlanInfo => ({ plan: type, limits: {}, usage: { activeHabits: 0, dailyLogs: 0 } });

describe("accountLabels", () => {
  it("shows the name and the plan", () => {
    expect(accountLabels(profile("  Ana Souza "), plan("PREMIUM"), false)).toEqual({
      name: "Ana Souza",
      nameLabel: "Ana Souza",
      planLabel: "Plano Premium",
      premium: true,
    });
    expect(accountLabels(profile("Ana"), plan("FREE"), false).planLabel).toBe("Plano Gratuito");
  });

  it("uses a generic label for a profile without a name", () => {
    expect(accountLabels(profile("  "), null, false)).toMatchObject({ name: null, nameLabel: "Sua conta" });
  });

  it("explains loading and failures", () => {
    expect(accountLabels(null, null, true)).toMatchObject({ nameLabel: "Carregando…", planLabel: "" });
    expect(accountLabels(null, null, false)).toMatchObject({ nameLabel: "Conta indisponível", planLabel: "Plano indisponível" });
  });
});
