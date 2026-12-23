import { z } from "zod";
import type { LogData } from "@/server/services/habit-log-service";
import type { HabitData } from "@/server/services/habit-service";
import { HABIT_FREQUENCIES } from "@/domain/habit/habit-frequency";
import { HABIT_LOG_SOURCES } from "@/domain/habit-log/habit-log-source";
import { HABIT_LOG_STATUSES } from "@/domain/habit-log/habit-log-status";
import { jsonText, notBlankText } from "@/server/http/body-schemas";
import {
  hasDigits,
  jsonDecimal,
  jsonEnum,
  jsonInstant,
  jsonInteger,
  jsonIntegerList,
  jsonLocalDate,
  jsonLocalTime,
  jsonLong,
  jsonUuid,
  required,
} from "@/server/http/json-values";

/**
 * Bodies of the habit and log endpoints, with the Bean Validation rules of
 * Spring's `HabitRequest` and `LogRequest`. Unknown properties are ignored,
 * as Jackson does.
 */

const maxLength = (max: number) =>
  jsonText()
    .refine((value) => value.length <= max)
    .nullish()
    .transform((value) => value ?? null);

export const habitRequest = z.object({
  id: jsonUuid(),
  name: notBlankText().refine((value) => value.length <= 80),
  description: maxLength(500),
  category: maxLength(40),
  unit: maxLength(40),
  // @DecimalMin("0.001") @Digits(integer = 9, fraction = 3)
  goal: jsonDecimal().refine((value) => value === null || (value.value >= 0.001 && hasDigits(value, 9, 3))),
  frequency: jsonEnum(HABIT_FREQUENCIES),
  daysOfWeek: jsonIntegerList().refine((value) => value === null || value.length <= 7),
  context: maxLength(500),
  preferredTime: jsonLocalTime(),
  startDate: jsonLocalDate(),
  version: jsonLong(),
});

export type HabitRequest = z.infer<typeof habitRequest>;

export const logRequest = z.object({
  date: required(jsonLocalDate()),
  timezone: maxLength(64),
  status: required(jsonEnum(HABIT_LOG_STATUSES)),
  // @DecimalMin("0") @Digits(integer = 9, fraction = 3)
  quantity: jsonDecimal().refine((value) => value === null || (value.value >= 0 && hasDigits(value, 9, 3))),
  durationMinutes: jsonInteger().refine((value) => value === null || (value >= 0 && value <= 1440)),
  observation: maxLength(1000),
  source: jsonEnum(HABIT_LOG_SOURCES),
  occurredAt: jsonInstant(),
  declaredAt: jsonInstant(),
  version: jsonLong(),
});

export type LogRequest = z.infer<typeof logRequest>;

/** The service input of a habit request. */
export function toHabitData(request: HabitRequest): HabitData {
  return { ...request, goal: request.goal?.text ?? null };
}

/** The service input of a log request. */
export function toLogData(request: LogRequest): LogData {
  return { ...request, quantity: request.quantity?.text ?? null };
}
