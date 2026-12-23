import "server-only";
import type { MailMessage } from "./mailer";

/**
 * The account e-mails, with the same pt-BR text as Spring's SMTP senders.
 * Links are built only from WEB_BASE_URL, with the query encoded by
 * URLSearchParams, so nothing from the request can change the host or path.
 */

export function webLink(webBaseUrl: string, path: "/confirmar-email" | "/redefinir-senha", email: string, code: string): string {
  const query = new URLSearchParams({ email, code });
  return `${webBaseUrl.replace(/\/+$/, "")}${path}?${query.toString()}`;
}

export function emailConfirmationMessage(email: string, code: string, webBaseUrl: string): MailMessage {
  const url = webLink(webBaseUrl, "/confirmar-email", email, code);
  return {
    to: email,
    subject: "Confirme seu e-mail",
    text:
      `Seu código de confirmação: ${code}\n\nDigite o código na tela do Pequenos Passos ou abra este link para continuar: ${url}` +
      "\n\nO código vale por 30 minutos." +
      "\n\nSe você não criou esta conta, ignore esta mensagem.",
  };
}

export function passwordResetMessage(email: string, code: string, webBaseUrl: string): MailMessage {
  const url = webLink(webBaseUrl, "/redefinir-senha", email, code);
  return {
    to: email,
    subject: "Redefinição de senha",
    text:
      `Seu código de redefinição de senha: ${code}\n\nDigite o código na tela do Pequenos Passos ou abra este link para continuar: ${url}` +
      "\n\nO código vale por 30 minutos." +
      "\n\nSe você não solicitou esta redefinição, ignore esta mensagem.",
  };
}
