import { customType } from "drizzle-orm/pg-core";

/** PostgreSQL `bytea`, which `drizzle-kit pull` cannot introspect yet. postgres.js maps it to Buffer. */
export const bytea = customType<{ data: Buffer; driverData: Buffer }>({
  dataType() {
    return "bytea";
  },
});
