const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const EVE_UID = "eve_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("user_directory").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("calls").where("participantUids", "array-contains", ALICE_UID).get());
});

test("Users private PII collection enforces strict owner-only isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      phoneNumber: "+15550101",
      email: "alice@example.com",
      about: "Available on Haufa",
      avatarSeed: "blue",
      publicKeyBase64: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAliceKey==",
      online: true,
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob cannot read or overwrite Alice's private PII doc
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Public user_directory allows discoverable query and blocks PII/cross-user writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      about: "Available",
      avatarSeed: "blue",
      publicKeyBase64: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAliceKey==",
      online: true,
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can query discoverable entries
  await assertSucceeds(
    bobDb.collection("user_directory").where("discoverable", "==", true).get()
  );
  // Unfiltered directory list rejected
  await assertFails(bobDb.collection("user_directory").get());
  // Bob cannot modify Alice's directory entry
  await assertFails(
    bobDb.collection("user_directory").doc(ALICE_UID).update({
      displayName: "Fake",
      updatedAt: pastDate(500),
    })
  );
});

test("User-scoped contacts subcollection enforces owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc(BOB_UID).set({
      ownerId: ALICE_UID,
      contactUid: BOB_UID,
      displayName: "Bob",
      phoneNumber: "+15550202",
      about: "Hey there",
      publicKeyBase64: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEBobKey==",
      verifiedSecurityCode: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
});

test("Chats and encrypted messages enforce membership and query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc("chat_alice_bob").set({
      chatType: "DIRECT",
      title: "Alice & Bob",
      description: "",
      createdBy: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      memberPublicKeys: { [ALICE_UID]: "keyA", [BOB_UID]: "keyB" },
      lastMessagePreview: "Encrypted message",
      lastMessageCiphertext: "c2VjcmV0",
      lastMessageIv: "aXYxMjM=",
      lastMessageSenderId: ALICE_UID,
      lastMessageType: "TEXT",
      pinnedBy: [],
      mutedBy: [],
      archivedBy: [],
      encryptionEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Member query succeeds; unfiltered query fails; non-member Eve fails
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("chats").get());
  await assertFails(eveDb.collection("chats").doc("chat_alice_bob").get());
  await assertFails(
    eveDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Send encrypted message inside chat
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc("chat_alice_bob")
      .collection("messages")
      .doc("msg_1")
      .set({
        chatId: "chat_alice_bob",
        senderId: ALICE_UID,
        senderName: "Alice",
        memberUids: [ALICE_UID, BOB_UID],
        messageType: "TEXT",
        ciphertext: "ZW5jcnlwdGVk",
        iv: "MTIzNDU2Nzg5MDEy",
        encryptedKeys: { [ALICE_UID]: "kA", [BOB_UID]: "kB" },
        deliveryStatus: "SENT",
        readBy: [ALICE_UID],
        edited: false,
        deletedForAll: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Bob can query messages with memberUids filter and mark as READ
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc("chat_alice_bob")
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc("chat_alice_bob")
      .collection("messages")
      .doc("msg_1")
      .update({
        deliveryStatus: "READ",
        readBy: [ALICE_UID, BOB_UID],
        updatedAt: pastDate(500),
      })
  );

  // Non-member Eve cannot read or inject messages
  await assertFails(
    eveDb
      .collection("chats")
      .doc("chat_alice_bob")
      .collection("messages")
      .doc("msg_1")
      .get()
  );
  await assertFails(
    eveDb
      .collection("chats")
      .doc("chat_alice_bob")
      .collection("messages")
      .doc("msg_2")
      .set({
        chatId: "chat_alice_bob",
        senderId: EVE_UID,
        senderName: "Eve",
        memberUids: [ALICE_UID, BOB_UID, EVE_UID],
        messageType: "TEXT",
        ciphertext: "c3Bvb2Y=",
        iv: "aXY=",
        encryptedKeys: { [EVE_UID]: "kE" },
        deliveryStatus: "SENT",
        readBy: [EVE_UID],
        edited: false,
        deletedForAll: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("Calls enforce participant isolation and terminal status locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = pastDate(3000);

  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      callerName: "Alice",
      calleeId: BOB_UID,
      calleeName: "Bob",
      participantUids: [ALICE_UID, BOB_UID],
      callType: "VOICE",
      status: "RINGING",
      safetyNumber: "482190",
      durationSeconds: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Eve denied
  await assertFails(eveDb.collection("calls").doc("call_1").get());

  // Bob connects and ends call
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "CONNECTED",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      status: "ENDED",
      durationSeconds: 42,
      updatedAt: pastDate(500),
    })
  );

  // Terminal state lock: cannot update after ENDED
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      status: "CONNECTED",
      updatedAt: pastDate(100),
    })
  );
});

test("Statuses enforce visibleToUids query alignment and owner-only deletion", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = pastDate(2000);

  await assertSucceeds(
    aliceDb.collection("statuses").doc("status_1").set({
      userId: ALICE_UID,
      userName: "Alice",
      caption: "Hello from Haufa!",
      backgroundColorHex: "#1565C0",
      viewerUids: [],
      visibleToUids: [ALICE_UID, BOB_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("statuses").where("visibleToUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("statuses").doc("status_1").get()
  );
  await assertFails(
    bobDb.collection("statuses").doc("status_1").delete()
  );
});
