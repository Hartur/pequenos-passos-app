/** Subscription state, with the same values the API and the database use. */
export const SubscriptionStatus = {
  ACTIVE: "ACTIVE",
  CANCELED: "CANCELED",
  EXPIRED: "EXPIRED",
} as const;

export type SubscriptionStatus = (typeof SubscriptionStatus)[keyof typeof SubscriptionStatus];

export const SUBSCRIPTION_STATUSES: readonly SubscriptionStatus[] = Object.freeze(Object.values(SubscriptionStatus));
