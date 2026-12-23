import "server-only";
import type { PaymentApproval, PaymentGateway } from "./payment-gateway";

export const SIMULATED_PROVIDER = "simulated";

/** Approves every charge without contacting any service, as Spring's `SimulatedPaymentGateway`. */
export class SimulatedPaymentGateway implements PaymentGateway {
  async approvePremiumSubscription(): Promise<PaymentApproval> {
    return { approved: true, provider: SIMULATED_PROVIDER };
  }
}

const simulated = new SimulatedPaymentGateway();

/**
 * The active payment provider. Only the simulated one exists until the
 * real-payments stage; the choice by configuration (Spring's
 * `payment.provider`) arrives with the second provider.
 */
export function getPaymentGateway(): PaymentGateway {
  return simulated;
}
