import express from "express";
import { mapPlaySubscription } from "./entitlement.js";
import { fetchVerifiedSubscription, acknowledgeIfRequired } from "./play-api.js";
import { verifyPubSubPush } from "./rtdn.js";

function bearerToken(request) {
  const header = request.get("authorization") ?? "";
  const match = /^Bearer ([^\s]+)$/i.exec(header);
  return match?.[1] ?? null;
}

export function createApp({ firebaseAuth, publisher, repository, rtdnHandler = null, rtdnAuth = null, verifyRtdnPush = verifyPubSubPush, clock = () => new Date(), trustedProxyCidrs = [] }) {
  const app = express();
  // Forwarded client IPs are trusted only when the immediate proxy matches an
  // explicitly configured CIDR. An empty list keeps X-Forwarded-For untrusted.
  app.set("trust proxy", trustedProxyCidrs);
  app.disable("x-powered-by");
  app.use(express.json({ limit: "64kb", strict: true }));

  // Liveness is process-only; readiness confirms the persistent ownership store is reachable.
  app.get("/healthz", (_request, response) => response.status(200).json({ status: "ok" }));
  app.get("/readyz", async (_request, response) => {
    try {
      if (typeof repository?.checkConnection !== "function") {
        return response.status(503).json({ status: "not_ready", dependency: "database" });
      }
      await repository.checkConnection();
      return response.status(200).json({ status: "ready" });
    } catch {
      return response.status(503).json({ status: "not_ready", dependency: "database" });
    }
  });

  app.post("/v1/google-play/rtdn", async (request, response) => {
    if (!rtdnHandler || !rtdnAuth?.audience || !rtdnAuth?.serviceAccountEmail) {
      return response.status(503).json({ code: "RTDN_NOT_CONFIGURED" });
    }
    try {
      await verifyRtdnPush(request, rtdnAuth);
      const result = await rtdnHandler(request.body);
      return response.status(200).json({ status: "processed", result });
    } catch (error) {
      if (error?.code === "UNAUTHORIZED_PUSH") {
        return response.status(401).json({ code: "UNAUTHORIZED_PUSH" });
      }
      if (error?.code === "INVALID_RTDN") {
        return response.status(400).json({ code: "INVALID_NOTIFICATION" });
      }
      // 5xx asks Pub/Sub to retry transient Play API/database failures.
      return response.status(503).json({ code: "RTDN_PROCESSING_FAILED" });
    }
  });

  app.post("/v1/google-play/subscriptions/verify", async (request, response) => {
    // Reject malformed or unexpected client input before invoking Firebase
    // token verification, reducing avoidable authentication work under abuse.
    const keys = Object.keys(request.body ?? {});
    const purchaseToken = request.body?.purchaseToken;
    if (
      keys.length !== 1 ||
      keys[0] !== "purchaseToken" ||
      typeof purchaseToken !== "string" ||
      purchaseToken.length < 1 ||
      purchaseToken.length > 4096
    ) {
      return response.status(400).json({ code: "INVALID_REQUEST", message: "Only a valid purchaseToken is accepted." });
    }

    const clientIp = request.ip ?? request.socket?.remoteAddress ?? "unknown";
    let ipLimit;
    try {
      ipLimit = await repository.consumeRateLimit(`verify:ip:${clientIp}`, 60, 60);
    } catch {
      return response.status(503).json({ code: "RATE_LIMIT_UNAVAILABLE" });
    }
    if (!ipLimit.allowed) {
      response.set("Retry-After", String(Math.max(1, Math.ceil((ipLimit.resetAt - Date.now()) / 1000))));
      return response.status(429).json({ code: "RATE_LIMITED", scope: "ip" });
    }

    const token = bearerToken(request);
    if (!token) {
      return response.status(401).json({ code: "UNAUTHENTICATED", message: "A valid Firebase session is required." });
    }

    let decoded;
    try {
      decoded = await firebaseAuth.verifyIdToken(token, true);
    } catch {
      return response.status(401).json({ code: "UNAUTHENTICATED", message: "The Firebase session is invalid or expired." });
    }

    let userLimit;
    try {
      userLimit = await repository.consumeRateLimit(`verify:uid:${decoded.uid}`, 10, 60);
    } catch {
      return response.status(503).json({ code: "RATE_LIMIT_UNAVAILABLE" });
    }
    if (!userLimit.allowed) {
      response.set("Retry-After", String(Math.max(1, Math.ceil((userLimit.resetAt - Date.now()) / 1000))));
      return response.status(429).json({ code: "RATE_LIMITED", scope: "account" });
    }

    try {
      const playSubscription = await fetchVerifiedSubscription(publisher, purchaseToken);
      const verification = mapPlaySubscription(playSubscription, clock());

      const owned = await repository.claimOrUpdate({
        purchaseToken,
        linkedPurchaseToken: playSubscription.linkedPurchaseToken ?? null,
        firebaseUid: decoded.uid,
        verification
      });
      if (!owned) {
        return response.status(403).json({
          code: "PURCHASE_OWNED_BY_OTHER_ACCOUNT",
          message: "This purchase is already associated with another account."
        });
      }

      await acknowledgeIfRequired(publisher, playSubscription, purchaseToken);
      return response.status(200).json(verification);
    } catch (error) {
      if (error?.code === "PRODUCT_NOT_ALLOWED") {
        return response.status(403).json({ code: "PRODUCT_NOT_ALLOWED", message: "The purchase is not for the supported subscription." });
      }
      if (error?.code === 401 || error?.code === 403) {
        return response.status(503).json({ code: "VERIFICATION_UNAVAILABLE", message: "Google Play verification is temporarily unavailable." });
      }
      // Never log request bodies, bearer tokens, or purchase tokens.
      return response.status(503).json({ code: "VERIFICATION_UNAVAILABLE", message: "Subscription verification is temporarily unavailable." });
    }
  });

  app.use((error, _request, response, _next) => {
    if (error?.type === "entity.too.large") {
      return response.status(413).json({ code: "PAYLOAD_TOO_LARGE", message: "Request body exceeds the 64 KB limit." });
    }
    if (error instanceof SyntaxError) {
      return response.status(400).json({ code: "INVALID_REQUEST", message: "Malformed JSON request." });
    }
    return response.status(500).json({ code: "INTERNAL_ERROR", message: "Unexpected server error." });
  });

  return app;
}
