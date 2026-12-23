import { cronRoute } from "@/server/cron/cron-route";
import { SUBSCRIPTION_TASKS } from "@/server/cron/cron-tasks";

/** Called by the Vercel cron (schedule in vercel.json). */
export const maxDuration = 300;

export const { GET, POST, PUT, PATCH, DELETE } = cronRoute(SUBSCRIPTION_TASKS);
