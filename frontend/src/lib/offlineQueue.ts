export interface TriagePayload {
  clientEventId: string;
  patientName: string;
  symptoms: string;
  severity: "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
  neededItem: string;
  quantity: number;
  location: string;
  queuedAt?: string;
}

const legacyKey = "pulsegrid_offline_triage_queue";

function keyFor(email: string) {
  if (!email.trim()) throw new Error("Sign in before opening a queue.");
  return legacyKey + ":" + email.trim().toLowerCase();
}

export function loadOfflineQueue(email: string): TriagePayload[] {
  const raw = window.localStorage.getItem(keyFor(email));
  if (!raw) return [];
  const records: unknown = JSON.parse(raw);
  if (!Array.isArray(records) || records.some(row => !row || typeof row.clientEventId !== "string")) {
    throw new Error("This browser queue needs review. Its contents have been preserved.");
  }
  return records;
}

export function enqueueOfflineTriage(email: string, item: TriagePayload): TriagePayload[] {
  const current = loadOfflineQueue(email);
  if (current.some(row => row.clientEventId === item.clientEventId)) return current;
  const next = [...current, { ...item, queuedAt: new Date().toISOString() }];
  window.localStorage.setItem(keyFor(email), JSON.stringify(next));
  return next;
}

export function clearSyncedItem(email: string, clientEventId: string): TriagePayload[] {
  const next = loadOfflineQueue(email).filter(row => row.clientEventId !== clientEventId);
  window.localStorage.setItem(keyFor(email), JSON.stringify(next));
  return next;
}

export function hasUnassignedRecords(): boolean {
  const raw = window.localStorage.getItem(legacyKey);
  return !!raw && raw !== "[]";
}
