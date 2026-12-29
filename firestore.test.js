const { describe, it, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = "demo-no-project";
const DATABASE_ID = "ai-studio-android-polyforg-81f2a48f-43af-4ad5-b65f-0c725761ba8b";

const rules = fs.readFileSync("firestore.rules", "utf8");
const hostPort = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");

let testEnv;

function validProjectPayload(ownerId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    ownerId,
    name: "Sci-Fi Corridor",
    description: "Collaborative test scene",
    sceneJson: '{"objects":[]}',
    version: 1,
    checksum: "abcdef0123456789abcdef0123456789",
    visibility: "private",
    memberUids: [ownerId],
    memberRoles: { [ownerId]: "owner" },
    lastModifiedBy: ownerId,
    lastModifiedByName: "Alice",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validVersionPayload(ownerId, authorUid, memberUids, version = 1) {
  return {
    ownerId,
    memberUids,
    version,
    summary: `Snapshot v${version}`,
    checksum: "abcdef0123456789abcdef0123456789",
    sceneJson: '{"objects":[]}',
    authorUid,
    authorName: authorUid === ownerId ? "Alice" : "Bob",
    createdAt: new Date(Date.now() - 1000),
  };
}

function validActivityPayload(ownerId, actorUid, memberUids) {
  return {
    ownerId,
    memberUids,
    action: "VERSION_SAVED",
    detail: "Saved test scene",
    actorUid,
    actorName: actorUid === ownerId ? "Alice" : "Bob",
    createdAt: new Date(Date.now() - 1000),
  };
}

describe("POLYFORGE Firestore Zero-Trust Security Rules", () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        databaseId: DATABASE_ID,
        rules,
        host: hostPort[0],
        port: Number(hostPort[1]),
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  it("denies all unauthenticated reads and writes", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
    await assertFails(anonDb.collection("projects").get());
    await assertFails(anonDb.collection("projects").doc("p1").get());
    await assertFails(anonDb.collection("projects").doc("p1").set(validProjectPayload("u1")));
    await assertFails(anonDb.collection("sharedAssets").doc("a1").get());
    await assertFails(anonDb.collection("users").doc("u1").get());
    await assertFails(anonDb.collection("unknown_col").doc("x").set({ a: 1 }));
  });

  it("enforces owner-only /users profiles and /private subcollection", async () => {
    const aliceDb = testEnv.authenticatedContext("alice", { email: "alice@example.com", email_verified: true }).firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext("bob", { email: "bob@example.com", email_verified: true }).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 1000);

    await assertSucceeds(
      aliceDb.collection("users").doc("alice").set({
        userId: "alice",
        displayName: "Alice",
        createdAt: now,
        updatedAt: now,
      }),
    );
    await assertSucceeds(
      aliceDb.collection("users").doc("alice").collection("private").doc("info").set({
        userId: "alice",
        email: "alice@example.com",
        createdAt: now,
        updatedAt: now,
      }),
    );

    // Bob cannot read or mutate Alice's profile or private email
    await assertFails(bobDb.collection("users").doc("alice").get());
    await assertFails(bobDb.collection("users").doc("alice").collection("private").doc("info").get());
    await assertFails(bobDb.collection("users").doc("alice").update({ displayName: "Hacked", updatedAt: now }));
    // Nobody can list /users
    await assertFails(aliceDb.collection("users").get());
  });

  it("enforces exact project schema, owner-only creation, and blocks 'id' / oversized / future timestamp", async () => {
    const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext("bob").firestore(DATABASE_ID);

    // Valid create matching CloudCollabRepository payload
    await assertSucceeds(aliceDb.collection("projects").doc("proj_1").set(validProjectPayload("alice")));

    // Reject extra unexpected field (like "id")
    await assertFails(
      aliceDb.collection("projects").doc("proj_extra").set({ ...validProjectPayload("alice"), id: "proj_extra" }),
    );

    // Reject spoofing another owner
    await assertFails(bobDb.collection("projects").doc("proj_spoof").set(validProjectPayload("alice")));

    // Reject future timestamp
    await assertFails(
      aliceDb.collection("projects").doc("proj_future").set(
        validProjectPayload("alice", { createdAt: new Date(Date.now() + 3600_000) }),
      ),
    );

    // Reject oversized sceneJson (> 750 KB)
    await assertFails(
      aliceDb.collection("projects").doc("proj_big").set(
        validProjectPayload("alice", { sceneJson: "x".repeat(760_000) }),
      ),
    );

    // Reject version != 1 on create
    await assertFails(
      aliceDb.collection("projects").doc("proj_v2").set(validProjectPayload("alice", { version: 2 })),
    );
  });

  it("isolates projects and enforces owner vs editor vs viewer RBAC", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore(DATABASE_ID);
      await adminDb.collection("projects").doc("proj_shared").set(
        validProjectPayload("alice", {
          visibility: "shared",
          memberUids: ["alice", "editor1", "viewer1"],
          memberRoles: { alice: "owner", editor1: "editor", viewer1: "viewer" },
        }),
      );
    });

    const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
    const editorDb = testEnv.authenticatedContext("editor1").firestore(DATABASE_ID);
    const viewerDb = testEnv.authenticatedContext("viewer1").firestore(DATABASE_ID);
    const strangerDb = testEnv.authenticatedContext("stranger").firestore(DATABASE_ID);
    const now = new Date(Date.now() - 500);

    // Member queries succeed; stranger denied
    await assertSucceeds(aliceDb.collection("projects").where("memberUids", "array-contains", "alice").get());
    await assertSucceeds(editorDb.collection("projects").doc("proj_shared").get());
    await assertSucceeds(viewerDb.collection("projects").doc("proj_shared").get());
    await assertFails(strangerDb.collection("projects").doc("proj_shared").get());

    // Editor can update scene content & version, NOT visibility/ownership/members
    await assertSucceeds(
      editorDb.collection("projects").doc("proj_shared").update({
        sceneJson: '{"objects":["cube"]}',
        version: 2,
        checksum: "11111111222222223333333344444444",
        lastModifiedBy: "editor1",
        lastModifiedByName: "Ed",
        updatedAt: now,
      }),
    );
    await assertFails(
      editorDb.collection("projects").doc("proj_shared").update({
        visibility: "private",
        lastModifiedBy: "editor1",
        updatedAt: now,
      }),
    );
    await assertFails(
      editorDb.collection("projects").doc("proj_shared").update({
        ownerId: "editor1",
        lastModifiedBy: "editor1",
        updatedAt: now,
      }),
    );

    // Viewer cannot update content or delete
    await assertFails(
      viewerDb.collection("projects").doc("proj_shared").update({
        sceneJson: '{"objects":["bad"]}',
        version: 3,
        checksum: "99999999888888887777777766666666",
        lastModifiedBy: "viewer1",
        lastModifiedByName: "View",
        updatedAt: now,
      }),
    );
    await assertFails(editorDb.collection("projects").doc("proj_shared").delete());
    await assertFails(viewerDb.collection("projects").doc("proj_shared").delete());

    // Owner can change visibility and delete
    await assertSucceeds(
      aliceDb.collection("projects").doc("proj_shared").update({
        visibility: "private",
        lastModifiedBy: "alice",
        lastModifiedByName: "Alice",
        updatedAt: now,
      }),
    );
    await assertSucceeds(aliceDb.collection("projects").doc("proj_shared").delete());
  });

  it("enforces immutable versions, append-only activity, and verified-email invites", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore(DATABASE_ID);
      await adminDb.collection("projects").doc("proj_v").set(
        validProjectPayload("alice", {
          memberUids: ["alice", "editor1", "viewer1"],
          memberRoles: { alice: "owner", editor1: "editor", viewer1: "viewer" },
        }),
      );
    });

    const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
    const editorDb = testEnv.authenticatedContext("editor1").firestore(DATABASE_ID);
    const viewerDb = testEnv.authenticatedContext("viewer1").firestore(DATABASE_ID);
    const inviteeVerifiedDb = testEnv.authenticatedContext("carol", { email: "carol@example.com", email_verified: true }).firestore(DATABASE_ID);
    const inviteeUnverifiedDb = testEnv.authenticatedContext("carol2", { email: "carol@example.com", email_verified: false }).firestore(DATABASE_ID);
    const now = new Date(Date.now() - 500);

    // Editor can create version snapshot; viewer cannot
    await assertSucceeds(
      editorDb.collection("projects").doc("proj_v").collection("versions").doc("v_1").set(
        validVersionPayload("alice", "editor1", ["alice", "editor1", "viewer1"], 1),
      ),
    );
    await assertFails(
      viewerDb.collection("projects").doc("proj_v").collection("versions").doc("v_bad").set(
        validVersionPayload("alice", "viewer1", ["alice", "editor1", "viewer1"], 2),
      ),
    );
    // Versions are immutable
    await assertFails(
      aliceDb.collection("projects").doc("proj_v").collection("versions").doc("v_1").update({ summary: "tampered" }),
    );

    // Activity is append-only
    await assertSucceeds(
      viewerDb.collection("projects").doc("proj_v").collection("activity").doc("act_1").set(
        validActivityPayload("alice", "viewer1", ["alice", "editor1", "viewer1"]),
      ),
    );
    await assertFails(
      aliceDb.collection("projects").doc("proj_v").collection("activity").doc("act_1").update({ detail: "tampered" }),
    );

    // Owner creates pending invite; verified invitee can read & accept; unverified cannot
    await assertSucceeds(
      aliceDb.collection("projects").doc("proj_v").collection("invites").doc("inv_1").set({
        ownerId: "alice",
        projectName: "Sci-Fi Corridor",
        inviterName: "Alice",
        inviteeEmail: "carol@example.com",
        role: "editor",
        status: "pending",
        createdAt: now,
        updatedAt: now,
      }),
    );
    await assertSucceeds(inviteeVerifiedDb.collection("projects").doc("proj_v").collection("invites").doc("inv_1").get());
    await assertFails(inviteeUnverifiedDb.collection("projects").doc("proj_v").collection("invites").doc("inv_1").get());
    await assertSucceeds(
      inviteeVerifiedDb.collection("projects").doc("proj_v").collection("invites").doc("inv_1").update({
        status: "accepted",
        updatedAt: now,
      }),
    );
  });

  it("enforces sharedAssets query and owner-only edits/deletes", async () => {
    const aliceDb = testEnv.authenticatedContext("alice").firestore(DATABASE_ID);
    const bobDb = testEnv.authenticatedContext("bob").firestore(DATABASE_ID);
    const now = new Date(Date.now() - 500);

    await assertSucceeds(
      aliceDb.collection("sharedAssets").doc("mat_1").set({
        ownerId: "alice",
        ownerName: "Alice",
        name: "Brushed Gold",
        category: "Material",
        payloadJson: '{"r":1.0,"g":0.8,"b":0.2}',
        isShared: true,
        createdAt: now,
        updatedAt: now,
      }),
    );
    await assertSucceeds(bobDb.collection("sharedAssets").where("isShared", "==", true).get());
    await assertFails(bobDb.collection("sharedAssets").doc("mat_1").update({ name: "Stolen", updatedAt: now }));
    await assertFails(bobDb.collection("sharedAssets").doc("mat_1").delete());
    await assertSucceeds(aliceDb.collection("sharedAssets").doc("mat_1").delete());
  });
});
