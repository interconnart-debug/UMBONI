const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_umboni_1";
const BOB_UID = "bob_umboni_2";
const CAROL_UID = "carol_outsider_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, displayName, rolePreference = "INITIATOR") {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    displayName,
    gender: "PREFER_NOT_TO_SAY",
    rolePreference,
    avatarIndex: 0,
    themePreset: "NEUTRAL",
    colorPalette: "FOREST_GREEN",
    themeMode: "SYSTEM",
    fontScale: 1.0,
    discreetNotifications: true,
    notifyPartnerAdvance: true,
    notifyResponse: true,
    notifyWithdraw: true,
    notifySync: false,
    notifyWeeklyReport: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validPairPayload(status = "ACTIVE", approvedBy = [ALICE_UID, BOB_UID]) {
  const now = new Date(Date.now() - 2000);
  return {
    memberUids: [ALICE_UID, BOB_UID],
    partnerAUid: ALICE_UID,
    partnerAName: "Alex",
    partnerARole: "INITIATOR",
    partnerBUid: BOB_UID,
    partnerBName: "Sam",
    partnerBRole: "RECEIVER",
    status,
    approvedByUids: approvedBy,
    connectionMethod: "QR_CODE",
    createdAt: now,
    updatedAt: now,
  };
}

function validAdvancePayload(initiatorUid, initiatorName, receiverUid, receiverName, status = "PENDING") {
  const now = new Date(Date.now() - 2000);
  return {
    pairId: "pair_001",
    memberUids: [initiatorUid, receiverUid],
    initiatorUid,
    initiatorName,
    receiverUid,
    receiverName,
    status,
    dateIso: "2026-12-24",
    eventTimeMillis: Date.now() - 2000,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, "Alex")));
  await assertFails(unauth.collection("advances").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("pairs").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("pairInvites").doc("UMB-1234").get());
  await assertFails(unauth.collection("dailyActivities").where("memberUids", "array-contains", ALICE_UID).get());
});

test("User profile isolation, partial updates, shadow field & future timestamp rejection", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, "Alex")));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).update({
    displayName: "Alex M",
    rolePreference: "RECEIVER",
    colorPalette: "TEAL",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Bob cannot read or modify Alice's profile
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({
    displayName: "Hijacked",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Shadow/extra field rejected
  await assertFails(alice.collection("users").doc(ALICE_UID).update({
    isAdmin: true,
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Future timestamp rejected
  await assertFails(bob.collection("users").doc(BOB_UID).set({
    ...validProfilePayload(BOB_UID, "Sam"),
    createdAt: new Date(Date.now() + 60000),
    updatedAt: new Date(Date.now() + 60000),
  }));
});

test("Private notes are strictly owner-only (partner cannot read or list)", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").set({
      targetType: "ADVANCE",
      targetId: "adv_1",
      content: "Strictly private personal reflection",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner can read/list/update
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("privateNotes").get());
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").update({
      content: "Updated private note",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partner CANNOT read, list, create, or delete Alice's private notes
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").delete());
});

test("Two-way equal advances: either partner can initiate, accept, decline, or withdraw; terminal lock holds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();

  // TEST 1 & 2: Alice initiates -> Bob accepts or declines
  await assertSucceeds(
    alice.collection("advances").doc("adv_a_to_b").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING")
    )
  );
  // Outsider cannot read or query
  await assertFails(carol.collection("advances").doc("adv_a_to_b").get());
  await assertFails(carol.collection("advances").get());
  // Both members can query their shared advances
  await assertSucceeds(alice.collection("advances").where("memberUids", "array-contains", ALICE_UID).get());
  await assertSucceeds(bob.collection("advances").where("memberUids", "array-contains", BOB_UID).get());

  // Bob accepts
  await assertSucceeds(
    bob.collection("advances").doc("adv_a_to_b").update({
      status: "ACCEPTED",
      responseTimeMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Even after acceptance, consent may be withdrawn by initiator or receiver
  await assertSucceeds(
    alice.collection("advances").doc("adv_a_to_b").update({
      status: "WITHDRAWN",
      responseExplanation: "Changed mind",
      responseTimeMillis: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Once withdrawn (terminal), cannot transition back to ACCEPTED
  await assertFails(
    bob.collection("advances").doc("adv_a_to_b").update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // TEST 3 & 4: Bob (even with RECEIVER role) can equally initiate -> Alice declines
  await assertSucceeds(
    bob.collection("advances").doc("adv_b_to_a").set(
      validAdvancePayload(BOB_UID, "Sam", ALICE_UID, "Alex", "PENDING")
    )
  );
  await assertSucceeds(
    alice.collection("advances").doc("adv_b_to_a").update({
      status: "DECLINED",
      responseExplanation: "Resting tonight",
      responseTimeMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId `id` field inside payload
  await assertFails(
    alice.collection("advances").doc("adv_bad_id").set({
      id: "adv_bad_id",
      ...validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING"),
    })
  );

  // Reject private note field smuggled onto shared advance
  await assertFails(
    alice.collection("advances").doc("adv_private_leak").set({
      ...validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING"),
      privateNote: "Should never be allowed here",
    })
  );
});

test("Pair invites, mutual approval, disconnect/revoke, and daily activity sharing", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Create invite
  await assertSucceeds(
    alice.collection("pairInvites").doc("UMB-8K4P").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      connectionMethod: "QR_CODE",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob looks up and accepts invite
  await assertSucceeds(bob.collection("pairInvites").doc("UMB-8K4P").get());
  await assertSucceeds(
    bob.collection("pairInvites").doc("UMB-8K4P").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_001",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Pair created and either partner can revoke/disconnect
  await assertSucceeds(alice.collection("pairs").doc("pair_001").set(validPairPayload("ACTIVE", [ALICE_UID, BOB_UID])));
  await assertFails(carol.collection("pairs").doc("pair_001").get());
  await assertSucceeds(
    bob.collection("pairs").doc("pair_001").update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Private daily activity is invisible to partner
  await assertSucceeds(
    alice.collection("dailyActivities").doc("act_priv").set({
      ownerUid: ALICE_UID,
      ownerName: "Alex",
      pairId: "pair_001",
      memberUids: [ALICE_UID],
      dateIso: "2026-12-24",
      activityType: "NOT_INTERESTED",
      shareWithPartner: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bob.collection("dailyActivities").doc("act_priv").get());

  // Shared daily activity is readable by partner
  await assertSucceeds(
    alice.collection("dailyActivities").doc("act_shared").set({
      ownerUid: ALICE_UID,
      ownerName: "Alex",
      pairId: "pair_001",
      memberUids: [ALICE_UID, BOB_UID],
      dateIso: "2026-12-24",
      activityType: "NO_ADVANCE",
      shareWithPartner: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(bob.collection("dailyActivities").doc("act_shared").get());
  await assertSucceeds(bob.collection("dailyActivities").where("memberUids", "array-contains", BOB_UID).get());
  // Partner cannot mutate Alice's daily activity
  await assertFails(
    bob.collection("dailyActivities").doc("act_shared").update({
      activityType: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
