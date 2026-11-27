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

test("Unauthenticated user cannot read or write any user subcollection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("folders").doc("f1").set({
      userId: ALICE_UID,
      encryptedName: "cipher",
      colorHex: "#00E5A3",
      iconKey: "folder",
      itemCount: 0,
      encrypted: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, and list folders, mediaStates, transfers, and metrics", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      performanceMode: "BALANCED",
      autoSyncWifiOnly: false,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      performanceMode: "HIGH_PERFORMANCE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Folder
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("viajes_1").set({
      userId: ALICE_UID,
      encryptedName: "enc_Viajes_base64",
      colorHex: "#00E5A3",
      iconKey: "flight",
      itemCount: 3,
      encrypted: true,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("viajes_1").update({
      itemCount: 4,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // MediaState
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("mediaStates").doc("sig_abc123").set({
      userId: ALICE_UID,
      mediaSignature: "sig_abc123",
      encryptedMetadata: "enc_meta_base64",
      sizeBytes: 4200000,
      status: "KEPT",
      folderIds: ["viajes_1"],
      video: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // TransferHistory
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transfers").doc("tr_1").set({
      userId: ALICE_UID,
      fileName: "IMG_2026_001.jpg",
      source: "GOOGLE_PHOTOS",
      status: "COMPLETED",
      originalBytes: 4200000,
      compressionDetected: false,
      metadataPreserved: true,
      mediaSignature: "sig_abc123",
      createdAt: past,
      updatedAt: past,
    })
  );

  // WeeklyMetrics
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("metrics").doc("2026-W48").set({
      userId: ALICE_UID,
      weekLabel: "2026-W48",
      dailyKept: [4, 2, 0, 5, 1, 3, 2],
      dailyDeleted: [1, 0, 3, 2, 0, 1, 1],
      bytesFreed: 52428800,
      avgThumbLoadMs: 18,
      cacheHitPercent: 94,
      syncSuccessCount: 12,
      syncFailureCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Cross-user reads/writes and tampered payloads are strictly rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("priv_1").set({
      userId: ALICE_UID,
      encryptedName: "enc_Privado",
      colorHex: "#3B82F6",
      iconKey: "lock",
      itemCount: 1,
      encrypted: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Bob cannot read, list, update, or delete Alice's folder
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("folders").doc("priv_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("folders").doc("priv_1").update({
      itemCount: 99,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("folders").doc("priv_1").delete());

  // Reject ghost fields (`id` or `isAdmin`)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("bad_1").set({
      id: "bad_1",
      userId: ALICE_UID,
      encryptedName: "enc",
      colorHex: "#00E5A3",
      iconKey: "folder",
      itemCount: 0,
      encrypted: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject future timestamps
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("bad_2").set({
      userId: ALICE_UID,
      encryptedName: "enc",
      colorHex: "#00E5A3",
      iconKey: "folder",
      itemCount: 0,
      encrypted: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("priv_1").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
