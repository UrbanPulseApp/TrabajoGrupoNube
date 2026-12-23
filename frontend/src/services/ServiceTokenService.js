import { apiFetch, responseError } from "./ApiClient.js";

// Access tokens for the microservices (ADR-17).
// The monolith issues them from the session (POST /api/auth/tokens). They are kept ONLY in memory:
// never in localStorage, sessionStorage or cookies, so they disappear when the tab is closed and
// a script cannot read them from storage. They last 5 minutes and are requested again when needed.

export const AUDIT_AUDIENCE = "urbanpulse-audit";

// Renew a little before expiry so a token never expires while a request is on its way.
const RENEW_BEFORE_MS = 30_000;

const tokens = new Map(); // audience -> { value, expiresAt }

async function requestToken(audience) {
  const response = await apiFetch("/api/auth/tokens", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ audience }),
  });
  if (!response.ok) throw await responseError(response, "No se pudo obtener acceso al servicio");
  const data = await response.json();
  return { value: data.accessToken, expiresAt: Date.now() + data.expiresIn * 1000 };
}

export async function getServiceToken(audience) {
  const current = tokens.get(audience);
  if (current && current.expiresAt - RENEW_BEFORE_MS > Date.now()) return current.value;
  const token = await requestToken(audience);
  tokens.set(audience, token);
  return token.value;
}

// Forget every token, e.g. on logout or after a 401 from a microservice.
export function clearServiceTokens() {
  tokens.clear();
}

// fetch() to a microservice through the entry proxy, with "Authorization: Bearer <token>".
// If the service answers 401 (expired or rotated key), it asks for a new token once and retries.
export async function serviceFetch(audience, url, options = {}) {
  const send = async () => {
    const headers = new Headers(options.headers || {});
    headers.set("Authorization", `Bearer ${await getServiceToken(audience)}`);
    return fetch(url, { ...options, headers });
  };
  let response = await send();
  if (response.status === 401) {
    tokens.delete(audience);
    response = await send();
  }
  return response;
}
