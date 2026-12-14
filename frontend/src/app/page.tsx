"use client";

import { useCallback, useEffect, useState } from "react";
import { apiFetch, ENDPOINTS } from "@/lib/api";
import { clearSyncedItem, enqueueOfflineTriage, loadOfflineQueue, TriagePayload } from "@/lib/offlineQueue";

interface AuthState {
  token: string;
  email: string;
  name: string;
  role: "RESPONDER" | "REVIEWER" | "ADMIN";
}

interface TriageCase {
  id: number;
  clientEventId: string;
  patientName: string;
  symptoms: string;
  severity: "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
  neededItem: string;
  quantity: number;
  location: string;
  status: "PENDING" | "DISPATCHED" | "RESOLVED";
  createdByEmail: string;
  createdAt: string;
  idempotentReplay: boolean;
}

interface HubMatch {
  id: number;
  name: string;
  city: string;
  itemName: string;
  availableQty: number;
  distanceKm: number;
  contactPhone: string;
  canFulfillFully: boolean;
}

interface SopQueryResponse {
  answer: string;
  sourceMode: string;
  citations: {
    documentId: string;
    documentTitle: string;
    chunkIndex: number;
    score: number;
    excerpt: string;
  }[];
  structuredTriage: {
    recommendedSeverity: string;
    suggestedSupplyItem: string;
    grounded: boolean;
    protocolCount: number;
  };
}

