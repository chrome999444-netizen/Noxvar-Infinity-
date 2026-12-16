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
const ADMIN_UID = "admin_owner";
const ADMIN_EMAIL = "chrome999444@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validVideoPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    authorId: uid,
    authorName: "Alice Creator",
    title: "আমার প্রথম অপ্টিমাইজড ভিডিও",
    description: "অটো প্রসেসিং ও অপ্টিমাইজেশন টেস্ট",
    category: "vlog",
    visibility: "public",
    localFileName: "vid_abc123.mp4",
    durationMs: 42000,
    originalSizeBytes: 18000000,
    optimizedSizeBytes: 9200000,
    resolution: "1280×720",
    codec: "H.264 / AAC",
    optimizationPreset: "720p",
    likeCount: 0,
    dislikeCount: 0,
    commentCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Videos, reactions, and comments: ownership, query parity, and counter bounds", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("videos").where("visibility", "==", "public").get());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("videos").doc("vid_1").set(validVideoPayload(ALICE_UID)));
  await assertSucceeds(bobDb.collection("videos").where("visibility", "==", "public").get());
  await assertFails(bobDb.collection("videos").get());

  const now = new Date(Date.now() - 1000);
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_1").collection("reactions").doc(BOB_UID).set({
      userId: BOB_UID,
      type: "like",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_1").update({
      likeCount: 1,
      dislikeCount: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("videos").doc("vid_1").update({
      likeCount: 15,
      dislikeCount: 0,
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("User directory, 1-on-1 chats, and audio/video calls: participant isolation & terminal call lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext("carol_789").firestore();
  const now = new Date(Date.now() - 1500);

  // User profiles
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      visibility: "public",
      online: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("users").where("visibility", "==", "public").get());
  await assertFails(bobDb.collection("users").get());

  // 1-on-1 Chat
  const chatId = `${ALICE_UID}_${BOB_UID}`;
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      participantIds: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      lastMessage: "হ্যালো!",
      lastSenderId: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("m_1").set({
      chatId,
      participantIds: [ALICE_UID, BOB_UID],
      senderId: BOB_UID,
      senderName: "Bob",
      text: "কেমন আছেন?",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Carol cannot read or list Alice-Bob chat or messages (unfiltered or targeting Alice)
  await assertFails(carolDb.collection("chats").doc(chatId).get());
  await assertFails(carolDb.collection("chats").doc(chatId).collection("messages").get());
  await assertFails(
    carolDb.collection("chats").doc(chatId).collection("messages")
      .where("participantIds", "array-contains", ALICE_UID).get()
  );

  // Audio/Video Call signaling & terminal state lock
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      callerName: "Alice",
      calleeId: BOB_UID,
      calleeName: "Bob",
      participantIds: [ALICE_UID, BOB_UID],
      callType: "video",
      status: "ringing",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "connected",
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      status: "ended",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  // Once ended, cannot reopen
  await assertFails(
    bobDb.collection("calls").doc("call_1").update({
      status: "connected",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Ads portal & Admin Customize: email verification check, ad approval, and ad chats", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext("spoof", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const now = new Date(Date.now() - 1500);

  // Alice submits pending ad request with video
  await assertSucceeds(
    aliceDb.collection("ad_requests").doc("ad_1").set({
      advertiserId: ALICE_UID,
      advertiserName: "Alice",
      brandName: "DeshTech",
      title: "নতুন প্রোডাক্ট বিজ্ঞাপন",
      description: "ভিডিওসহ বিজ্ঞাপন অনুরোধ",
      contactNote: "অ্যাড চ্যাটে যোগাযোগ করুন",
      videoTitle: "Promo Clip",
      localFileName: "promo.mp4",
      durationMs: 15000,
      status: "pending",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot see Alice's pending ad; can only query approved ads
  await assertFails(bobDb.collection("ad_requests").doc("ad_1").get());
  await assertSucceeds(bobDb.collection("ad_requests").where("status", "==", "approved").get());

  // Spoofed unverified admin email cannot approve ad
  await assertFails(
    spoofedAdminDb.collection("ad_requests").doc("ad_1").update({
      status: "approved",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Verified admin approves ad -> now Bob can see approved ad
  await assertSucceeds(
    realAdminDb.collection("ad_requests").doc("ad_1").update({
      status: "approved",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(bobDb.collection("ad_requests").doc("ad_1").get());

  // Ad chat between Alice and verified Admin
  await assertSucceeds(
    aliceDb.collection("ad_chats").doc(ALICE_UID).set({
      advertiserId: ALICE_UID,
      advertiserName: "Alice",
      adTitle: "নতুন প্রোডাক্ট বিজ্ঞাপন",
      lastMessage: "অ্যাড দিতে চাই",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("ad_chats").doc(ALICE_UID).collection("messages").doc("am_1").set({
      threadId: ALICE_UID,
      advertiserId: ALICE_UID,
      senderId: ALICE_UID,
      senderName: "Alice",
      fromAdmin: false,
      text: "আমার অ্যাড ভিডিও পাঠাচ্ছি",
      videoTitle: "Promo Clip",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice cannot spoof fromAdmin: true
  await assertFails(
    aliceDb.collection("ad_chats").doc(ALICE_UID).collection("messages").doc("am_2").set({
      threadId: ALICE_UID,
      advertiserId: ALICE_UID,
      senderId: ALICE_UID,
      senderName: "Alice",
      fromAdmin: true,
      text: "Fake admin",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Real verified admin can list all ad chats and reply with fromAdmin: true
  await assertSucceeds(realAdminDb.collection("ad_chats").where("visibility", "==", "public").get());
  await assertSucceeds(
    realAdminDb.collection("ad_chats").doc(ALICE_UID).collection("messages").doc("am_3").set({
      threadId: ALICE_UID,
      advertiserId: ALICE_UID,
      senderId: ADMIN_UID,
      senderName: "Admin",
      fromAdmin: true,
      text: "আপনার বিজ্ঞাপন অনুমোদিত হয়েছে!",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );
});
