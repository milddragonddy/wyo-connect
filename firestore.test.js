const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CHARLIE_UID = "charlie_uid_003";

const ALICE_PHONE_HASH = "a".repeat(64);
const BOB_EMAIL_HASH = "b".repeat(64);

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

// 1. Unauthenticated access denied everywhere
test("Unauthenticated users are blocked from all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("contact_directory").doc(ALICE_PHONE_HASH).get());
  await assertFails(unauthDb.collection("channels").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("bulletins").where("visibility", "==", "COMMUNITY").get());
  await assertFails(
    unauthDb.collection("bulletins").doc("b1").set({
      authorUid: ALICE_UID,
      authorName: "Alice",
      title: "Test",
      body: "Body",
      region: "Yangon",
      category: "NEWS",
      visibility: "COMMUNITY",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// 2. Private User Profile isolation
test("User profile: owner create/read/update succeed; cross-user read/list/ghost-field fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@gmail.com",
      phoneNumber: "+95912345678",
      phoneHash: ALICE_PHONE_HASH,
      statusNote: "Safe at home",
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Cross-user read & listing denied (PII protection)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(aliceDb.collection("users").get());

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      statusNote: "Updated",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      statusNote: "Power back on",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// 3. Contact Directory: exact hash get only, list forbidden
test("Contact directory: exact hash lookup works, listing blocked, cross-user tamper blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("contact_directory").doc(ALICE_PHONE_HASH).set({
      ownerUid: ALICE_UID,
      displayName: "Alice",
      lookupType: "PHONE",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Bob can look up Alice if Bob knows exact SHA-256 hash
  await assertSucceeds(bobDb.collection("contact_directory").doc(ALICE_PHONE_HASH).get());

  // Bob CANNOT list/scrape contact_directory or overwrite Alice's entry
  await assertFails(bobDb.collection("contact_directory").get());
  await assertFails(
    bobDb.collection("contact_directory").doc(ALICE_PHONE_HASH).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Non-hash ID rejected
  await assertFails(
    aliceDb.collection("contact_directory").doc("not_a_sha256_hash").set({
      ownerUid: ALICE_UID,
      displayName: "Alice",
      lookupType: "PHONE",
      createdAt: past,
      updatedAt: past,
    })
  );
});

// 4. Encrypted Family Channels & Messages
test("Channels & messages: only members can read/send, non-members denied, extra id field denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Create channel with Alice & Bob
  await assertSucceeds(
    aliceDb.collection("channels").doc("family_room_1").set({
      ownerId: ALICE_UID,
      channelName: "Family Safe Room",
      keyFingerprint: "fp_12345678",
      memberUids: [ALICE_UID, BOB_UID],
      lastMessagePreview: "Encrypted channel created",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Matching Kotlin query with array-contains succeeds for Alice and Bob
  await assertSucceeds(
    aliceDb.collection("channels").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("channels").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Unfiltered channel list fails; Charlie cannot read channel
  await assertFails(aliceDb.collection("channels").get());
  await assertFails(charlieDb.collection("channels").doc("family_room_1").get());

  // Bob sends encrypted message with denormalized memberUids
  await assertSucceeds(
    bobDb.collection("channels").doc("family_room_1").collection("messages").doc("msg_1").set({
      senderUid: BOB_UID,
      senderName: "Bob",
      ciphertext: "U2FsdGVkX1+encryptedPayload==",
      iv: "MTIzNDU2Nzg5MDEy",
      transportMode: "CLOUD",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Bob updates channel preview
  await assertSucceeds(
    bobDb.collection("channels").doc("family_room_1").update({
      lastMessagePreview: "Encrypted message",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Messages query matching Kotlin repository
  await assertSucceeds(
    aliceDb.collection("channels").doc("family_room_1").collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Charlie cannot read or inject a message into Alice/Bob's channel
  await assertFails(
    charlieDb.collection("channels").doc("family_room_1").collection("messages").doc("msg_1").get()
  );
  await assertFails(
    charlieDb.collection("channels").doc("family_room_1").collection("messages").doc("msg_2").set({
      senderUid: CHARLIE_UID,
      senderName: "Charlie",
      ciphertext: "hacked",
      iv: "MTIzNDU2Nzg5MDEy",
      transportMode: "CLOUD",
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Extra @DocumentId `id` key rejected
  await assertFails(
    aliceDb.collection("channels").doc("family_room_1").collection("messages").doc("msg_3").set({
      id: "msg_3",
      senderUid: ALICE_UID,
      senderName: "Alice",
      ciphertext: "cipher",
      iv: "MTIzNDU2Nzg5MDEy",
      transportMode: "CLOUD",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

// 5. Community News & Safety Bulletins
test("Bulletins: filtered community list succeeds, unfiltered list fails, only author can edit/delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("bulletins").doc("bul_1").set({
      authorUid: ALICE_UID,
      authorName: "Alice",
      title: "Network up in Township A",
      body: "Fiber back online near main market.",
      region: "Yangon",
      category: "NETWORK",
      visibility: "COMMUNITY",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Filtered community query succeeds
  await assertSucceeds(
    bobDb.collection("bulletins").where("visibility", "==", "COMMUNITY").get()
  );

  // Unfiltered query rejected
  await assertFails(bobDb.collection("bulletins").get());

  // Bob cannot edit or delete Alice's bulletin
  await assertFails(
    bobDb.collection("bulletins").doc("bul_1").update({
      title: "Tampered",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("bulletins").doc("bul_1").delete());

  // Alice can update her own bulletin
  await assertSucceeds(
    aliceDb.collection("bulletins").doc("bul_1").update({
      title: "Network stable in Township A",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
