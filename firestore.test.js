const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_umboni_1"; // Primary Initiator
const BOB_UID = "bob_umboni_2";     // Read-only Spouse Companion (Receiver)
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

function validPairPayload(
  initiatorUid = ALICE_UID,
  receiverUid = BOB_UID,
  status = "ACTIVE",
  approvedBy = [ALICE_UID, BOB_UID]
) {
  const now = new Date(Date.now() - 2000);
  return {
    memberUids: [ALICE_UID, BOB_UID],
    partnerAUid: ALICE_UID,
    partnerAName: "Alex",
    partnerARole: initiatorUid === ALICE_UID ? "INITIATOR" : "RECEIVER",
    partnerBUid: BOB_UID,
    partnerBName: "Sam",
    partnerBRole: initiatorUid === BOB_UID ? "INITIATOR" : "RECEIVER",
    initiatorUid,
    receiverUid,
    status,
    approvedByUids: approvedBy,
    connectionMethod: "QR_CODE",
    createdAt: now,
    updatedAt: now,
  };
}

function validAdvancePayload(
  initiatorUid = ALICE_UID,
  initiatorName = "Alex",
  receiverUid = BOB_UID,
  receiverName = "Sam",
  status = "PENDING",
  pairId = "pair_001"
) {
  const now = new Date(Date.now() - 2000);
  return {
    pairId,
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

async function seedActivePair(initiatorUid = ALICE_UID, receiverUid = BOB_UID) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("pairs").doc("pair_001").set(
      validPairPayload(initiatorUid, receiverUid, "ACTIVE", [ALICE_UID, BOB_UID])
    );
  });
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
  await assertFails(unauth.collection("roleTransferRequests").where("memberUids", "array-contains", ALICE_UID).get());
});

