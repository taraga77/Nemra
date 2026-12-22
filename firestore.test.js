const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const SUP_UID = "sup_bootstrapped_1";
const SUP_EMAIL = "taraga0918@gmail.com";
const SUP2_UID = "sup_second_2";
const DRIVER_UID = "driver_user_1";
const OTHER_UID = "other_user_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function supervisorContext() {
  return testEnv.authenticatedContext(SUP_UID, {
    email: SUP_EMAIL,
    email_verified: true,
  });
}

function unverifiedSpoofSupervisorContext() {
  return testEnv.authenticatedContext("spoof_uid", {
    email: SUP_EMAIL,
    email_verified: false,
  });
}

function driverContext(uid = DRIVER_UID) {
  return testEnv.authenticatedContext(uid, {
    email: "driver1@example.com",
    email_verified: true,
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
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("queue").where("queueScope", "==", "route_61").get()
  );
  await assertFails(unauthDb.collection("queue_meta").doc("state").get());
  await assertFails(unauthDb.collection("drivers").doc("drv_1").get());
  await assertFails(unauthDb.collection("trips").doc("trip_1").get());
  await assertFails(unauthDb.collection("activity_logs").doc("log_1").get());
});

test("Email spoofing with unverified supervisor email is denied", async () => {
  const spoofDb = unverifiedSpoofSupervisorContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    spoofDb.collection("queue_meta").doc("state").set({
      queueScope: "route_61",
      waitingIds: [],
      onTripIds: [],
      version: 1,
      lastUpdatedBy: "spoof_uid",
      updatedAt: now,
    })
  );
  await assertFails(spoofDb.collection("users").get());
});

