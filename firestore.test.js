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

test("Unauthenticated users cannot read or write profiles, threads, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").set({
      userId: ALICE_UID,
      title: "Unauthorized",
      persona: "WITTY",
      pinned: false,
      lastMessagePreview: "",
      messageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User profile: owner create, partial update, shadow field & future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      defaultPersona: "WITTY",
      customInstructions: "Be concise and sharp.",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      defaultPersona: "CODER",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      defaultPersona: "DEEP",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Shadow field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      defaultPersona: "DEEP",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("ChatThread: owner create, query, action updates, cross-user isolation, and @DocumentId guard", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Empty subcollection list query must succeed for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").orderBy("updatedAt", "desc").get()
  );

  // Create valid thread (NO `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").set({
      userId: ALICE_UID,
      title: "Quantum Gravity Q&A",
      persona: "DEEP",
      pinned: false,
      lastMessagePreview: "Explain loop quantum gravity simply.",
      messageCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject thread containing forbidden @DocumentId `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_bad").set({
      id: "thread_bad",
      userId: ALICE_UID,
      title: "Bad Thread",
      persona: "REGULAR",
      pinned: false,
      lastMessagePreview: "",
      messageCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid action updates: pin toggle, rename, persona switch, message sync
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").update({
      pinned: true,
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").update({
      title: "Gravity & Spacetime",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").update({
      lastMessagePreview: "Space itself is quantized into tiny loops.",
      messageCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid persona rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").update({
      persona: "HACKER",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user list, get, update, delete rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("threads").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").update({
      pinned: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").delete());
});

test("ChatMessage: parent-existence guard, immutability, valid order query, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // Orphaned message without parent thread must fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("missing_thread")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        threadId: "missing_thread",
        role: "USER",
        content: "Orphan message",
        persona: "WITTY",
        hasAttachment: false,
        createdAt: now,
      })
  );

  // Create parent thread first
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("threads").doc("thread_1").set({
      userId: ALICE_UID,
      title: "Hello GrokBot",
      persona: "WITTY",
      pinned: false,
      lastMessagePreview: "Hey!",
      messageCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create valid USER message with document attachmentLabel
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        threadId: "thread_1",
        role: "USER",
        content: "Summarize this PDF.",
        persona: "WITTY",
        hasAttachment: true,
        attachmentLabel: "report.pdf · 1.2 MB",
        createdAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .doc("msg_2")
      .set({
        userId: ALICE_UID,
        threadId: "thread_1",
        role: "ASSISTANT",
        content: "Why did the neutron star get no tips? Zero charge.",
        persona: "WITTY",
        hasAttachment: false,
        createdAt: new Date(Date.now() - 1000),
      })
  );

  // Query messages ordered by createdAt asc (matches Kotlin repository)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .orderBy("createdAt", "asc")
      .get()
  );

  // Messages are immutable (updates forbidden)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .doc("msg_1")
      .update({ content: "Tampered" })
  );

  // Cross-user access denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .get()
  );

  // Owner can delete a message (e.g., before regenerating reply)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("threads")
      .doc("thread_1")
      .collection("messages")
      .doc("msg_2")
      .delete()
  );
});
