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

test("Unauthenticated users are denied all access to projects and posts", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(db.collection(`users/${ALICE_UID}/projects`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/posts`).get());
  await assertFails(
    db.doc(`users/${ALICE_UID}/projects/proj_1`).set({
      userId: ALICE_UID,
      name: "Unauthorized",
      tone: "ودي",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, list, update, and delete projects matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_1`).set({
      userId: ALICE_UID,
      name: "تطبيق تسويقي",
      facebookUrl: "https://facebook.com/app",
      instagramUrl: "",
      tiktokUrl: "",
      youtubeUrl: "",
      websiteUrl: "https://example.com",
      tone: "ودي وإبداعي بالعامية المصرية",
      defaultHashtags: "#تسويق",
      githubRepoUrl: "https://github.com/owner/repo",
      brandProfile: "",
      lastSyncedAtMs: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List matches repository query (user-scoped subcollection)
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/projects`).get());

  // Partial update preserves createdAt and userId
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_1`).update({
      brandProfile: "ملف تسويقي محدث من GitHub",
      lastSyncedAtMs: Date.now(),
      updatedAt: updated,
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_2`).set({
      userId: ALICE_UID,
      name: "Ghost",
      tone: "ودي",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId 'id' stored in document payload
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_3`).set({
      id: "proj_3",
      userId: ALICE_UID,
      name: "Bad ID",
      tone: "ودي",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_1`).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/projects/proj_4`).set({
      userId: ALICE_UID,
      name: "Future",
      tone: "ودي",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/projects/proj_1`).delete());
});

test("Owner can manage archive posts and cross-user access is blocked", async () => {
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/posts/post_1`).set({
      userId: ALICE_UID,
      projectId: "proj_1",
      projectName: "تطبيقي",
      ideaText: "إطلاق الميزة الجديدة",
      mediaUriString: "",
      mediaName: "promo.mp4",
      mediaMimeType: "video/mp4",
      mediaSizeBytes: 1024000,
      facebookPost: "بوست فيسبوك",
      instagramPost: "بوست انستغرام",
      tiktokPost: "بوست تيك توك",
      youtubeTitle: "عنوان يوتيوب",
      youtubeDescription: "وصف يوتيوب",
      modelUsed: "gemini-4-hydrogen",
      voiceNoteAttached: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/posts/post_1`).update({
      facebookPost: "بوست فيسبوك معدل",
      updatedAt: updated,
    })
  );

  // Cross-user read/list/write/delete denied
  await assertFails(bobDb.doc(`users/${ALICE_UID}/posts/post_1`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/posts`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/posts/post_1`).update({
      facebookPost: "Hijacked",
      updatedAt: updated,
    })
  );
  await assertFails(bobDb.doc(`users/${ALICE_UID}/posts/post_1`).delete());

  // Cross-user spoofed userId inside own path denied
  await assertFails(
    bobDb.doc(`users/${BOB_UID}/posts/post_spoof`).set({
      userId: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );
});
