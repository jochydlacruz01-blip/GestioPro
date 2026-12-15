import { OAuth2Client } from "google-auth-library";
import { mapPlaySubscription, PACKAGE_NAME, PRODUCT_ID } from "./entitlement.js";
import { fetchVerifiedSubscription, acknowledgeIfRequired } from "./play-api.js";

const oauthClient = new OAuth2Client();

export function decodeRtdnMessage(envelope) {
  const encoded = envelope?.message?.data;
  if (typeof encoded !== "string" || encoded.length < 1 || encoded.length > 65536) {
    throw new Error("Invalid Pub/Sub message data.");
  }
  const decoded = Buffer.from(encoded, "base64").toString("utf8");
  const payload = JSON.parse(decoded);
  if (payload.packageName !== PACKAGE_NAME) throw new Error("Unexpected Android package in RTDN.");
  const notification = payload.subscriptionNotification;
  if (!notification || typeof notification.purchaseToken !== "string" ||
      notification.purchaseToken.length < 1 || notification.purchaseToken.length > 4096 ||
      notification.subscriptionId !== PRODUCT_ID) {
    throw new Error("Unsupported or invalid subscription notification.");
  }
  return { payload, notification };
}

export async function verifyPubSubPush(request, { audience, serviceAccountEmail }) {
  const header = request.get("authorization") ?? "";
  const match = /^Bearer ([^\\s]+)$/i.exec(header);
  if (!match) throw new Error("Missing Pub/Sub OIDC bearer token.");
  const ticket = await oauthClient.verifyIdToken({ idToken: match[1], audience });
  const claims = ticket.getPayload();
  if (!claims || claims.email !== serviceAccountEmail ||
      claims.email_verified !== true || claims.aud !== audience) {
    throw new Error("Pub/Sub push identity is not authorized.");
  }
  return claims;
}

export function createRtdnHandler({ publisher, repository, clock = () => new Date() }) {
  return async function handleRtdn(envelope) {
    const { notification } = decodeRtdnMessage(envelope);
    // RTDN is a signal, not the source of truth. Always fetch current state from Play.
    const subscription = await fetchVerifiedSubscription(publisher, notification.purchaseToken);
    const verification = mapPlaySubscription(subscription, clock());
    const storedToken = await repository.findPurchaseTokenForNotification(notification.purchaseToken);
    if (!storedToken) return { processed: false, reason: "UNCLAIMED_PURCHASE" };
    if (storedToken !== notification.purchaseToken) throw new Error("Purchase token integrity check failed.");
    const updated = await repository.updateFromNotification({
      purchaseToken: notification.purchaseToken,
      verification
    });
    if (!updated) return { processed: false, reason: "OWNERSHIP_NOT_FOUND" };
    await acknowledgeIfRequired(publisher, subscription, notification.purchaseToken);
    return { processed: true, entitlement: verification.entitlement };
  };
}
