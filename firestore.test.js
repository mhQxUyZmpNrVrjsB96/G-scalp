const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, ts) {
  return {
    userId: uid,
    email: "alice@example.com",
    displayName: "Alice Scalper",
    preferredTimeframe: "1m",
    defaultAsset: "BTC",
    favoriteTickers: ["BTC", "ETH", "SOL"],
    autoSave: false,
    kSl: 1.2,
    kTp1: 1.8,
    kTp2: 2.6,
    kTp3: 3.5,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPredictionPayload(uid, ts, status = "WATCHING") {
  return {
    userId: uid,
    symbol: "BTC",
    contractId: "PF_XBTUSD",
    timeframe: "1m",
    direction: "LONG",
    trafficLight: "GREEN",
    referencePrice: 87420.5,
    entryPrice: 87420.5,
    stopLoss: 87280.0,
    tp1: 87630.0,
    tp2: 87750.0,
    tp3: 87900.0,
    quantScoreLong: 82,
    quantScoreShort: 24,
    dataCoverage: 92,
    dataQuality: "VALID",
    modelVersion: "qscalp-1.0-adv",
    probValidationStatus: "UNVALIDATED_ND",
    explanation: "Trend rialzista confermato su 1m e 5m con OBI positivo.",
    risks: "Possibile volatilità in apertura sessione.",
    indicatorSummary: "ADX 26.4 | RVOL 1.42 | OBI +0.31",
    trackingStatus: status,
    tp1Hit: false,
    tp2Hit: false,
    tp3Hit: false,
    slHit: false,
    ambiguous: false,
    lastCheckedPrice: 87420.5,
    lastEventNote: "Monitoraggio avviato",
    expiryEpochMs: Date.now() + 3600000,
    createdAt: ts,
    updatedAt: ts,
  };
}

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

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("predictions").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").set(validPredictionPayload(ALICE_UID, ts))
  );
});

test("Owner UserProfile: valid create, partial update, and immutable field protection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created))
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredTimeframe: "5m",
      autoSave: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Allowed favoriteTickers update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      favoriteTickers: ["BTC", "ETH", "SOL", "XRP", "DOGE"],
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Reject favoriteTickers exceeding max length 30
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      favoriteTickers: Array.from({ length: 31 }, (_, i) => `COIN${i}`),
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Allowed notification settings and FCM token updates
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      notificationsEnabled: true,
      notificationScope: "ALL",
      fcmToken: "fcm_test_token_1234567890",
      updatedAt: new Date(Date.now() - 650),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      notificationScope: "FAVORITES",
      updatedAt: new Date(Date.now() - 620),
    })
  );

  // Reject invalid notificationScope
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      notificationScope: "RANDOM_SCOPE",
      updatedAt: new Date(Date.now() - 600),
    })
  );

  // Reject non-string fcmToken
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fcmToken: 12345,
      updatedAt: new Date(Date.now() - 550),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read or write Alice's profile or predictions", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, created));
    await db.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").set(validPredictionPayload(ALICE_UID, created));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("predictions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").update({
      trackingStatus: "STOP_HIT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner PredictionRecord: create without id, list, tracking transitions, terminal lock, and snapshot immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Empty subcollection list must succeed
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("predictions").get());

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").set(validPredictionPayload(ALICE_UID, created))
  );

  // Reject @DocumentId 'id' inside document body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_2").set({
      ...validPredictionPayload(ALICE_UID, created),
      id: "pred_2",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_3").set(
      validPredictionPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Reject retroactive modification of immutable entryPrice or quantScoreLong
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").update({
      entryPrice: 90000.0,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Allowed non-terminal tracking update: WATCHING -> TARGET_1_HIT
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").update({
      trackingStatus: "TARGET_1_HIT",
      tp1Hit: true,
      lastCheckedPrice: 87635.0,
      lastEventNote: "TP1 raggiunto",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Allowed transition: TARGET_1_HIT -> TARGET_3_HIT (terminal)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").update({
      trackingStatus: "TARGET_3_HIT",
      tp2Hit: true,
      tp3Hit: true,
      lastCheckedPrice: 87910.0,
      lastEventNote: "TP3 raggiunto",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal State Lock: once TARGET_3_HIT, further updates must FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_1").update({
      trackingStatus: "STOP_HIT",
      slHit: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Dynamic market symbol (e.g., XRP / PF_XRPUSD) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_xrp").set({
      ...validPredictionPayload(ALICE_UID, created),
      symbol: "XRP",
      contractId: "PF_XRPUSD",
    })
  );

  // Invalid lowercase/malformed symbol must FAIL
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("predictions").doc("pred_bad").set({
      ...validPredictionPayload(ALICE_UID, created),
      symbol: "bad symbol!",
    })
  );
});
