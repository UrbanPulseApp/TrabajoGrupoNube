import { apiFetch, responseError } from "./ApiClient.js";

const API_URL = (import.meta.env.VITE_API_URL || "/api/incidents").replace(/\/$/, "");

export function getIncidentAttachmentUrl(incidentId, attachmentId) {
    return `${API_URL}/${incidentId}/attachments/${attachmentId}`;
}

export async function createIncident(incident) {
    const response = await apiFetch(API_URL, {
        method: "POST",
        headers: {
            "Content-Type": "application/json"
        },
        body: JSON.stringify(incident)
    });

    if (!response.ok) {
        throw await responseError(response, "Error al crear la incidencia");
    }

    return response.json();
}

export async function getIncident(id, signal) {
    const response = await apiFetch(`${API_URL}/${id}`, { signal });
    if (response.status === 404) {
        const notFound = new Error("No existe ninguna incidencia con ese enlace.");
        notFound.status = 404;
        throw notFound;
    }
    if (!response.ok) {
        throw await responseError(response, "No se ha podido obtener la incidencia");
    }
    return response.json();
}

// Todas las incidencias con coordenadas (el backend limita a 5.000, las más recientes primero).
export async function getMapIncidents(signal) {
    const params = new URLSearchParams({
        minLatitude: "-90", maxLatitude: "90", minLongitude: "-180", maxLongitude: "180", limit: "5000",
    });
    const response = await apiFetch(`${API_URL}/map?${params.toString()}`, { signal });
    if (!response.ok) {
        throw await responseError(response, "No se pudieron cargar las incidencias del mapa");
    }
    return response.json();
}

export async function getIncidents(filters = {}, signal) {
    const params = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => {
        if (value !== undefined && value !== null && value !== "") params.set(key, value);
    });
    const response = await apiFetch(`${API_URL}?${params.toString()}`, { signal });
    if (!response.ok) {
        throw await responseError(response, "No se pudo cargar el listado de incidencias");
    }

    return response.json();
}

export async function getIncidentStatusChanges(id) {
    const response = await apiFetch(`${API_URL}/${id}/status-changes`);
    if (!response.ok) {
        throw await responseError(response, "No se pudo cargar el historial");
    }
    return response.json();
}

export async function getIncidentContext(id) {
    const response = await apiFetch(`${API_URL}/${id}/context`);
    if (!response.ok) {
        throw await responseError(response, "No se pudo cargar el contexto urbano");
    }
    return response.json();
}

export async function findDuplicateIncidents(latitude, longitude, category, radiusMeters = 50) {
    const params = new URLSearchParams({ latitude, longitude, radiusMeters });
    if (category) params.set("category", category);
    const response = await apiFetch(`${API_URL}/duplicates?${params.toString()}`);
    if (!response.ok) {
        throw await responseError(response, "No se pudieron comprobar incidencias duplicadas");
    }
    return response.json();
}

export async function getAnalyticsSummary() {
    const response = await apiFetch("/api/analytics/summary");
    if (!response.ok) {
        throw await responseError(response, "No se pudieron cargar los indicadores analíticos");
    }
    return response.json();
}

export async function getOpenDataIncidents(signal) {
    const response = await apiFetch("/api/opendata/incidents", { signal });
    if (!response.ok) {
        throw await responseError(response, "No se pudo cargar el conjunto de Open Data Málaga");
    }
    return response.json();
}

export async function uploadIncidentAttachment(incidentId, file) {
    if (file.type.startsWith("image/") || /\.(jpe?g|png|webp)$/i.test(file.name)) {
        const signatureResponse = await apiFetch(`${API_URL}/${incidentId}/attachments/signature`, {
            method: "POST",
        });
        if (!signatureResponse.ok) {
            throw await responseError(signatureResponse, "No se pudo preparar la subida de la imagen");
        }
        const signature = await signatureResponse.json();
        const formData = new FormData();
        formData.append("file", file);
        formData.append("api_key", signature.apiKey);
        formData.append("timestamp", String(signature.timestamp));
        formData.append("public_id", signature.publicId);
        formData.append("signature", signature.signature);

        const uploadResponse = await fetch(
            `https://api.cloudinary.com/v1_1/${encodeURIComponent(signature.cloudName)}/image/upload`,
            { method: "POST", body: formData },
        );
        if (!uploadResponse.ok) {
            const cloudinaryError = await uploadResponse.json().catch(() => null);
            throw new Error(cloudinaryError?.error?.message || `Cloudinary no pudo guardar ${file.name}`);
        }
        const uploaded = await uploadResponse.json();
        const confirmationResponse = await apiFetch(`${API_URL}/${incidentId}/attachments/confirm`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                filename: file.name,
                publicId: uploaded.public_id,
                version: uploaded.version,
                signature: uploaded.signature,
            }),
        });
        if (!confirmationResponse.ok) {
            throw await responseError(confirmationResponse, "No se pudo asociar la imagen con la incidencia");
        }
        return confirmationResponse.json();
    }

    const formData = new FormData();
    formData.append("file", file);
    const response = await apiFetch(`${API_URL}/${incidentId}/attachments`, {
        method: "POST",
        body: formData,
    });
    if (!response.ok) {
        throw await responseError(response, `No se pudo subir ${file.name}`);
    }
    return response.json();
}

export async function getIncidentAttachments(incidentId) {
    const response = await apiFetch(`${API_URL}/${incidentId}/attachments`);
    if (!response.ok) {
        throw await responseError(response, "No se pudieron cargar las evidencias");
    }
    return response.json();
}

export async function patchIncidentStatus(incidentId, status, reason) {
    const response = await apiFetch(`${API_URL}/${incidentId}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ status, reason }),
    });
    if (!response.ok) throw await responseError(response, "No se pudo cambiar el estado");
    return response.json();
}

export async function getIncidentAssignments(incidentId) {
    const response = await apiFetch(`${API_URL}/${incidentId}/assignments`);
    if (!response.ok) throw await responseError(response, "No se pudieron cargar las asignaciones");
    return response.json();
}

export async function createIncidentAssignment(incidentId, assignment) {
    const response = await apiFetch(`${API_URL}/${incidentId}/assignments`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(assignment),
    });
    if (!response.ok) throw await responseError(response, "No se pudo crear la asignación");
    return response.json();
}

export async function updateIncidentAssignment(incidentId, assignmentId, status, notes) {
    const response = await apiFetch(`${API_URL}/${incidentId}/assignments/${assignmentId}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ status, notes }),
    });
    if (!response.ok) throw await responseError(response, "No se pudo actualizar la asignación");
    return response.json();
}
