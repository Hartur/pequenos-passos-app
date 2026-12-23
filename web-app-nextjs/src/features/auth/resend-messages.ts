export type ResendPurpose = "email-confirmation" | "password-reset";

/** A API responde igual quando não envia, então a mensagem não afirma que o e-mail saiu. */
export const RESEND_MESSAGES: Record<ResendPurpose, string> = {
  "email-confirmation": "Pedido recebido. Se houver uma conta pendente para este e-mail, um novo código chegará em instantes.",
  "password-reset": "Pedido recebido. Se houver uma conta para este e-mail, um novo código chegará em instantes.",
};

export const RESEND_WAIT_HINT = "Entre um envio e outro há um intervalo, que começa em 30 segundos e aumenta a cada envio.";

export function resendSuccessMessage(purpose: ResendPurpose): string {
  return `${RESEND_MESSAGES[purpose]} ${RESEND_WAIT_HINT}`;
}
