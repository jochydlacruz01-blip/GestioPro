export const PRODUCT_ID = "primordiasyn_subscription";
export const PACKAGE_NAME = "com.gestiopro.app";

const STATE_MAP = Object.freeze({
  SUBSCRIPTION_STATE_ACTIVE: "ACTIVE",
  SUBSCRIPTION_STATE_CANCELED: "CANCELLED_UNTIL_EXPIRY",
  SUBSCRIPTION_STATE_IN_GRACE_PERIOD: "GRACE_PERIOD",
  SUBSCRIPTION_STATE_ON_HOLD: "ON_HOLD",
  SUBSCRIPTION_STATE_PAUSED: "PAUSED",
  SUBSCRIPTION_STATE_EXPIRED: "EXPIRED",
  SUBSCRIPTION_STATE_PENDING: "PENDING",
  SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED: "REVOKED",
  SUBSCRIPTION_STATE_UNSPECIFIED: "UNKNOWN"
});

export function mapPlaySubscription(subscription, now = new Date()) {
  if (!subscription || typeof subscription !== "object") {
    throw new TypeError("Google Play returned an invalid subscription resource.");
  }

  const lineItems = Array.isArray(subscription.lineItems) ? subscription.lineItems : [];
  const allowedItem = lineItems.find((item) => item?.productId === PRODUCT_ID);
  if (!allowedItem) {
    const error = new Error("The purchase does not contain the allowed subscription product.");
    error.code = "PRODUCT_NOT_ALLOWED";
    throw error;
  }

  const rawState = subscription.subscriptionState;
  let entitlement = STATE_MAP[rawState] ?? "UNKNOWN";
  const expiryTime = allowedItem.expiryTime ?? null;
  const expiryMs = expiryTime ? Date.parse(expiryTime) : Number.NaN;

  if (expiryTime && !Number.isFinite(expiryMs)) {
    throw new TypeError("Google Play returned an invalid expiry timestamp.");
  }

  if (
    (entitlement === "ACTIVE" || entitlement === "CANCELLED_UNTIL_EXPIRY") &&
    (!expiryTime || expiryMs <= now.getTime())
  ) {
    entitlement = "EXPIRED";
  }

  // Read renewal state only from the line item whose product was validated.
  // Falling back to another line item could incorrectly report renewal for this product.
  const autoRenewEnabled = allowedItem.autoRenewingPlan?.autoRenewEnabled ?? null;

  return {
    entitlement,
    productId: PRODUCT_ID,
    expiryTime,
    autoRenewEnabled,
    // subscriptionsv2 does not expose the complete pricing phase. Do not guess trial status.
    isFreeTrial: null,
    serverTime: now.toISOString(),
    readOnlyMode: !["ACTIVE", "CANCELLED_UNTIL_EXPIRY", "GRACE_PERIOD"].includes(entitlement)
  };
}

export function isAcknowledgementPending(subscription) {
  return subscription?.acknowledgementState === "ACKNOWLEDGEMENT_STATE_PENDING";
}
