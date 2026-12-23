import "server-only";
import { z } from "zod";
import { DEFAULT_SUBSCRIPTION_PERIOD, parseSubscriptionPeriod } from "@/domain/subscription/subscription-period-policy";
import { parseDuration } from "@/domain/time/duration";
import { enforceDatabaseTls } from "@/server/db/tls";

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
  }, "deve ser uma URL postgres:// ou postgresql://")
  .refine((value) => enforceDatabaseTls(value).ok, "um host remoto exige TLS (sslmode ausente, require ou verify-full)");

const STANDARD_BASE64 = /^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}(?:==)?|[A-Za-z0-9+/]{3}=?)?$/;

/**
 * Same rule as Spring's AccessTokenService: standard Base64 decoding to at
 * least 256 bits, so one secret signs tokens both APIs accept.
 */
const jwtSecret = z
  .string()
  .refine((value) => STANDARD_BASE64.test(value), "deve ser uma chave Base64 válida")
  .refine((value) => Buffer.from(value, "base64").length >= 32, "deve conter pelo menos 256 bits");

const booleanFlag = (defaultValue: boolean) =>
  z
    .enum(["true", "false"], { message: "deve ser true ou false" })
    .default(defaultValue ? "true" : "false")
    .transform((value) => value === "true");

/** Base for e-mail links: an http(s) origin with an optional path, without query or fragment. */
const webBaseUrl = z
  .string()
  .refine((value) => {
    try {
      const url = new URL(value);
      return (url.protocol === "https:" || url.protocol === "http:") && url.search === "" && url.hash === "" && url.username === "" && url.password === "";
    } catch {
      return false;
    }
  }, "deve ser uma URL http(s) sem query, fragmento ou credenciais")
  .transform((value) => value.replace(/\/+$/, ""));

/** Rejects line breaks, so the value can never inject mail headers. */
const singleLine = z.string().refine((value) => !/[\r\n]/.test(value), "não pode conter quebras de linha");

/** `SUBSCRIPTION_PERIOD` in the Spring formats (`30d`, `5m`, `PT5M`), as milliseconds. */
const subscriptionPeriod = z.string().transform((value, context) => {
  try {
    return parseSubscriptionPeriod(value);
  } catch {
    context.addIssue({ code: "custom", message: "deve ser uma duração positiva (30d, 5m, PT5M)" });
    return z.NEVER;
  }
});

/** A positive duration in the Spring formats (`P90D`, `90d`), as milliseconds. */
const positiveDuration = z.string().transform((value, context) => {
  const millis = parseDuration(value);
  if (millis === null || millis <= 0) {
    context.addIssue({ code: "custom", message: "deve ser uma duração positiva (P90D, 90d)" });
    return z.NEVER;
  }
  return millis;
});

/**
 * Secret the Vercel cron sends as `Authorization: Bearer <CRON_SECRET>`. Only
 * letters and digits (it travels in a header), at least 32 characters.
 * Optional: without it, the cron routes refuse every call.
 */
const cronSecret = z
  .string()
  .refine((value) => /^[A-Za-z0-9]{32,}$/.test(value), "deve ter pelo menos 32 letras ou números");

/** A duration as Spring Boot reads it (`10m`, `1h`, `PT10M`), in milliseconds. */
const springDuration = (defaultValue: string) =>
  z
    .string()
    .default(defaultValue)
    .transform((value, context) => {
      const millis = parseDuration(value);
      if (millis === null || millis < 0) {
        context.addIssue({ code: "custom", message: "deve ser uma duração não negativa (por exemplo 10m, 1h ou PT10M)" });
        return z.NEVER;
      }
      return millis;
    });

/** Default of WEB_BASE_URL outside Vercel: the local `next dev` server. */
const LOCAL_WEB_BASE_URL = "http://localhost:3000";

/** Vercel deployments; `development` is `vercel dev` or `vercel env pull` on a local machine. */
function isDeployedVercelEnv(value: string | undefined): boolean {
  return value === "production" || value === "preview";
}

