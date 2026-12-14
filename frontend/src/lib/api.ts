const BASE_URL = (process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080").replace(/\/$/, "");

export const ENDPOINTS = {
  LOGIN: `${BASE_URL}/api/auth/login`,
  REGISTER: `${BASE_URL}/api/auth/register`,
  TRIAGE: `${BASE_URL}/api/triage`,
  TRIAGE_STATUS: (id: number) => `${BASE_URL}/api/triage/${id}/status`,
  HUBS: `${BASE_URL}/api/hubs`,
  HUBS_MATCH: (item: string, city: string, qty: number) =>
    `${BASE_URL}/api/hubs/match?itemName=${encodeURIComponent(item)}&city=${encodeURIComponent(city)}&qty=${qty}`,
  SOPS: `${BASE_URL}/api/sops`,
  SOP_QUERY: `${BASE_URL}/api/sops/query`,
  HEALTH: `${BASE_URL}/api/health`,
};

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

export async function apiFetch<T>(url: string, options: RequestInit = {}, token?: string | null): Promise<T> {
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    ...(options.headers as Record<string, string> | undefined),
  };
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }

  const res = await fetch(url, { signal: AbortSignal.timeout(10000), ...options, headers });
  if (!res.ok) {
    const data = await res.json().catch(() => null);
    const message = res.status === 401 ? "Please sign in again." : data?.error || "Request failed (" + res.status + ")";
    throw new ApiError(res.status, message);
  }
  return (await res.json()) as T;
}