export default function HomePage() {
  const [auth, setAuth] = useState<AuthState | null>(null);
  const [email, setEmail] = useState("responder@pulsegrid.org");
  const [password, setPassword] = useState("Pulse@123");
  const [simulatedOffline, setSimulatedOffline] = useState(false);
  const [browserOnline, setBrowserOnline] = useState(true);
  const [queue, setQueue] = useState<TriagePayload[]>([]);
  const [cases, setCases] = useState<TriageCase[]>([]);
  const [hubMatches, setHubMatches] = useState<HubMatch[]>([]);
  const [statusMsg, setStatusMsg] = useState("");

  // Triage form
  const [patientName, setPatientName] = useState("");
  const [symptoms, setSymptoms] = useState("");
  const [severity, setSeverity] = useState<"LOW" | "MEDIUM" | "HIGH" | "CRITICAL">("CRITICAL");
  const [neededItem, setNeededItem] = useState("oxygen_cylinders");
  const [quantity, setQuantity] = useState(5);
  const [location, setLocation] = useState("Delhi");

  // SOP RAG query
  const [question, setQuestion] = useState("What should we do when SpO2 is below 90 percent?");
  const [ragResult, setRagResult] = useState<SopQueryResponse | null>(null);

  const isEffectiveOnline = browserOnline && !simulatedOffline;

  const refreshCases = useCallback(async (token: string) => {
    try {
      const triageList = await apiFetch<TriageCase[]>(ENDPOINTS.TRIAGE, {}, token);
      setCases(triageList);
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : "Failed to load triage cases");
    }
  }, []);

  const refreshHubMatches = useCallback(
    async (token: string, item: string, city: string, qty: number) => {
      if (!item.trim()) return;
      try {
        const hubList = await apiFetch<HubMatch[]>(
          ENDPOINTS.HUBS_MATCH(item, city, Math.max(1, qty)),
          {},
          token
        );
        setHubMatches(hubList);
      } catch (err) {
        setStatusMsg(err instanceof Error ? err.message : "Failed to load hub matches");
      }
    },
    []
  );

  const flushOfflineQueue = useCallback(async () => {
    if (!auth || !isEffectiveOnline) return;
    const pending = loadOfflineQueue();
    if (pending.length === 0) return;

    let synced = 0;
    for (const item of pending) {
      try {
        await apiFetch<TriageCase>(
          ENDPOINTS.TRIAGE,
          { method: "POST", body: JSON.stringify(item) },
          auth.token
        );
        setQueue(clearSyncedItem(item.clientEventId));
        synced++;
      } catch {
        break;
      }
    }
    if (synced > 0) {
      setStatusMsg(`Synced ${synced} offline triage item(s) idempotently.`);
      refreshCases(auth.token);
    }
  }, [auth, isEffectiveOnline, refreshCases]);

  useEffect(() => {
    setBrowserOnline(typeof navigator !== "undefined" ? navigator.onLine : true);
    setQueue(loadOfflineQueue());
    const onOnline = () => setBrowserOnline(true);
    const onOffline = () => setBrowserOnline(false);
    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    return () => {
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
    };
  }, []);

  useEffect(() => {
    if (auth && isEffectiveOnline) {
      flushOfflineQueue();
      refreshCases(auth.token);
    }
  }, [auth, isEffectiveOnline, flushOfflineQueue, refreshCases]);

  useEffect(() => {
    if (!auth || !isEffectiveOnline) return;
    const timer = setTimeout(() => {
      refreshHubMatches(auth.token, neededItem, location, quantity);
    }, 250);
    return () => clearTimeout(timer);
  }, [auth, isEffectiveOnline, neededItem, location, quantity, refreshHubMatches]);

  async function handleLogin(e: React.FormEvent, overrideEmail?: string) {
    e.preventDefault();
    try {
      const res = await apiFetch<AuthState>(ENDPOINTS.LOGIN, {
        method: "POST",
        body: JSON.stringify({ email: overrideEmail ?? email, password }),
      });
      setAuth(res);
      setStatusMsg(`Signed in as ${res.name} (${res.role})`);
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : "Login failed");
    }
  }

  async function handleCreateTriage(e: React.FormEvent) {
    e.preventDefault();
    const payload: TriagePayload = {
      clientEventId: `evt-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      patientName,
      symptoms,
      severity,
      neededItem,
      quantity,
      location,
    };

    if (!isEffectiveOnline || !auth) {
      setQueue(enqueueOfflineTriage(payload));
      setStatusMsg("Offline mode: saved triage case to local browser queue.");
      setPatientName("");
      setSymptoms("");
      return;
    }

    try {
      await apiFetch<TriageCase>(
        ENDPOINTS.TRIAGE,
        { method: "POST", body: JSON.stringify(payload) },
        auth.token
      );
      setStatusMsg("Triage logged and matched against nearby relief hubs.");
      setPatientName("");
      setSymptoms("");
      refreshCases(auth.token);
      refreshHubMatches(auth.token, neededItem, location, quantity);
    } catch {
      setQueue(enqueueOfflineTriage(payload));
      setStatusMsg("Backend unreachable: saved locally for automatic retry.");
    }
  }

  async function handleStatusChange(id: number, nextStatus: "DISPATCHED" | "RESOLVED") {
    if (!auth) return;
    try {
      await apiFetch(
        ENDPOINTS.TRIAGE_STATUS(id),
        { method: "PATCH", body: JSON.stringify({ status: nextStatus }) },
        auth.token
      );
      refreshCases(auth.token);
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : "Action restricted to REVIEWER or ADMIN");
    }
  }

  async function handleAskSop(e: React.FormEvent) {
    e.preventDefault();
    if (!auth) return;
    try {
      const res = await apiFetch<SopQueryResponse>(
        ENDPOINTS.SOP_QUERY,
        { method: "POST", body: JSON.stringify({ question, topK: 3 }) },
        auth.token
      );
      setRagResult(res);
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : "SOP query failed");
    }
  }

  return (
    <main className="mx-auto max-w-6xl px-6 py-8">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-zinc-300 pb-5">
        <div>
          <p className="text-xs font-semibold tracking-wider text-teal-800 uppercase">
            Hacknovate 8.0 • Team Baki • Open Innovation
          </p>
          <h1 className="font-serif text-3xl font-bold text-zinc-900">PulseGrid</h1>
          <p className="text-sm text-zinc-600">
            Offline-first crisis triage, cited medical SOP lookup, and relief supply matching.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setSimulatedOffline((v) => !v)}
            className={`rounded border px-3 py-1.5 text-xs font-semibold ${
              isEffectiveOnline
                ? "border-teal-700 bg-teal-50 text-teal-800"
                : "border-amber-700 bg-amber-50 text-amber-900"
            }`}
          >
            {isEffectiveOnline ? "Online (Click to Test Offline)" : "Offline Mode Active"}
          </button>
          {queue.length > 0 && (
            <span className="rounded bg-amber-100 px-2.5 py-1 text-xs font-semibold text-amber-900">
              {queue.length} Pending Sync
            </span>
          )}
          {auth && (
            <button
              type="button"
              onClick={() => setAuth(null)}
              className="rounded border border-zinc-300 bg-white px-3 py-1.5 text-xs font-medium text-zinc-700"
            >
              Sign Out ({auth.role})
            </button>
          )}
        </div>
      </header>

      {statusMsg && (
        <div className="mt-4 rounded border border-zinc-300 bg-white px-4 py-2.5 text-sm text-zinc-800">
          {statusMsg}
        </div>
      )}

      {!auth ? (
        <section className="mx-auto mt-10 max-w-md rounded border border-zinc-300 bg-white p-6">
          <h2 className="font-serif text-xl font-bold">Sign in to PulseGrid</h2>
          <p className="mt-1 text-xs text-zinc-500">
            Use seeded demo accounts or test offline queue capture below.
          </p>
          <form onSubmit={handleLogin} className="mt-4 space-y-3">
            <input
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="Email"
              className="w-full rounded border border-zinc-300 px-3 py-2 text-sm"
              required
            />
            <input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Password"
              className="w-full rounded border border-zinc-300 px-3 py-2 text-sm"
              required
            />
            <button
              type="submit"
              className="w-full rounded bg-teal-800 py-2 text-sm font-semibold text-white hover:bg-teal-900"
            >
              Sign In
            </button>
          </form>
          <div className="mt-4 flex gap-2">
            <button
              type="button"
              onClick={(e) => {
                setEmail("responder@pulsegrid.org");
                handleLogin(e, "responder@pulsegrid.org");
              }}
              className="flex-1 rounded border border-zinc-300 py-1.5 text-xs font-medium"
            >
              Demo Responder
            </button>
            <button
              type="button"
              onClick={(e) => {
                setEmail("reviewer@pulsegrid.org");
                handleLogin(e, "reviewer@pulsegrid.org");
              }}
              className="flex-1 rounded border border-zinc-300 py-1.5 text-xs font-medium"
            >
              Demo Reviewer
            </button>
          </div>
        </section>
      ) : (
        <div className="mt-6 grid gap-6 lg:grid-cols-3">
          {/* Left: Triage Intake */}
          <section className="rounded border border-zinc-300 bg-white p-5">
            <h2 className="font-serif text-lg font-bold">Log Triage & Supply Need</h2>
            <p className="mt-0.5 text-xs text-zinc-500">
              Works offline via local browser queue with idempotent sync.
            </p>
            <form onSubmit={handleCreateTriage} className="mt-4 space-y-3">
              <input
                value={patientName}
                onChange={(e) => setPatientName(e.target.value)}
                placeholder="Patient Name"
                className="w-full rounded border border-zinc-300 px-3 py-2 text-sm"
                required
              />
              <textarea
                value={symptoms}
                onChange={(e) => setSymptoms(e.target.value)}
                placeholder="Symptoms / Vitals (e.g., SpO2 86%, breathless)"
                rows={2}
                className="w-full rounded border border-zinc-300 px-3 py-2 text-sm"
                required
              />
              <div className="grid grid-cols-2 gap-2">
                <select
                  value={severity}
                  onChange={(e) => setSeverity(e.target.value as TriagePayload["severity"])}
                  className="rounded border border-zinc-300 px-2 py-2 text-sm"
                >
                  <option value="LOW">LOW</option>
                  <option value="MEDIUM">MEDIUM</option>
                  <option value="HIGH">HIGH</option>
                  <option value="CRITICAL">CRITICAL</option>
                </select>
                <input
                  type="number"
                  min={1}
                  value={quantity}
                  onChange={(e) => setQuantity(Number(e.target.value))}
                  className="rounded border border-zinc-300 px-3 py-2 text-sm"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <input
                  value={neededItem}
                  onChange={(e) => setNeededItem(e.target.value)}
                  placeholder="Supply Item"
                  className="rounded border border-zinc-300 px-3 py-2 text-sm"
                  required
                />
                <input
                  value={location}
                  onChange={(e) => setLocation(e.target.value)}
                  placeholder="City"
                  className="rounded border border-zinc-300 px-3 py-2 text-sm"
                  required
                />
              </div>
              <button
                type="submit"
                className="w-full rounded bg-teal-800 py-2 text-sm font-semibold text-white hover:bg-teal-900"
              >
                {isEffectiveOnline ? "Submit Triage Case" : "Save to Offline Queue"}
              </button>
            </form>
          </section>

          {/* Middle: Active Cases & Hub Match */}
          <section className="space-y-6">
            <div className="rounded border border-zinc-300 bg-white p-5">
              <h2 className="font-serif text-lg font-bold">Active Triage Queue ({cases.length})</h2>
              <div className="mt-3 max-h-64 space-y-2.5 overflow-y-auto">
                {cases.map((c) => (
                  <div key={c.id} className="rounded border border-zinc-200 p-3 text-sm">
                    <div className="flex items-center justify-between">
                      <span className="font-semibold">{c.patientName}</span>
                      <span className="rounded bg-zinc-100 px-2 py-0.5 text-xs font-semibold">
                        {c.severity} • {c.status}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-zinc-600">{c.symptoms}</p>
                    <p className="mt-1 text-xs font-medium text-teal-800">
                      Needs: {c.quantity}× {c.neededItem} ({c.location})
                    </p>
                    {auth.role !== "RESPONDER" && c.status === "PENDING" && (
                      <button
                        type="button"
                        onClick={() => handleStatusChange(c.id, "DISPATCHED")}
                        className="mt-2 rounded bg-zinc-900 px-2.5 py-1 text-xs font-semibold text-white"
                      >
                        Approve & Dispatch
                      </button>
                    )}
                    {auth.role !== "RESPONDER" && c.status === "DISPATCHED" && (
                      <button
                        type="button"
                        onClick={() => handleStatusChange(c.id, "RESOLVED")}
                        className="mt-2 rounded bg-teal-800 px-2.5 py-1 text-xs font-semibold text-white"
                      >
                        Mark Resolved
                      </button>
                    )}
                  </div>
                ))}
                {cases.length === 0 && (
                  <p className="text-xs text-zinc-500">No triage cases logged yet.</p>
                )}
              </div>
            </div>

            <div className="rounded border border-zinc-300 bg-white p-5">
              <h2 className="font-serif text-lg font-bold">Nearest Stocked Relief Hubs</h2>
              <div className="mt-3 space-y-2">
                {hubMatches.map((h) => (
                  <div key={h.id} className="flex items-center justify-between rounded border border-zinc-200 p-2.5 text-xs">
                    <div>
                      <p className="font-semibold text-zinc-900">{h.name}</p>
                      <p className="text-zinc-500">
                        {h.city} • {h.distanceKm} km away • {h.availableQty} {h.itemName}
                      </p>
                    </div>
                    <span
                      className={`rounded px-2 py-0.5 font-semibold ${
                        h.canFulfillFully ? "bg-teal-50 text-teal-800" : "bg-zinc-100 text-zinc-700"
                      }`}
                    >
                      {h.canFulfillFully ? "Full Match" : "Partial"}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          </section>

          {/* Right: Cited SOP RAG Q&A */}
          <section className="rounded border border-zinc-300 bg-white p-5">
            <h2 className="font-serif text-lg font-bold">Emergency SOP Assistant (RAG)</h2>
            <p className="mt-0.5 text-xs text-zinc-500">
              Grounded answers with chunk citations and structured JSON extraction.
            </p>
            <form onSubmit={handleAskSop} className="mt-4 space-y-2">
              <textarea
                value={question}
                onChange={(e) => setQuestion(e.target.value)}
                rows={2}
                className="w-full rounded border border-zinc-300 px-3 py-2 text-sm"
              />
              <button
                type="submit"
                className="w-full rounded bg-zinc-900 py-2 text-sm font-semibold text-white hover:bg-zinc-800"
              >
                Query SOP Knowledge Base
              </button>
            </form>

            {ragResult && (
              <div className="mt-4 space-y-3 text-xs">
                <div className="rounded bg-zinc-50 p-3">
                  <p className="font-semibold text-teal-800">Grounded Answer ({ragResult.sourceMode})</p>
                  <p className="mt-1 text-zinc-800">{ragResult.answer}</p>
                </div>
                <div className="rounded border border-zinc-200 p-3">
                  <p className="font-semibold text-zinc-900">Structured JSON Triage</p>
                  <pre className="mt-1 overflow-x-auto font-mono text-[11px] text-zinc-700">
                    {JSON.stringify(ragResult.structuredTriage, null, 2)}
                  </pre>
                </div>
                {ragResult.citations.length > 0 && (
                  <div className="space-y-1.5">
                    <p className="font-semibold text-zinc-900">Citations</p>
                    {ragResult.citations.map((cit, idx) => (
                      <div key={idx} className="rounded border border-zinc-200 p-2 text-[11px] text-zinc-600">
                        <span className="font-semibold text-zinc-900">
                          {cit.documentTitle} (chunk #{cit.chunkIndex}, score {cit.score})
                        </span>
                        <p className="mt-0.5">{cit.excerpt}</p>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}
          </section>
        </div>
      )}
    </main>
  );
}