test("User profile isolation, personalization allowed on both apps, shadow field & future timestamp rejection", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, "Alex", "INITIATOR")));
  await assertSucceeds(bob.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID, "Sam", "RECEIVER")));
  await assertSucceeds(bob.collection("users").doc(BOB_UID).update({
    displayName: "Sam R",
    themePreset: "FEMININE",
    colorPalette: "ROSE",
    fontScale: 1.15,
    discreetNotifications: false,
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Bob cannot read or modify Alice's profile
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({
    displayName: "Hijacked",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Shadow field rejected
  await assertFails(alice.collection("users").doc(ALICE_UID).update({
    isAdmin: true,
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Future timestamp rejected
  await assertFails(bob.collection("users").doc(CAROL_UID).set({
    ...validProfilePayload(CAROL_UID, "Carol"),
    createdAt: new Date(Date.now() + 60000),
    updatedAt: new Date(Date.now() + 60000),
  }));
});

test("Private notes are strictly owner-only (partner cannot read, list, or delete)", async () => {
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

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("privateNotes").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("privateNotes").doc("note_adv_1").delete());
});

test("Flo-style Initiator has full CRUD on advances; Receiver is strictly READ-ONLY", async () => {
  await seedActivePair(ALICE_UID, BOB_UID);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();

  // Initiator creates advance
  await assertSucceeds(
    alice.collection("advances").doc("adv_1").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING")
    )
  );

  // Outsider denied read/list
  await assertFails(carol.collection("advances").doc("adv_1").get());
  await assertFails(carol.collection("advances").get());

  // Receiver CAN read & list authorized shared advances
  await assertSucceeds(bob.collection("advances").doc("adv_1").get());
  await assertSucceeds(bob.collection("advances").where("memberUids", "array-contains", BOB_UID).get());

  // Receiver CANNOT create any advance (even claiming to be initiator or receiver)
  await assertFails(
    bob.collection("advances").doc("adv_bob_hack").set(
      validAdvancePayload(BOB_UID, "Sam", ALICE_UID, "Alex", "PENDING")
    )
  );
  await assertFails(
    bob.collection("advances").doc("adv_bob_spoof").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING")
    )
  );

  // Receiver CANNOT update status, note, or date of primary advance
  await assertFails(
    bob.collection("advances").doc("adv_1").update({
      status: "ACCEPTED",
      responseTimeMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bob.collection("advances").doc("adv_1").update({
      sharedNote: "Tampered by receiver",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Receiver CANNOT delete primary advance
  await assertFails(bob.collection("advances").doc("adv_1").delete());

  // Initiator CAN update status (Accepted -> Declined -> Withdrawn) and edit shared note
  await assertSucceeds(
    alice.collection("advances").doc("adv_1").update({
      status: "ACCEPTED",
      sharedNote: "Updated by primary Initiator",
      responseTimeMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    alice.collection("advances").doc("adv_1").update({
      status: "WITHDRAWN",
      responseExplanation: "Changed mind",
      responseTimeMillis: Date.now() - 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Initiator CANNOT smuggle privateNote into shared advance
  await assertFails(
    alice.collection("advances").doc("adv_private_leak").set({
      ...validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING"),
      privateNote: "Leak attempt",
    })
  );

  // Initiator CAN delete authorized record
  await assertSucceeds(alice.collection("advances").doc("adv_1").delete());
});

test("Pair invites restricted to Initiator creator; Receiver approves; either can disconnect/revoke", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Receiver role invite rejected
  await assertFails(
    bob.collection("pairInvites").doc("UMB-RECV").set({
      creatorUid: BOB_UID,
      creatorName: "Sam",
      creatorRole: "RECEIVER",
      connectionMethod: "QR_CODE",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Initiator creates invite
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

  // Pair created with both approvals
  await assertSucceeds(
    bob.collection("pairs").doc("pair_001").set(validPairPayload(ALICE_UID, BOB_UID, "ACTIVE", [ALICE_UID, BOB_UID]))
  );
  await assertFails(carol.collection("pairs").doc("pair_001").get());

  // Unilateral role swap on /pairs MUST BE REJECTED
  await assertFails(
    bob.collection("pairs").doc("pair_001").update({
      initiatorUid: BOB_UID,
      receiverUid: ALICE_UID,
      partnerARole: "RECEIVER",
      partnerBRole: "INITIATOR",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bob.collection("pairs").doc("pair_001").update({
      partnerBRole: "INITIATOR",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Either partner CAN revoke / disconnect
  await assertSucceeds(
    bob.collection("pairs").doc("pair_001").update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Once revoked, even former Initiator cannot create new advances on that pair
  await assertFails(
    alice.collection("advances").doc("adv_after_revoke").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING")
    )
  );
});

test("Daily activities: Initiator manages shared & private; Receiver reads shared only and cannot write", async () => {
  await seedActivePair(ALICE_UID, BOB_UID);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Private daily activity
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

  // Shared daily activity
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

  // Receiver CANNOT create, edit, or delete shared daily activity
  await assertFails(
    bob.collection("dailyActivities").doc("act_bob_pair").set({
      ownerUid: BOB_UID,
      ownerName: "Sam",
      pairId: "pair_001",
      memberUids: [BOB_UID, ALICE_UID],
      dateIso: "2026-12-24",
      activityType: "NO_ADVANCE",
      shareWithPartner: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    bob.collection("dailyActivities").doc("act_shared").update({
      activityType: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bob.collection("dailyActivities").doc("act_shared").delete());
});

test("Mutual-approval Role Transfer swaps authority atomically and preserves historical attribution", async () => {
  await seedActivePair(ALICE_UID, BOB_UID);
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Historical advance created by original Initiator (Alice)
  await assertSucceeds(
    alice.collection("advances").doc("adv_hist").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "ACCEPTED")
    )
  );

  // Transfer request without backup confirmation MUST FAIL
  await assertFails(
    alice.collection("roleTransferRequests").doc("xfer_nobackup").set({
      pairId: "pair_001",
      memberUids: [ALICE_UID, BOB_UID],
      fromInitiatorUid: ALICE_UID,
      toInitiatorUid: BOB_UID,
      requestedByUid: ALICE_UID,
      status: "PENDING",
      approvedByUids: [ALICE_UID],
      backupConfirmed: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice creates valid Role Transfer request
  await assertSucceeds(
    alice.collection("roleTransferRequests").doc("xfer_1").set({
      pairId: "pair_001",
      memberUids: [ALICE_UID, BOB_UID],
      fromInitiatorUid: ALICE_UID,
      toInitiatorUid: BOB_UID,
      requestedByUid: ALICE_UID,
      status: "PENDING",
      approvedByUids: [ALICE_UID],
      backupConfirmed: true,
      reason: "Switching primary phone",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice CANNOT unilaterally approve her own transfer request
  const selfBatch = alice.batch();
  selfBatch.update(alice.collection("roleTransferRequests").doc("xfer_1"), {
    status: "COMPLETED",
    approvedByUids: [ALICE_UID, BOB_UID],
    updatedAt: new Date(Date.now() - 1000),
  });
  selfBatch.update(alice.collection("pairs").doc("pair_001"), {
    initiatorUid: BOB_UID,
    receiverUid: ALICE_UID,
    partnerARole: "RECEIVER",
    partnerBRole: "INITIATOR",
    lastRoleTransferId: "xfer_1",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertFails(selfBatch.commit());

  // Bob explicitly approves -> atomic batch swaps pair role ownership AND completes request
  const approveBatch = bob.batch();
  approveBatch.update(bob.collection("roleTransferRequests").doc("xfer_1"), {
    status: "COMPLETED",
    approvedByUids: [ALICE_UID, BOB_UID],
    updatedAt: new Date(Date.now() - 1000),
  });
  approveBatch.update(bob.collection("pairs").doc("pair_001"), {
    initiatorUid: BOB_UID,
    receiverUid: ALICE_UID,
    partnerARole: "RECEIVER",
    partnerBRole: "INITIATOR",
    lastRoleTransferId: "xfer_1",
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(approveBatch.commit());

  // After transfer: Bob (new Initiator) CAN create new advances; Alice (now Receiver) CANNOT
  await assertSucceeds(
    bob.collection("advances").doc("adv_after_xfer").set(
      validAdvancePayload(BOB_UID, "Sam", ALICE_UID, "Alex", "PENDING")
    )
  );
  await assertFails(
    alice.collection("advances").doc("adv_alice_blocked").set(
      validAdvancePayload(ALICE_UID, "Alex", BOB_UID, "Sam", "PENDING")
    )
  );
  await assertFails(
    alice.collection("advances").doc("adv_hist").update({
      status: "WITHDRAWN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Historical attribution preserved and readable by both
  const histSnap = await assertSucceeds(alice.collection("advances").doc("adv_hist").get());
  if (histSnap.data().initiatorUid !== ALICE_UID) {
    throw new Error("Historical initiatorUid attribution must remain immutable");
  }
});

test("INVITE_CODE needs no email; EMAIL_PAIRING enforces verified creator/target emails without auto-granting", async () => {
  const aliceVerified = testEnv.authenticatedContext(ALICE_UID, {
    email: "Alex@Example.com",
    email_verified: true,
  }).firestore();
  const bobVerified = testEnv.authenticatedContext(BOB_UID, {
    email: "Sam@Example.com",
    email_verified: true,
  }).firestore();
  const bobUnverified = testEnv.authenticatedContext(BOB_UID, {
    email: "sam@example.com",
    email_verified: false,
  }).firestore();
  const carolWrongEmail = testEnv.authenticatedContext(CAROL_UID, {
    email: "carol@example.com",
    email_verified: true,
  }).firestore();
  const bobNoEmail = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceNoEmail = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Non-email INVITE_CODE works with zero email claims on both sides
  await assertSucceeds(
    aliceNoEmail.collection("pairInvites").doc("UMB-CODE").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      connectionMethod: "INVITE_CODE",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobNoEmail.collection("pairInvites").doc("UMB-CODE").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_code_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // EMAIL_PAIRING without targetEmail MUST FAIL
  await assertFails(
    aliceVerified.collection("pairInvites").doc("UMB-EML0").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      creatorEmail: "alex@example.com",
      connectionMethod: "EMAIL_PAIRING",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // EMAIL_PAIRING with mismatched creatorEmail MUST FAIL
  await assertFails(
    aliceVerified.collection("pairInvites").doc("UMB-EML1").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      creatorEmail: "spoof@example.com",
      targetEmail: "sam@example.com",
      connectionMethod: "EMAIL_PAIRING",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // EMAIL_PAIRING with verified matching creatorEmail succeeds
  await assertSucceeds(
    aliceVerified.collection("pairInvites").doc("UMB-EML2").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      creatorEmail: "alex@example.com",
      targetEmail: "sam@example.com",
      connectionMethod: "EMAIL_PAIRING",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Unverified or wrong responder email MUST FAIL on EMAIL_PAIRING invite
  await assertFails(
    bobUnverified.collection("pairInvites").doc("UMB-EML2").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_eml_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    carolWrongEmail.collection("pairInvites").doc("UMB-EML2").update({
      status: "ACCEPTED",
      responderUid: CAROL_UID,
      responderName: "Carol",
      pairId: "pair_eml_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobNoEmail.collection("pairInvites").doc("UMB-EML2").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_eml_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Verified matching responder email CAN accept invite (still requires mutual pair approval)
  await assertSucceeds(
    bobVerified.collection("pairInvites").doc("UMB-EML2").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_eml_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // GOOGLE_SIGN_IN without verified creatorEmail MUST FAIL
  await assertFails(
    aliceNoEmail.collection("pairInvites").doc("UMB-GGL0").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      connectionMethod: "GOOGLE_SIGN_IN",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // GOOGLE_SIGN_IN with verified creatorEmail succeeds, still requires explicit responder approval
  await assertSucceeds(
    aliceVerified.collection("pairInvites").doc("UMB-GGL1").set({
      creatorUid: ALICE_UID,
      creatorName: "Alex",
      creatorRole: "INITIATOR",
      creatorEmail: "alex@example.com",
      connectionMethod: "GOOGLE_SIGN_IN",
      status: "OPEN",
      expiresAtMillis: Date.now() + 3600_000,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobVerified.collection("pairInvites").doc("UMB-GGL1").update({
      status: "ACCEPTED",
      responderUid: BOB_UID,
      responderName: "Sam",
      pairId: "pair_ggl_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

