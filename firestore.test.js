const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated requests are rejected across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("entitlements").doc("current").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("analyses").get());
  await assertFails(unauthDb.collection("purchase_tokens").doc("hash123").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      planTier: "FREE",
      dailyAnalysesCount: 0,
      lastAnalysisDate: "",
      passphraseSalt: "c2FsdA==",
      wrappedDek: "ZGVr",
      wrappedDekIv: "aXY=",
      autoScrubRawText: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Client cannot self-escalate planTier or write authoritative entitlements", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const userDoc = aliceDb.collection("users").doc(ALICE_UID);

  // Reject creating profile directly as paid tier
  await assertFails(
    userDoc.set({
      userId: ALICE_UID,
      planTier: "PRO_MONTHLY",
      dailyAnalysesCount: 0,
      lastAnalysisDate: "2026-12-07",
      passphraseSalt: "c2FsdF8xMjM=",
      wrappedDek: "ZW5jcnlwdGVkX2Rlaw==",
      wrappedDekIv: "aXZfMTIz",
      autoScrubRawText: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Allow creating profile on FREE tier
  await assertSucceeds(
    userDoc.set({
      userId: ALICE_UID,
      planTier: "FREE",
      dailyAnalysesCount: 0,
      lastAnalysisDate: "2026-12-07",
      passphraseSalt: "c2FsdF8xMjM=",
      wrappedDek: "ZW5jcnlwdGVkX2Rlaw==",
      wrappedDekIv: "aXZfMTIz",
      autoScrubRawText: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject client update to planTier (must come from server Admin SDK)
  await assertFails(
    userDoc.update({
      planTier: "PLUS_ANNUAL",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Allow valid owner quota, autoScrub, and passphrase updates
  await assertSucceeds(
    userDoc.update({
      dailyAnalysesCount: 1,
      lastAnalysisDate: "2026-12-07",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    userDoc.update({
      autoScrubRawText: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Client cannot write entitlements doc directly, but owner can read Admin-written entitlement
  const entitlementRef = userDoc.collection("entitlements").doc("current");
  await assertFails(
    entitlementRef.set({
      userId: ALICE_UID,
      planTier: "PLUS_ANNUAL",
      status: "ACTIVE",
      productId: "haventone_plus_annual",
      source: "GOOGLE_PLAY",
      autoRenewing: true,
      expiresAtMillis: Date.now() + 86400000,
      verifiedAt: created,
      updatedAt: created,
    })
  );

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore()
      .collection("users").doc(ALICE_UID)
      .collection("entitlements").doc("current")
      .set({
        userId: ALICE_UID,
        planTier: "PLUS_ANNUAL",
        status: "ACTIVE",
        productId: "haventone_plus_annual",
        source: "GOOGLE_PLAY",
        autoRenewing: true,
        expiresAtMillis: Date.now() + 86400000,
        verifiedAt: created,
        updatedAt: created,
      });
  });

  await assertSucceeds(entitlementRef.get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("entitlements").doc("current").get());

  // Reject future timestamp tampering
  await assertFails(
    userDoc.update({
      autoScrubRawText: false,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner can CRUD threads, encrypted analyses, daily summaries, and coaching sessions; cross-user blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  const threadRef = aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1");
  await assertSucceeds(
    threadRef.set({
      userId: ALICE_UID,
      encryptedLabel: "ZW5jX2xhYmVs",
      labelIv: "aXZfMQ==",
      relationshipType: "PARTNER",
      latestHealthScore: 84,
      analysisCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  const analysisRef = aliceDb.collection("users").doc(ALICE_UID).collection("analyses").doc("analysis_1");
  await assertSucceeds(
    analysisRef.set({
      userId: ALICE_UID,
      threadId: "thread_1",
      analyzedDay: "2026-12-07",
      healthScore: 84,
      warmthScore: 80,
      clarityScore: 88,
      tensionScore: 22,
      primaryTone: "Reflective",
      inputSource: "PASTE",
      dominantCategories: ["DEFENSIVE_REACTION", "ACTIVE_VALIDATION"],
      encryptedPayload: "ZW5jcnlwdGVkX3BheWxvYWQ=",
      payloadIv: "aXZfMg==",
      createdAt: created,
      updatedAt: created,
    })
  );

  const summaryRef = aliceDb.collection("users").doc(ALICE_UID).collection("daily_summaries").doc("2026-12-07");
  await assertSucceeds(
    summaryRef.set({
      userId: ALICE_UID,
      dayKey: "2026-12-07",
      averageScore: 84,
      entryCount: 1,
      encryptedDigest: "ZW5jcnlwdGVkX2RpZ2VzdA==",
      digestIv: "aXZfMw==",
      createdAt: created,
      updatedAt: created,
    })
  );

  const coachingRef = aliceDb.collection("users").doc(ALICE_UID).collection("coaching_sessions").doc("coach_1");
  await assertSucceeds(
    coachingRef.set({
      userId: ALICE_UID,
      targetPattern: "DEFENSIVE_REACTION",
      exerciseType: "I_STATEMENT_PRACTICE",
      completed: false,
      encryptedNotes: "ZW5jcnlwdGVkX25vdGVz",
      notesIv: "aXZfNA==",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    coachingRef.update({
      completed: true,
      encryptedNotes: "dXBkYXRlZF9ub3Rlcw==",
      notesIv: "aXZfNQ==",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // List queries succeed for owner
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("analyses").orderBy("createdAt", "desc").get()
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("daily_summaries").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("coaching_sessions").get());

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("analyses").doc("analysis_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("analyses").doc("analysis_1").delete()
  );
});
