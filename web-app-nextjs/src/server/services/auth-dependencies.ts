import "server-only";
import { after } from "next/server";
import { getAccessTokenKey } from "@/server/auth/require-account";
import { getDb, type Database } from "@/server/db/client";
import { getServerEnv } from "@/server/env";
import { createSmtpMailer, type Mailer } from "@/server/mail/mailer";
import { deliver, type OutgoingMail } from "@/server/mail/outbox";

/**
 * What the account and authentication services need. Route handlers build it
 * with `authDependencies()`; tests pass their own database, key and mail outbox.
 */
export interface AuthDependencies {
  db: Database;
  accessTokenKey: Uint8Array;
  /** WEB_BASE_URL, the only base for links in e-mails. */
  webBaseUrl: string;
  /**
   * Sends the e-mails without blocking the response. Services call it only
   * after their transaction commits; failures never reach the caller.
   */
  sendAfterResponse(mails: readonly OutgoingMail[]): void;
}

let mailer: Mailer | undefined;

function getMailer(): Mailer {
  mailer ??= createSmtpMailer(getServerEnv());
  return mailer;
}

export function authDependencies(): AuthDependencies {
  const env = getServerEnv();
  return {
    db: getDb(),
    accessTokenKey: getAccessTokenKey(),
    webBaseUrl: env.WEB_BASE_URL,
    sendAfterResponse(mails) {
      if (mails.length > 0) {
        const target = getMailer();
        after(() => deliver(target, mails));
      }
    },
  };
}
