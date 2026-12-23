import { ApiRequestError } from "@/client/api/api-error";

/** Mensagem de uma recusa ao assinar, cancelar ou retomar, igual à do Angular. */
export function subscriptionError(error: unknown): string {
  switch (error instanceof ApiRequestError ? error.code : undefined) {
    case "SUBSCRIPTION_NOT_ACTIVE":
    case "SUBSCRIPTION_NOT_FOUND":
      return "Não há assinatura ativa para cancelar.";
    case "SUBSCRIPTION_NOT_RESUMABLE":
      return "A assinatura não pode mais ser retomada.";
    case "SUBSCRIPTION_PERIOD_ENDED":
      return "O período da assinatura já terminou.";
    case "PREMIUM_PAYMENT_NOT_APPROVED":
      return "Não foi possível aprovar a assinatura.";
    default:
      return "Não foi possível atualizar a assinatura. Tente novamente.";
  }
}
