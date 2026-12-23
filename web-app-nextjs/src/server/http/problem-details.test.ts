import { describe, expect, it } from "vitest";
import { z } from "zod";
import { ApiError } from "./api-error";
import {
  httpProblem,
  internalErrorProblem,
  invalidFields,
  problemDetails,
  problemResponse,
  validationProblem,
} from "./problem-details";

describe("problemDetails", () => {
  it("emits the Spring fields in order, with code and extra properties at the top level", () => {
    const problem = problemDetails({
      status: 409,
      title: "Não foi possível concluir a solicitação.",
      detail: "Limite atingido.",
      code: "PLAN_LIMIT_ACTIVE_HABITS",
      instance: "/api/v1/habits",
      properties: { limit: 1 },
    });

    expect(JSON.stringify(problem)).toBe(
      JSON.stringify({
        type: "about:blank",
        title: "Não foi possível concluir a solicitação.",
        status: 409,
        detail: "Limite atingido.",
        instance: "/api/v1/habits",
        code: "PLAN_LIMIT_ACTIVE_HABITS",
        limit: 1,
      }),
    );
  });

  it("does not let extra properties override the standard fields", () => {
    const problem = problemDetails({
      status: 400,
      title: "t",
      detail: "d",
      code: "C",
      instance: "/x",
      properties: { status: 200, code: "OTHER", type: "https://evil.example" },
    });

    expect(problem).toMatchObject({ status: 400, code: "C", type: "about:blank" });
  });
});

describe("ApiError", () => {
  it("renders like Spring's ApiException handler", () => {
    const error = new ApiError(409, "PLAN_LIMIT_DAILY_LOGS", "Limite diário atingido.", { limit: 3 });

    expect(error.toProblem("/api/v1/habits/1/logs/2")).toEqual({
      type: "about:blank",
      title: "Não foi possível concluir a solicitação.",
      status: 409,
      detail: "Limite diário atingido.",
      instance: "/api/v1/habits/1/logs/2",
      code: "PLAN_LIMIT_DAILY_LOGS",
      limit: 3,
    });
  });
});

describe("internalErrorProblem", () => {
  it("uses INTERNAL_ERROR with the fixed Spring message", () => {
    expect(internalErrorProblem("/api/v1/me")).toEqual({
      type: "about:blank",
      title: "Erro interno.",
      status: 500,
      detail: "Ocorreu um erro interno. Tente novamente mais tarde.",
      instance: "/api/v1/me",
      code: "INTERNAL_ERROR",
    });
  });
});

describe("httpProblem", () => {
  it("codes framework errors as HTTP_<status> with the reason phrase as title", () => {
    expect(httpProblem(404, "x", "/api/v1/nope")).toMatchObject({
      status: 404,
      title: "Not Found",
      code: "HTTP_404",
    });
  });
});

describe("validationProblem", () => {
  const schema = z.object({
    email: z.email(),
    password: z.string().min(8),
    items: z.array(z.object({ name: z.string().max(3) })),
  });

  it("lists distinct field paths in Spring notation and never the rejected values", () => {
    const result = schema.safeParse({
      email: "not-an-email",
      password: "short-secret",
      items: [{ name: "ok" }, { name: "too long" }],
    });
    if (result.success) {
      throw new Error("expected failure");
    }
    const problem = validationProblem(result.error, "/api/v1/auth/register");

    expect(problem).toEqual({
      type: "about:blank",
      title: "Não foi possível concluir a solicitação.",
      status: 400,
      detail: "Os dados enviados são inválidos.",
      instance: "/api/v1/auth/register",
      code: "VALIDATION_FAILED",
      fields: ["email", "items[1].name"],
    });
    expect(JSON.stringify(problem)).not.toContain("not-an-email");
  });

  it("deduplicates repeated fields", () => {
    const result = z
      .object({ name: z.string().min(5).regex(/^[0-9]+$/) })
      .safeParse({ name: "ab" });
    if (result.success) {
      throw new Error("expected failure");
    }

    expect(invalidFields(result.error)).toEqual(["name"]);
  });
});

describe("problemResponse", () => {
  it("uses application/problem+json and the problem status", async () => {
    const response = problemResponse(httpProblem(400, "Failed to read request", "/x"));

    expect(response.status).toBe(400);
    expect(response.headers.get("content-type")).toBe("application/problem+json");
    expect(await response.json()).toMatchObject({ code: "HTTP_400" });
  });
});
