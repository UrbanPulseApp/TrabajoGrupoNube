import { apiFetch, responseError } from "./ApiClient.js";
import { filterParams } from "./IncidentService.js";

// Indicators of the panel with the same filters as the list and the map (ADR-23). Only for OPERATOR,
// TECHNICIAN and ADMIN.
export async function getDashboardSummary(filters = {}, signal) {
    const response = await apiFetch(`/api/dashboard/summary?${filterParams(filters).toString()}`, { signal });
    if (!response.ok) {
        throw await responseError(response, "No se pudieron cargar los indicadores");
    }
    return response.json();
}
