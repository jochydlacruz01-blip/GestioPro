import { OAuth2Client } from "google-auth-library";
import { mapPlaySubscription, PACKAGE_NAME, PRODUCT_ID } from "./entitlement.js";
import { fetchVerifiedSubscription, acknowledgeIfRequired } from "./play-api.js";

const oauthClient = new OAuth2Client();

export function decodeRtdnMessage(envelope) {
  const encoded = envelope?.message?.data;
  if (typeof encoded !== "string" || encoded.length < 1 || encoded.length > 65536) {
    throw new Error("Invalid Pub/Sub message data.");
  }
  let payload;
  try {
    payload = JSON.parse(Buffer.from(encoded, "base64").toString("utf8"));
  } catch {
    const error = new Error("Invalid Pub/Sub JSON payload.");
    error.code = "INVALID_RTDN";
    throw error;
  }
  if (payload.packageName !== PACKAGE_NAME) {
    const error = new Error("Unexpected Android package in RTDN.");
    error.code = "INVALID_RTDN";
    throw error;
  }
  const messageId = envelope?.message?.messageId;
  if (typeof messageId !== "string" || messageId.length < 1 || messageId.length > 256) {
    const error = new Error("Invalid Pub/Sub message ID.");
    error.code = "INVALID_RTDN";
    throw error;
  }

  // Play Console sends this harmless event when an RTDN topic is configured.
  if (payload.testNotification && typeof payload.testNotification === "object") {
    return { payload, notification: null, messageId, isTestNotification: true };
  }

  const voided = payload.voidedPurchaseNotification;
  if (voided !== undefined) {
    if (!voided || typeof voided.purchaseToken !== "string" ||
        voided.purchaseToken.length < 1 || voided.purchaseToken.length > 4096 ||
        voided.productType !== 1 ||
        ![1, 2].includes(voided.refundType) ||
        (voided.orderId !== undefined && typeof voided.orderId !== "string")) {
      const error = new Error("Unsupported or invalid voided subscription notification.");
      error.code = "INVALID_RTDN";
      throw error;
    }
    return {
      payload,
      notification: { purchaseToken: voided.purchaseToken },
      messageId,
      isTestNotification: false,
      isVoidedPurchase: true
    };
  }

  const notification = payload.subscriptionNotification;
  if (!notification || typeof notification.purchaseToken !== "string" ||
      notification.purchaseToken.length < 1 || notification.purchaseToken.length > 4096 ||
      notification.subscriptionId !== PRODUCT_ID) {
    const error = new Error("Unsupported or invalid subscription notification.");
    error.code = "INVALID_RTDN";
    throw error;
  }
  return { payload, notification, messageId, isTestNotification: false, isVoidedPurchase: false };
}

export async function verifyPubSubPush(request, { audience, serviceAccountEmail }, client = oauthClient) {
  const header = request.get("authorization") ?? "";
  const match = /^Bearer (\S+)$/i.exec(header);
  if (!match) {
    const error = new Error("Missing Pub/Sub OIDC bearer token.");
    error.code = "UNAUTHORIZED_PUSH";
    throw error;
  }
  let ticket;
  try {
    ticket = await client.verifyIdToken({ idToken: match[1], audience });
  } catch {
    const error = new Error("Pub/Sub OIDC token verification failed.");
    error.code = "UNAUTHORIZED_PUSH";
    throw error;
  }
  const claims = ticket.getPayload();
  if (!claims || claims.email !== serviceAccountEmail ||
      claims.email_verified !== true || claims.aud !== audience) {
    const error = new Error("Pub/Sub push identity is not authorized.");
    error.code = "UNAUTHORIZED_PUSH";
    throw error;
  }
  return claims;
}

export function createRtdnHandler({ publisher, repository, clock = () => new Date() }) {
  return async function handleRtdn(envelope) {
    const { notification, messageId, isTestNotification, isVoidedPurchase } = decodeRtdnMessage(envelope);
    if (isTestNotification) {
      return { processed: true, testNotification: true };
    }
    const eventState = await repository.beginRtdnEvent({
      messageId,
      purchaseToken: notification.purchaseToken
    });
    if (eventState.status === "DUPLICATE") {
      return { processed: true, duplicate: true };
    }
    if (eventState.status === "IN_PROGRESS") {
      const error = new Error("The Pub/Sub event is already being processed.");
      error.code = "RTDN_RETRY";
      throw error;
    }
    if (eventState.status === "CONFLICT") {
      const error = new Error("Pub/Sub message ID was reused with different content.");
      error.code = "INVALID_RTDN";
      throw error;
    }
    if (eventState.status !== "CLAIMED" || !Number.isSafeInteger(Number(eventState.leaseGeneration))) {
      const error = new Error("RTDN event claim did not include a valid fencing generation.");
      error.code = "RTDN_LEDGER_UPDATE_FAILED";
      throw error;
    }
    const leaseGeneration = Number(eventState.leaseGeneration);
    try {
      const completeEvent = async () => {
        const completed = await repository.completeRtdnEvent(messageId, leaseGeneration);
        if (completed !== true) {
          const error = new Error("RTDN event could not be durably marked as processed.");
          error.code = "RTDN_LEDGER_UPDATE_FAILED";
          throw error;
        }
      };
      const storedToken = await repository.findPurchaseTokenForNotification(notification.purchaseToken);
      if (!storedToken) {
        await completeEvent();
        return { processed: false, reason: "UNCLAIMED_PURCHASE" };
      }
      if (storedToken !== notification.purchaseToken) {
        throw new Error("Purchase token integrity check failed.");
      }

      let subscription;
      try {
        subscription = await fetchVerifiedSubscription(publisher, notification.purchaseToken);
      } catch (error) {
        // Google documents HTTP 410 for permanently invalid tokens and subscriptions
        // expired beyond the API retention window. Both must fail closed, not retry forever.
        const status = Number(error?.code ?? error?.response?.status ?? error?.status);
        if (status !== 410) throw error;
        const expired = await repository.markExpiredFromNotification(notification.purchaseToken, { messageId, leaseGeneration });
        if (!expired) {
          const updateError = new Error("Expired purchase could not be reconciled in the ownership ledger.");
          updateError.code = "RTDN_LEDGER_UPDATE_FAILED";
          throw updateError;
        }
        await completeEvent();
        return { processed: true, entitlement: "EXPIRED", reason: "PLAY_TOKEN_NO_LONGER_QUERYABLE" };
      }

      const verification = mapPlaySubscription(subscription, clock());
      const updated = await repository.updateFromNotification({
        purchaseToken: notification.purchaseToken,
        verification,
        messageId,
        leaseGeneration
      });
      if (!updated) {
        await completeEvent();
        return { processed: false, reason: "OWNERSHIP_NOT_FOUND" };
      }
      if (!isVoidedPurchase) {
        await acknowledgeIfRequired(publisher, subscription, notification.purchaseToken);
      }
      await completeEvent();
      return {
        processed: true,
        entitlement: verification.entitlement,
        ...(isVoidedPurchase ? { voidedPurchaseReconciled: true } : {})
      };
    } catch (error) {
      await repository.failRtdnEvent(messageId, leaseGeneration, error?.code ?? "PROCESSING_FAILED").catch(() => {});
      throw error;
    }
  };
}
