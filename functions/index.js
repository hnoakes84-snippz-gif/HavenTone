const crypto = require("node:crypto");
const { onRequest } = require("firebase-functions/v2/https");
const { onMessagePublished } = require("firebase-functions/v2/pubsub");
const logger = require("firebase-functions/logger");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { google } = require("googleapis");

if (!admin.apps.length) {
  admin.initializeApp();
}

const DATABASE_ID = "ai-studio-android-haventon-ebe68277-2cae-4165-bc02-3bc3a537c3c7";
const ANDROID_PACKAGE_NAME = "com.aistudio.haventone.vqmrkx";
const db = getFirestore(DATABASE_ID);

const SKU_TO_TIER = {
  haventone_pro_monthly: "PRO_MONTHLY",
  haventone_pro_annual: "PRO_ANNUAL",
  haventone_plus_monthly: "PLUS_MONTHLY",
  haventone_plus_annual: "PLUS_ANNUAL",
};

function sha256Hex(value) {
  return crypto.createHash("sha256").update(value, "utf8").digest("hex");
}

function expectedObfuscatedUid(uid) {
  return sha256Hex(`haventone:${uid}`).slice(0, 64);
}

function mapPlayStateToStatus(subscriptionState, lineItem, notificationType) {
  if (notificationType === 12) {
    return "REVOKED";
  }
  switch (subscriptionState) {
    case "SUBSCRIPTION_STATE_ACTIVE":
      return lineItem?.autoRenewingPlan?.autoRenewEnabled === false ? "CANCELED" : "ACTIVE";
    case "SUBSCRIPTION_STATE_IN_GRACE_PERIOD":
      return "IN_GRACE_PERIOD";
    case "SUBSCRIPTION_STATE_ON_HOLD":
      return "ON_HOLD";
    case "SUBSCRIPTION_STATE_CANCELED":
      return "CANCELED";
    case "SUBSCRIPTION_STATE_EXPIRED":
      return "EXPIRED";
    default:
      return "FREE";
  }
}

function resolveEntitlementSnapshot(productId, subscriptionData, notificationType) {
  const lineItem = subscriptionData?.lineItems?.[0] || {};
  const status = mapPlayStateToStatus(subscriptionData?.subscriptionState, lineItem, notificationType);
  const grantsPaidTier = status === "ACTIVE" || status === "IN_GRACE_PERIOD" || status === "CANCELED";
  const resolvedProductId = lineItem.productId || productId;
  const planTier = grantsPaidTier ? (SKU_TO_TIER[resolvedProductId] || "FREE") : "FREE";
  const parsedExpiry = lineItem.expiryTime ? Date.parse(lineItem.expiryTime) : 0;
  const expiresAtMillis = Number.isFinite(parsedExpiry) ? parsedExpiry : 0;
  const autoRenewing = Boolean(lineItem.autoRenewingPlan?.autoRenewEnabled);
  return {
    resolvedProductId,
    planTier,
    status,
    expiresAtMillis,
    autoRenewing,
  };
}

async function getPlayPublisherClient() {
  const auth = new google.auth.GoogleAuth({
    scopes: ["https://www.googleapis.com/auth/androidpublisher"],
  });
  const authClient = await auth.getClient();
  return google.androidpublisher({ version: "v3", auth: authClient });
}

