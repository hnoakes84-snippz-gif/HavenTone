const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");

const { _internal } = require("./index");

test("expectedObfuscatedUid matches Kotlin SHA-256 implementation", () => {
  const uid = "uid_alpha_123";
  const expected = crypto
    .createHash("sha256")
    .update(`haventone:${uid}`, "utf8")
    .digest("hex")
    .slice(0, 64);

  assert.equal(_internal.expectedObfuscatedUid(uid), expected);
  assert.equal(expected.length, 64);
});

test("resolveEntitlementSnapshot grants paid access for active, grace period, and canceled states", () => {
  const expiry = "2027-01-15T12:00:00Z";
  const active = _internal.resolveEntitlementSnapshot("haventone_plus_annual", {
    subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
    lineItems: [
      {
        productId: "haventone_plus_annual",
        expiryTime: expiry,
        autoRenewingPlan: { autoRenewEnabled: true },
      },
    ],
  });
  assert.equal(active.planTier, "PLUS_ANNUAL");
  assert.equal(active.status, "ACTIVE");
  assert.equal(active.autoRenewing, true);
  assert.equal(active.expiresAtMillis, Date.parse(expiry));

  const canceled = _internal.resolveEntitlementSnapshot("haventone_pro_monthly", {
    subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
    lineItems: [
      {
        productId: "haventone_pro_monthly",
        expiryTime: expiry,
        autoRenewingPlan: { autoRenewEnabled: false },
      },
    ],
  });
  assert.equal(canceled.planTier, "PRO_MONTHLY");
  assert.equal(canceled.status, "CANCELED");
  assert.equal(canceled.autoRenewing, false);

  const grace = _internal.resolveEntitlementSnapshot("haventone_pro_annual", {
    subscriptionState: "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
    lineItems: [{ productId: "haventone_pro_annual", expiryTime: expiry }],
  });
  assert.equal(grace.planTier, "PRO_ANNUAL");
  assert.equal(grace.status, "IN_GRACE_PERIOD");
});

test("resolveEntitlementSnapshot revokes paid access on hold, expiry, or RTDN revoke", () => {
  const onHold = _internal.resolveEntitlementSnapshot("haventone_plus_monthly", {
    subscriptionState: "SUBSCRIPTION_STATE_ON_HOLD",
    lineItems: [{ productId: "haventone_plus_monthly" }],
  });
  assert.equal(onHold.planTier, "FREE");
  assert.equal(onHold.status, "ON_HOLD");

  const expired = _internal.resolveEntitlementSnapshot("haventone_pro_monthly", {
    subscriptionState: "SUBSCRIPTION_STATE_EXPIRED",
    lineItems: [{ productId: "haventone_pro_monthly" }],
  });
  assert.equal(expired.planTier, "FREE");
  assert.equal(expired.status, "EXPIRED");

  const revoked = _internal.resolveEntitlementSnapshot(
    "haventone_plus_annual",
    {
      subscriptionState: "SUBSCRIPTION_STATE_CANCELED",
      lineItems: [{ productId: "haventone_plus_annual" }],
    },
    12 // SUBSCRIPTION_REVOKED
  );
  assert.equal(revoked.planTier, "FREE");
  assert.equal(revoked.status, "REVOKED");
});
