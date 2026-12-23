import "server-only";
import { z } from "zod";

const postgresUrl = z
  .string()
  .min(1)
  .refine((value) => {
    try {
      const protocol = new URL(value).protocol;
      return protocol === "postgres:" || protocol === "postgresql:";
    } catch {
      return false;
    }
  }, "deve ser uma URL postgres:// ou postgresql://");

const serverEnvSchema = z.object({
  DATABASE_URL: postgresUrl,
  DATABASE_POOL_MAX: z.coerce.number().int().min(1).max(50).default(5),
});

export type ServerEnv = z.infer<typeof serverEnvSchema>;

export class InvalidEnvironmentError extends Error {
  constructor(readonly variables: string[], details: string[]) {
    super(`Variáveis de ambiente inválidas ou ausentes: ${details.join("; ")}`);
    this.name = "InvalidEnvironmentError";
  }
}

/**
 * Validates the given variables. Error messages name the variables and the
 * reason, never the received values, so secrets cannot leak into logs.
 */
export function parseServerEnv(source: Record<string, string | undefined>): ServerEnv {
  const blankAsMissing = Object.fromEntries(
    Object.entries(source).map(([key, value]) => [key, value === "" ? undefined : value]),
  );
  const result = serverEnvSchema.safeParse(blankAsMissing);
  if (result.success) {
    return result.data;
  }
  const variables = [...new Set(result.error.issues.map((issue) => String(issue.path[0])))];
  const details = result.error.issues.map((issue) => {
    const name = String(issue.path[0]);
    return source[name] === undefined || source[name] === "" ? `${name} (ausente)` : `${name} (${issue.message})`;
  });
  throw new InvalidEnvironmentError(variables, details);
}

let cached: ServerEnv | undefined;

/**
 * Returns the validated environment, validating it on first use. Validation is
 * lazy so `next build` works without secrets; the first request that needs the
 * environment fails fast with a clear message.
 */
export function getServerEnv(): ServerEnv {
  cached ??= parseServerEnv(process.env);
  return cached;
}
