import type { MailMessage, Mailer } from "@/server/mail/mailer";

/**
 * Replaces the SMTP mailer in tests, like Spring's `@MockitoBean JavaMailSender`.
 *
 * Usage, at the top of a test file:
 * `vi.mock("@/server/mail/mailer", async () => (await import("../support/fake-mailer")).fakeMailerModule);`
 */
export const sentMails: MailMessage[] = [];
let failures = 0;

/** The next `count` sends fail, as an unreachable SMTP server would. */
export function failNextSends(count: number): void {
  failures = count;
}

export function clearSentMails(): void {
  sentMails.length = 0;
  failures = 0;
}

const fakeMailer: Mailer = {
  async send(message) {
    if (failures > 0) {
      failures--;
      throw new Error("smtp down");
    }
    sentMails.push(message);
  },
};

export const fakeMailerModule = {
  createSmtpMailer: () => fakeMailer,
};
