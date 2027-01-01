import { apiFetch, responseError } from "./ApiClient.js";

const API_URL = (import.meta.env.VITE_API_URL || "/api/incidents").replace(/\/$/, "");

async function postJson(url, body, fallback) {
  const response = await apiFetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw await responseError(response, fallback);
  return response.json();
}

// Common page (ADR-20), oldest first. Only for municipal staff; it never says who reported.
export async function getIncidentReports(incidentId, { page = 0, size = 100, signal } = {}) {
  const params = new URLSearchParams({ page, size });
  const response = await apiFetch(`${API_URL}/${incidentId}/reports?${params.toString()}`, { signal });
  if (!response.ok) throw await responseError(response, "No se pudieron cargar los avisos de la incidencia");
  return response.json();
}

// Possible duplicates, closest first (ADR-26). Only OPERATOR and ADMIN, like the operations below.
export async function getGroupingSuggestions(incidentId, signal) {
  const response = await apiFetch(`${API_URL}/${incidentId}/grouping-suggestions`, { signal });
  if (!response.ok) throw await responseError(response, "No se pudieron cargar las posibles duplicadas");
  return response.json();
}

export async function dismissGroupingSuggestion(incidentId, candidateId) {
  const response = await apiFetch(`${API_URL}/${incidentId}/grouping-suggestions/${candidateId}/dismiss`, { method: "POST" });
  if (!response.ok) throw await responseError(response, "No se pudo descartar la sugerencia");
}

// The target keeps the reports of the sources (ADR-27). Returns the target.
export function mergeIncidents(targetId, sourceIncidentIds, reason) {
  return postJson(`${API_URL}/${targetId}/merge`, { sourceIncidentIds, reason }, "No se pudieron fusionar las incidencias");
}

// Moves reports to targetIncidentId or, without it, to a new incident with that title. Returns the
// incident that receives them.
export function splitIncident(incidentId, { reportIds, targetIncidentId, title, reason }) {
  return postJson(`${API_URL}/${incidentId}/split`, { reportIds, targetIncidentId, title, reason }, "No se pudieron separar los avisos");
}