async function writeAuthoritativeEntitlement({
  uid,
  productId,
  purchaseToken,
  subscriptionData,
  notificationType,
}) {
  const {
    resolvedProductId,
    planTier,
    status,
    expiresAtMillis,
    autoRenewing,
  } = resolveEntitlementSnapshot(productId, subscriptionData, notificationType);
  const tokenHash = sha256Hex(purchaseToken);

  await db.runTransaction(async (tx) => {
    const tokenRef = db.collection("purchase_tokens").doc(tokenHash);
    const tokenSnap = await tx.get(tokenRef);
    if (tokenSnap.exists && tokenSnap.data().userId !== uid) {
      throw new Error("CONFLICT: Purchase token is already bound to a different HavenTone account.");
    }

    const userRef = db.collection("users").doc(uid);
    const entitlementRef = userRef.collection("entitlements").doc("current");

    tx.set(tokenRef, {
      userId: uid,
      productId: resolvedProductId,
      updatedAt: FieldValue.serverTimestamp(),
    }, { merge: true });

    tx.set(entitlementRef, {
      userId: uid,
      planTier,
      status,
      productId: resolvedProductId,
      source: "GOOGLE_PLAY",
      autoRenewing,
      expiresAtMillis,
      verifiedAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    tx.set(userRef, {
      planTier,
      updatedAt: FieldValue.serverTimestamp(),
    }, { merge: true });
  });

  return { planTier, status, expiresAtMillis, autoRenewing };
}

/**
 * HTTPS endpoint called by BillingManager / EntitlementVerificationClient after Play checkout.
 * Validates Firebase Auth ID Token + App Check Token, verifies purchase via Play Developer API,
 * enforces single-user token binding, acknowledges the purchase, and writes Firestore entitlements.
 */
exports.verifyPlaySubscription = onRequest({ region: "us-central1" }, async (req, res) => {
  if (req.method !== "POST") {
    res.status(405).json({ error: "Method Not Allowed" });
    return;
  }

  let uid;
  try {
    const authHeader = req.headers.authorization || "";
    const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7) : "";
    if (!idToken) {
      res.status(401).json({ error: "Missing Firebase Auth Bearer token" });
      return;
    }

    const decodedAuth = await admin.auth().verifyIdToken(idToken);
    uid = decodedAuth.uid;

    const appCheckToken = req.headers["x-firebase-appcheck"];
    if (!appCheckToken) {
      res.status(401).json({ error: "Missing X-Firebase-AppCheck token" });
      return;
    }
    await admin.appCheck().verifyToken(String(appCheckToken));
  } catch (authErr) {
    logger.warn("Auth or App Check verification rejected", authErr);
    res.status(403).json({ error: "Invalid Firebase Auth or App Check token" });
    return;
  }

  try {
    const { productId, purchaseToken, packageName } = req.body || {};
    if (!productId || !purchaseToken || !SKU_TO_TIER[productId]) {
      res.status(400).json({ error: "Invalid productId or purchaseToken" });
      return;
    }
    if (packageName && packageName !== ANDROID_PACKAGE_NAME) {
      res.status(400).json({ error: "Package name mismatch" });
      return;
    }

    const publisher = await getPlayPublisherClient();
    const { data: subscriptionData } = await publisher.purchases.subscriptionsv2.get({
      packageName: ANDROID_PACKAGE_NAME,
      token: purchaseToken,
    });

    const playObfuscatedUid = subscriptionData.externalAccountIdentifiers?.obfuscatedExternalAccountId;
    if (playObfuscatedUid && playObfuscatedUid !== expectedObfuscatedUid(uid)) {
      res.status(403).json({ error: "Purchase account binding mismatch" });
      return;
    }

    const ackSubscriptionId = subscriptionData.lineItems?.[0]?.productId || productId;
    if (subscriptionData.acknowledgementState === "ACKNOWLEDGEMENT_STATE_PENDING") {
      await publisher.purchases.subscriptions.acknowledge({
        packageName: ANDROID_PACKAGE_NAME,
        subscriptionId: ackSubscriptionId,
        token: purchaseToken,
      });
    }

    const entitlement = await writeAuthoritativeEntitlement({
      uid,
      productId,
      purchaseToken,
      subscriptionData,
    });

    res.status(200).json(entitlement);
  } catch (err) {
    logger.error("verifyPlaySubscription failed", err);
    const status = String(err.message || "").startsWith("CONFLICT:") ? 409 : 500;
    res.status(status).json({ error: "Purchase verification failed" });
  }
});

/**
 * Pub/Sub listener for Google Play Real-Time Developer Notifications (RTDN).
 * Keeps Firestore entitlements synchronized across renewals, grace periods, cancellations, and refunds.
 */
exports.handlePlayRtdn = onMessagePublished({
  topic: "play-billing-rtdn",
  region: "us-central1",
}, async (event) => {
  const payload = event.data.message.json;
  const subNote = payload?.subscriptionNotification;
  if (!subNote?.purchaseToken) {
    return;
  }

  const purchaseToken = subNote.purchaseToken;
  const tokenHash = sha256Hex(purchaseToken);
  const tokenSnap = await db.collection("purchase_tokens").doc(tokenHash).get();
  if (!tokenSnap.exists) {
    logger.warn("RTDN received for untracked tokenHash", { tokenHash });
    return;
  }

  const { userId: uid, productId } = tokenSnap.data();
  const publisher = await getPlayPublisherClient();
  const { data: subscriptionData } = await publisher.purchases.subscriptionsv2.get({
    packageName: ANDROID_PACKAGE_NAME,
    token: purchaseToken,
  });

  await writeAuthoritativeEntitlement({
    uid,
    productId: subNote.subscriptionId || productId,
    purchaseToken,
    subscriptionData,
    notificationType: subNote.notificationType,
  });
});

exports._internal = {
  sha256Hex,
  expectedObfuscatedUid,
  mapPlayStateToStatus,
  resolveEntitlementSnapshot,
};
