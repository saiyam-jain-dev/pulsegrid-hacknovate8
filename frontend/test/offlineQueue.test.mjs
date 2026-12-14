import test from "node:test";
import assert from "node:assert/strict";
import {
  loadOfflineQueue, clearSyncedItem, enqueueOfflineTriage, hasUnassignedRecords
} from "../src/lib/offlineQueue.ts";

const data = new Map();
globalThis.window = {localStorage: {
  getItem: key => data.get(key) ?? null,
  setItem: (key, value) => data.set(key, value)
}};
const owner = "responder@example.org";
const reviewer = "reviewer@example.org";
const record = { clientEventId: "drill-7", patientName: "Drill 7", quantity: 5 };

test("The active account can retry without duplicate rows or clearing a colleague's record", () => {
  data.clear();
  enqueueOfflineTriage(owner, record);
  enqueueOfflineTriage(owner.toUpperCase(), record);
  assert.equal(loadOfflineQueue(owner).length, 1);
  assert.equal(loadOfflineQueue(reviewer).length, 0);
  enqueueOfflineTriage(reviewer, record);
  clearSyncedItem(owner, record.clientEventId);
  assert.equal(loadOfflineQueue(owner).length, 0);
  assert.equal(loadOfflineQueue(reviewer).length, 1);
});

test("A legacy record stays unassigned when someone signs in", () => {
  data.clear();
  data.set("pulsegrid_offline_triage_queue", JSON.stringify([record]));
  assert.equal(hasUnassignedRecords(), true);
  assert.deepEqual(loadOfflineQueue(owner), []);
});

test("Unreadable records survive a failed save", () => {
  data.clear();
  enqueueOfflineTriage(owner, record);
  const key = [...data.keys()][0];
  data.set(key, "invalid");
  assert.throws(() => enqueueOfflineTriage(owner, record));
  assert.equal(data.get(key), "invalid");
});
