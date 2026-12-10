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

const STORAGE_KEY = "pulsegrid_offline_triage_queue";

export function loadOfflineQueue(): TriagePayload[] {
  if (typeof window === "undefined") return [];
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    return raw ? (JSON.parse(raw) as TriagePayload[]) : [];
  } catch {
    return [];
  }
}

export function enqueueOfflineTriage(item: TriagePayload): TriagePayload[] {
  const current = loadOfflineQueue();
  const exists = current.some((x) => x.clientEventId === item.clientEventId);
  const next = exists ? current : [...current, { ...item, queuedAt: new Date().toISOString() }];
  window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  return next;
}

export function clearSyncedItem(clientEventId: string): TriagePayload[] {
  const next = loadOfflineQueue().filter((x) => x.clientEventId !== clientEventId);
  window.localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  return next;
}
