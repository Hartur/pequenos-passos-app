import "server-only";
import nodemailer from "nodemailer";
import type { ServerEnv } from "@/server/env";

export interface MailMessage {
  to: string;
  subject: string;
  text: string;
}

/** Sends plain-text e-mails. The SMTP implementation is replaced by a fake in tests. */
export interface Mailer {
  send(message: MailMessage): Promise<void>;
}

type MailSettings = Pick<
  ServerEnv,
  "MAIL_HOST" | "MAIL_PORT" | "MAIL_USERNAME" | "MAIL_PASSWORD" | "MAIL_SMTP_AUTH" | "MAIL_SMTP_STARTTLS" | "MAIL_FROM"
>;

/**
 * SMTP with the same settings as Spring's `spring.mail.*`: authentication only
 * when MAIL_SMTP_AUTH is true, and STARTTLS required when MAIL_SMTP_STARTTLS
 * is true. Nodemailer builds and encodes every header, so no header is
 * assembled from input.
 */
export function createSmtpMailer(settings: MailSettings): Mailer {
  const transport = nodemailer.createTransport({
    host: settings.MAIL_HOST,
    port: settings.MAIL_PORT,
    secure: false,
    requireTLS: settings.MAIL_SMTP_STARTTLS,
    auth: settings.MAIL_SMTP_AUTH ? { user: settings.MAIL_USERNAME ?? "", pass: settings.MAIL_PASSWORD ?? "" } : undefined,
    connectionTimeout: 10_000,
    greetingTimeout: 10_000,
    socketTimeout: 20_000,
    logger: false,
    debug: false,
  });
  return {
    async send(message) {
      await transport.sendMail({ from: settings.MAIL_FROM, to: message.to, subject: message.subject, text: message.text });
    },
  };
}
