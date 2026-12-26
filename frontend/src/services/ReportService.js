import { apiFetch, responseError } from "./ApiClient.js";

// 409 when the chosen incident no longer admits the report (closed, another category or too far).
export const REPORT_TARGET_NOT_ELIGIBLE = "REPORT_TARGET_NOT_ELIGIBLE";

// With targetIncidentId the report joins that incident; without it, it creates a new one (ADR-25).
export async function createReport(report) {
  const response = await apiFetch("/api/reports", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(report),
  });
  if (!response.ok) {
    throw await responseError(response, "No se pudo enviar el aviso");
  }
  return response.json();
}
