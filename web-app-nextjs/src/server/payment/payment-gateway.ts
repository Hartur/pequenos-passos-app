import "server-only";

/** Result of a charge for a premium period. */
export interface PaymentApproval {
  approved: boolean;
  /** Provider that handled the charge; stored in `subscription.provider`. */
  provider: string;
}

/**
 * The single payment provider interface the subscription rules depend on
 * (API specification, section 7). Until the real-payments stage of the
 * roadmap, the only implementation is `SimulatedPaymentGateway`; swapping
 * it must not change plans, subscriptions or transitions.
 */
export interface PaymentGateway {
  approvePremiumSubscription(accountId: string): Promise<PaymentApproval>;
}