/** SMTP over implicit TLS (SMTPS): the connection is encrypted from the start. */
export const SMTPS_PORT = 465;

const serverEnvSchema = z.object({
  DATABASE_URL: postgresUrl,
  DATABASE_POOL_MAX: z.coerce.number().int().min(1).max(50).default(5),
  SECURITY_JWT_SECRET: jwtSecret,
  /** `false` only for local HTTP without a secure context; production always uses `true`. */
  SECURE_COOKIES: booleanFlag(true),
  /** Required on Vercel; the localhost default is only for local development and tests. */
  WEB_BASE_URL: webBaseUrl.optional(),
  /** Set by Vercel (`production`, `preview`, `development`) in its builds and functions. */
  VERCEL_ENV: z.string().optional(),
  MAIL_HOST: singleLine.default("localhost"),
  MAIL_PORT: z.coerce.number().int().min(1).max(65535).default(1025),
  MAIL_USERNAME: singleLine.optional(),
  MAIL_PASSWORD: z.string().optional(),
  MAIL_SMTP_AUTH: booleanFlag(false),
  MAIL_SMTP_STARTTLS: booleanFlag(false),
  MAIL_FROM: singleLine.default("no-reply@pequenos-passos.app"),
  /** Length of a premium period, in milliseconds (Spring's `subscription.period`). */
  SUBSCRIPTION_PERIOD: subscriptionPeriod.prefault(DEFAULT_SUBSCRIPTION_PERIOD),
  /** How long sync removal markers are kept, in milliseconds (Spring's `sync.tombstone-retention`). */
  SYNC_TOMBSTONE_RETENTION: positiveDuration.prefault("P90D"),
  CRON_SECRET: cronSecret.optional(),
  /** Spring's `data-export.recovery.stale-after`: pending exports older than this are generated again. */
  DATA_EXPORT_RECOVERY_STALE_AFTER: springDuration("10m"),
  /** Spring's `data-export.recovery.fail-after`: pending exports older than this are marked FAILED. */
  DATA_EXPORT_RECOVERY_FAIL_AFTER: springDuration("1h"),
}).refine((env) => env.DATA_EXPORT_RECOVERY_FAIL_AFTER > env.DATA_EXPORT_RECOVERY_STALE_AFTER, {
  path: ["DATA_EXPORT_RECOVERY_FAIL_AFTER"],
  message: "deve ser maior que DATA_EXPORT_RECOVERY_STALE_AFTER",
}).refine((env) => !env.MAIL_SMTP_AUTH || env.MAIL_SMTP_STARTTLS || env.MAIL_PORT === SMTPS_PORT, {
  // Credentials never travel in plain text: STARTTLS required, or implicit TLS on port 465.
  path: ["MAIL_SMTP_STARTTLS"],
  message: "deve ser true quando MAIL_SMTP_AUTH=true, salvo na porta 465 (TLS implícito)",
}).refine((env) => env.VERCEL_ENV === undefined || env.WEB_BASE_URL !== undefined, {
  // On Vercel, e-mail links must point to the deployed domain, never to the local default.
  path: ["WEB_BASE_URL"],
  message: "é obrigatória na Vercel (VERCEL_ENV definida)",
}).refine((env) => !isDeployedVercelEnv(env.VERCEL_ENV) || env.WEB_BASE_URL === undefined || env.WEB_BASE_URL.startsWith("https://"), {
  path: ["WEB_BASE_URL"],
  message: "deve usar https:// nos deploys da Vercel (production e preview)",
}).transform((env) => ({ ...env, WEB_BASE_URL: env.WEB_BASE_URL ?? LOCAL_WEB_BASE_URL }));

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
    // Cross-variable rules (custom issues) explain themselves even when the variable is absent.
    const missing = (source[name] === undefined || source[name] === "") && issue.code !== "custom";
    return missing ? `${name} (ausente)` : `${name} (${issue.message})`;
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
