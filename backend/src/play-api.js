import { google } from "googleapis";
import { PACKAGE_NAME, PRODUCT_ID } from "./entitlement.js";
import { playApiTimeoutMs } from "./resource-limits.js";

export function createPlayPublisher({ credentials }) {
  const auth = new google.auth.GoogleAuth({
    credentials,
    scopes: ["https://www.googleapis.com/auth/androidpublisher"]
  });
  return google.androidpublisher({ version: "v3", auth, timeout: playApiTimeoutMs() });
}

export async function fetchVerifiedSubscription(publisher, purchaseToken) {
  const response = await publisher.purchases.subscriptionsv2.get({
    packageName: PACKAGE_NAME,
    token: purchaseToken
  });
  const subscription = response.data;
  const items = Array.isArray(subscription?.lineItems) ? subscription.lineItems : [];

  if (!items.some((item) => item?.productId === PRODUCT_ID)) {
    const error = new Error("Google Play purchase product is not allowed.");
    error.code = "PRODUCT_NOT_ALLOWED";
    throw error;
  }

  return subscription;
}

export async function acknowledgeIfRequired(publisher, subscription, purchaseToken) {
  if (subscription?.acknowledgementState !== "ACKNOWLEDGEMENT_STATE_PENDING") return;

  const hasRecognizedPurchase = [
    "SUBSCRIPTION_STATE_ACTIVE",
    "SUBSCRIPTION_STATE_CANCELED",
    "SUBSCRIPTION_STATE_IN_GRACE_PERIOD"
  ].includes(subscription.subscriptionState);

  if (!hasRecognizedPurchase) return;

  await publisher.purchases.subscriptions.acknowledge({
    packageName: PACKAGE_NAME,
    subscriptionId: PRODUCT_ID,
    token: purchaseToken,
    requestBody: {}
  });
}
