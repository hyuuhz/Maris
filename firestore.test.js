const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_mari_01";
const BOB_UID = "bob_other_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user: denied on profile, messages, and memories", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("messages").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_1")
      .set({
        sender: "USER",
        text: "Oi",
        kind: "TEXT",
        audioDurationMs: 0,
        usedDeepThinking: false,
        voiceName: "",
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("User profile: owner create, get, partial update succeed; cross-user & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Mari",
      preferredVoice: "Umbriel",
      autoPlayVoiceReplies: true,
      deepThinkingDefault: false,
      aiRepliesUsed: 0,
      aiReplyLimit: 200,
      planTier: "FREE",
      themeOption: "PURPLE_CUTE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        preferredVoice: "Aoede",
        autoPlayVoiceReplies: false,
        aiRepliesUsed: 1,
        aiReplyLimit: 300,
        planTier: "PACK_100",
        themeOption: "PINK_WHITE",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject resetting or decrementing aiRepliesUsed backwards
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        aiRepliesUsed: 0,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Reject reducing aiReplyLimit
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        aiReplyLimit: 10,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Reject forging UNLIMITED tier on profile creation
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Attacker",
      preferredVoice: "Umbriel",
      autoPlayVoiceReplies: true,
      deepThinkingDefault: false,
      aiRepliesUsed: 0,
      aiReplyLimit: 999999,
      planTier: "UNLIMITED",
      themeOption: "ALL_BLACK",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid planTier
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        planTier: "HACKED_PLAN",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject ghost field on update
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        isAdmin: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Reject invalid voice enum
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        preferredVoice: "InvalidVoice",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("users").get());
});

test("Messages subcollection: owner create/list/update/delete succeed; extra id & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Mirror Kotlin message creation (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_001")
      .set({
        sender: "USER",
        text: "oi, td bem?",
        kind: "TEXT",
        audioDurationMs: 0,
        usedDeepThinking: false,
        voiceName: "",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_002")
      .set({
        sender: "AI",
        text: "oii mari, tudo sim e vc?",
        kind: "VOICE_NOTE",
        audioDurationMs: 3200,
        usedDeepThinking: false,
        voiceName: "Umbriel",
        createdAt: new Date(Date.now() - 5000),
        updatedAt: new Date(Date.now() - 5000),
      })
  );

  // Mirror Kotlin query: orderBy("createdAt", ASCENDING)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .orderBy("createdAt", "asc")
      .get()
  );

  // Partial update on mutable fields succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_002")
      .update({
        audioDurationMs: 3450,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject `@DocumentId` id leak on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_003")
      .set({
        id: "msg_003",
        sender: "USER",
        text: "com id extra",
        kind: "TEXT",
        audioDurationMs: 0,
        usedDeepThinking: false,
        voiceName: "",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_004")
      .set({
        sender: "USER",
        text: "futuro",
        kind: "TEXT",
        audioDurationMs: 0,
        usedDeepThinking: false,
        voiceName: "",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Reject changing immutable sender
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_001")
      .update({
        sender: "AI",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("messages").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_001")
      .delete()
  );

  // Owner can delete
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_001")
      .delete()
  );
});

test("Memories subcollection: owner CRUD succeeds; invalid enum & cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_001")
      .set({
        content: "Gosta de café sem açúcar de manhã",
        category: "PREFERENCIA",
        confidence: "CONFIRMED",
        sourceSnippet: "eu sempre tomo café sem açúcar",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Mirror Kotlin query: orderBy("updatedAt", DESCENDING)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .orderBy("updatedAt", "desc")
      .get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_001")
      .update({
        content: "Prefere café preto sem açúcar de manhã",
        confidence: "CONFIRMED",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject invalid confidence enum
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_002")
      .set({
        content: "Teste",
        category: "PREFERENCIA",
        confidence: "GUESSED",
        sourceSnippet: "",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_001")
      .update({
        content: "Alterado",
        updatedAt: new Date(Date.now() - 500),
      })
  );
});
