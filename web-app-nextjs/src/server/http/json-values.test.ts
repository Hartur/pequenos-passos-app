import { describe, expect, it } from "vitest";
import { z } from "zod";
import {
  hasDigits,
  jsonDecimal,
  jsonEnum,
  jsonInstant,
  jsonInteger,
  jsonIntegerList,
  jsonLocalDate,
  jsonLocalTime,
  jsonUuid,
  required,
  parseDecimal,
} from "./json-values";
import { ProblemError, readJsonBody } from "./request-body";
import { epochMicrosToIso } from "@/server/time/micro-instant";

const schema = z.object({
  id: jsonUuid(),
  date: required(jsonLocalDate()),
  time: jsonLocalTime(),
  at: jsonInstant(),
  goal: jsonDecimal().refine((value) => hasDigits(value, 9, 3)),
  minutes: jsonInteger(),
  status: jsonEnum(["DONE", "NOT_DONE"] as const),
  days: jsonIntegerList(),
});

async function read(body: unknown) {
  const request = new Request("http://localhost/x", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  return readJsonBody(request, schema, "/x");
}

async function problemOf(body: unknown) {
  try {
    await read(body);
  } catch (error) {
    if (error instanceof ProblemError) return error.problem;
    throw error;
  }
  throw new Error("expected a problem");
}

describe("Jackson-like binding", () => {
  it("binds valid values and absent fields as null", async () => {
    const value = await read({
      id: "ABCDEF01-2345-6789-ABCD-EF0123456789",
      date: " 2026-12-22 ",
      time: "08:00",
      at: "2026-12-22T10:15:30.1234567+03:00",
      goal: "1.500",
      minutes: 15.9,
      status: 1,
      days: [1, null, "3"],
    });
    expect(value).toEqual({
      id: "abcdef01-2345-6789-abcd-ef0123456789",
      date: "2026-12-22",
      time: "08:00:00",
      at: expect.any(BigInt),
      goal: { text: "1.5", integerDigits: 1, fractionDigits: 3, value: 1.5 },
      minutes: 15,
      status: "NOT_DONE",
      days: [1, null, 3],
    });
    expect(epochMicrosToIso(value.at as bigint)).toBe("2026-12-22T07:15:30.123456Z");
    expect(await read({ date: "2026-01-01" })).toMatchObject({ id: null, time: null, at: null, goal: null, days: null });
  });

  it.each([
    { id: "not-a-uuid" },
    { date: "2026-02-30" },
    { time: "25:00" },
    { at: "yesterday" },
    { goal: "ten" },
    { goal: true },
    { minutes: "1.5" },
    { minutes: 2_147_483_648 },
    { status: "LATER" },
    { days: 1 },
    { days: [{}] },
    { id: {} },
  ])("answers HTTP_400 for unbindable %o", async (fields) => {
    const problem = await problemOf({ date: "2026-12-22", ...fields });
    expect(problem.code).toBe("HTTP_400");
  });

  it("answers VALIDATION_FAILED with the field name for broken rules", async () => {
    const missing = await problemOf({});
    expect(missing.code).toBe("VALIDATION_FAILED");
    expect(missing.fields).toEqual(["date"]);

    const digits = await problemOf({ date: "2026-12-22", goal: 0.0001 });
    expect(digits.code).toBe("VALIDATION_FAILED");
    expect(digits.fields).toEqual(["goal"]);
  });
});

describe("parseDecimal", () => {
  it("counts digits from the written scale, like @Digits on a BigDecimal", () => {
    expect(parseDecimal("1.5000")).toMatchObject({ text: "1.5", fractionDigits: 4, integerDigits: 1 });
    expect(parseDecimal("10.000")).toMatchObject({ text: "10", fractionDigits: 3, integerDigits: 2 });
    expect(parseDecimal("1e3")).toMatchObject({ text: "1000", fractionDigits: 0, integerDigits: 4 });
    expect(parseDecimal("0.001")).toMatchObject({ text: "0.001", fractionDigits: 3, integerDigits: -2 });
    expect(parseDecimal("-12.340")).toMatchObject({ text: "-12.34", value: -12.34, fractionDigits: 3 });
    expect(parseDecimal("1e-7")).toMatchObject({ text: "0.0000001", fractionDigits: 7 });
    expect(parseDecimal("000")).toMatchObject({ text: "0", integerDigits: 1, fractionDigits: 0 });
    expect(parseDecimal("1..2")).toBeNull();
  });
});
