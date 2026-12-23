import "server-only";
import type { MailMessage, Mailer } from "./mailer";

/** What an e-mail is for, used only in failure logs (never the address or the code). */
export type MailPurpose = "email-confirmation" | "password-reset";

export interface OutgoingMail {
  purpose: MailPurpose;
  message: MailMessage;
}

const FAILURE_LOG: Record<MailPurpose, string> = {
  "email-confirmation": "Falha ao enviar e-mail de confirmação",
  "password-reset": "Falha ao enviar e-mail de redefinição de senha",
};

/**
 * Sends the e-mails without affecting the caller: a failure is logged with the
 * error class only (SMTP errors can quote the recipient) and never rethrown,
 * since the code is already stored and the user can ask for a new e-mail.
 */
export async function deliver(mailer: Mailer, mails: readonly OutgoingMail[]): Promise<void> {
  for (const mail of mails) {
    try {
      await mailer.send(mail.message);
    } catch (error) {
      const name = error instanceof Error ? error.name : typeof error;
      console.warn(`${FAILURE_LOG[mail.purpose]}: ${name}`);
    }
  }
}
