import { apiFetch, clearCsrfToken, responseError } from "./ApiClient.js";
import { clearServiceTokens } from "./ServiceTokenService.js";

export async function getCsrfToken() {
  await apiFetch("/api/auth/csrf");
}

export async function getCurrentUser() {
  const response = await apiFetch("/api/auth/me");
  if (response.status === 401) return null;
  if (!response.ok) throw await responseError(response, "No se pudo comprobar la sesión");
  return response.json();
}

export async function login(credentials) {
  // Solicita un token CSRF nuevo antes de enviar el POST de login
  await getCsrfToken();

  const response = await apiFetch("/api/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(credentials),
  });
  if (!response.ok) throw await responseError(response, "No se pudo iniciar sesión");
  return response.json();
}

// Roles of the demo login. Empty when it is disabled (404) or the request fails: the normal login does not depend on it.
export async function getDemoRoles() {
  try {
    const response = await apiFetch("/api/auth/demo-accounts");
    if (!response.ok) return [];
    return (await response.json()).map((account) => account.role);
  } catch {
    return [];
  }
}

export async function demoLogin(role) {
  const response = await apiFetch("/api/auth/demo-login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ role }),
  });
  if (!response.ok) throw await responseError(response, "No se pudo entrar con ese rol");
  return response.json();
}

export async function registerCitizen(account) {
  await getCsrfToken();

  const response = await apiFetch("/api/users", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(account),
  });
  if (!response.ok) throw await responseError(response, "No se pudo crear la cuenta");
  return response.json();
}

export async function logout() {
  // Tokens for the microservices must not outlive the session (ADR-17).
  clearServiceTokens();
  await getCsrfToken();
  const response = await apiFetch("/api/auth/logout", { method: "POST" });
  if (!response.ok && response.status !== 204) throw await responseError(response, "No se pudo cerrar sesión");
  clearCsrfToken();
}