test("Driver cannot self-assign SUPERVISOR role or modify queue/drivers", async () => {
  const drvDb = driverContext().firestore();
  const now = new Date(Date.now() - 1000);

  // Escalation to SUPERVISOR blocked
  await assertFails(
    drvDb.collection("users").doc(DRIVER_UID).set({
      userId: DRIVER_UID,
      fullName: "أحمد محمد",
      email: "driver1@example.com",
      role: "SUPERVISOR",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Normal DRIVER profile creation allowed
  await assertSucceeds(
    drvDb.collection("users").doc(DRIVER_UID).set({
      userId: DRIVER_UID,
      fullName: "أحمد محمد",
      email: "driver1@example.com",
      role: "DRIVER",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Driver cannot add themselves to queue
  await assertFails(
    drvDb.collection("queue").doc("drv_1").set({
      driverId: "drv_1",
      ownerUserId: DRIVER_UID,
      driverName: "أحمد محمد",
      rickshawNumber: "1001",
      position: 1,
      status: "WAITING",
      queueScope: "route_61",
      supervisorId: DRIVER_UID,
      updatedAt: now,
    })
  );
});

test("Supervisor can register driver, enforce unique rickshaw index, and manage queue atomically", async () => {
  const supDb = supervisorContext().firestore();
  const drvDb = driverContext().firestore();
  const now = new Date(Date.now() - 5000);

  // Register driver record
  await assertSucceeds(
    supDb.collection("drivers").doc("drv_1").set({
      fullName: "أحمد محمد",
      rickshawNumber: "1001",
      phoneNumber: "0912345678",
      ownerUserId: DRIVER_UID,
      active: true,
      supervisorUids: [SUP_UID],
      createdBy: SUP_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject ghost field (Shadow Update Test)
  await assertFails(
    supDb.collection("drivers").doc("drv_2").set({
      fullName: "محمد علي",
      rickshawNumber: "1002",
      phoneNumber: "0912345679",
      active: true,
      supervisorUids: [SUP_UID],
      createdBy: SUP_UID,
      createdAt: now,
      updatedAt: now,
      isVerified: true,
    })
  );

  // Rickshaw index create succeeds once; overwrite/delete blocked
  await assertSucceeds(
    supDb.collection("rickshaw_index").doc("1001").set({
      driverId: "drv_1",
      rickshawNumber: "1001",
      createdAt: now,
    })
  );
  await assertFails(
    supDb.collection("rickshaw_index").doc("1001").update({
      driverId: "drv_2",
    })
  );

  // Queue meta create & update
  await assertSucceeds(
    supDb.collection("queue_meta").doc("state").set({
      queueScope: "route_61",
      waitingIds: ["drv_1"],
      onTripIds: [],
      version: 1,
      lastUpdatedBy: SUP_UID,
      updatedAt: now,
    })
  );

  // Queue entry create (no @DocumentId `id` field)
  await assertSucceeds(
    supDb.collection("queue").doc("drv_1").set({
      driverId: "drv_1",
      ownerUserId: DRIVER_UID,
      driverName: "أحمد محمد",
      rickshawNumber: "1001",
      position: 1,
      status: "WAITING",
      queueScope: "route_61",
      supervisorId: SUP_UID,
      addedAt: now,
      updatedAt: now,
    })
  );

  // Driver filtered queue query succeeds; unfiltered query fails
  await assertSucceeds(
    drvDb.collection("queue").where("queueScope", "==", "route_61").get()
  );
  await assertFails(drvDb.collection("queue").get());

  // Cross-user PII read on users doc blocked
  await assertFails(
    testEnv.authenticatedContext(OTHER_UID).firestore().collection("users").doc(DRIVER_UID).get()
  );
});

test("Trip terminal lock and targeted notification read-only mutation", async () => {
  const supDb = supervisorContext().firestore();
  const drvDb = driverContext().firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = new Date(Date.now() - 4000);

  await assertSucceeds(
    supDb.collection("trips").doc("trip_1").set({
      driverId: "drv_1",
      ownerUserId: DRIVER_UID,
      driverName: "أحمد محمد",
      rickshawNumber: "1001",
      calledBy: SUP_UID,
      calledByName: "المشرف الأول",
      status: "ON_TRIP",
      supervisorUids: [SUP_UID],
      departureTime: now,
    })
  );

  // Driver reads own trips only; other user denied
  await assertSucceeds(
    drvDb.collection("trips").where("ownerUserId", "==", DRIVER_UID).get()
  );
  await assertFails(
    otherDb.collection("trips").where("ownerUserId", "==", DRIVER_UID).get()
  );

  // Supervisor completes trip (re-add to queue)
  await assertSucceeds(
    supDb.collection("trips").doc("trip_1").update({
      status: "COMPLETED",
      returnTime: new Date(Date.now() - 1000),
      reAddedBy: SUP_UID,
      reAddedByName: "المشرف الأول",
      supervisorUids: [SUP_UID],
    })
  );

  // Terminal state lock: COMPLETED trip cannot be mutated again
  await assertFails(
    supDb.collection("trips").doc("trip_1").update({
      status: "COMPLETED",
      returnTime: new Date(Date.now() - 500),
      reAddedBy: SUP_UID,
      reAddedByName: "المشرف الأول",
      supervisorUids: [SUP_UID],
    })
  );

  // Targeted notification: driver can mark read=true, cannot tamper message or other user's notif
  await assertSucceeds(
    supDb.collection("notifications").doc("notif_1").set({
      driverId: "drv_1",
      ownerUserId: DRIVER_UID,
      title: "دورك جاء!",
      message: "الرجاء التوجه الآن لتحميل الركاب في خط 61.",
      read: false,
      supervisorUids: [SUP_UID],
      createdAt: now,
    })
  );

  await assertFails(
    drvDb.collection("notifications").doc("notif_1").update({
      read: true,
      message: "رسالة معدلة",
    })
  );
  await assertFails(
    otherDb.collection("notifications").doc("notif_1").update({
      read: true,
    })
  );
  await assertSucceeds(
    drvDb.collection("notifications").doc("notif_1").update({
      read: true,
    })
  );
});

test("Activity logs are immutable and supervisor-only; future timestamps rejected", async () => {
  const supDb = supervisorContext().firestore();
  const drvDb = driverContext().firestore();
  const now = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 60000);

  // Future timestamp rejected
  await assertFails(
    supDb.collection("activity_logs").doc("log_future").set({
      supervisorId: SUP_UID,
      supervisorName: "المشرف",
      action: "CALL_NEXT",
      driverId: "drv_1",
      driverName: "أحمد محمد",
      rickshawNumber: "1001",
      details: "استدعاء الركشة 1001",
      supervisorUids: [SUP_UID],
      timestamp: future,
    })
  );

  await assertSucceeds(
    supDb.collection("activity_logs").doc("log_1").set({
      supervisorId: SUP_UID,
      supervisorName: "المشرف",
      action: "CALL_NEXT",
      driverId: "drv_1",
      driverName: "أحمد محمد",
      rickshawNumber: "1001",
      details: "استدعاء الركشة 1001",
      supervisorUids: [SUP_UID],
      timestamp: now,
    })
  );

  await assertFails(drvDb.collection("activity_logs").doc("log_1").get());
  await assertFails(
    supDb.collection("activity_logs").doc("log_1").update({ details: "تم التعديل" })
  );
  await assertFails(supDb.collection("activity_logs").doc("log_1").delete());
});

test("Authorized second supervisor in /supervisors can manage queue via supervisorUids", async () => {
  const supDb = supervisorContext().firestore();
  const sup2Db = testEnv
    .authenticatedContext(SUP2_UID, { email: "sup2@example.com", email_verified: true })
    .firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    supDb.collection("supervisors").doc(SUP2_UID).set({
      supervisorUid: SUP2_UID,
      email: "sup2@example.com",
      fullName: "المشرف الثاني",
      addedBy: SUP_UID,
      createdAt: now,
    })
  );

  await assertSucceeds(
    supDb.collection("drivers").doc("drv_shared").set({
      fullName: "عمر حسن",
      rickshawNumber: "1003",
      phoneNumber: "0912345680",
      active: true,
      supervisorUids: [SUP_UID, SUP2_UID],
      createdBy: SUP_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    sup2Db
      .collection("drivers")
      .where("supervisorUids", "array-contains", SUP2_UID)
      .get()
  );
});
