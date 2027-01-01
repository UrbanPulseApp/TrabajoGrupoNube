import { useEffect, useState } from "react";
import { getIncident } from "../services/IncidentService.js";

/**
 * Incidencia seleccionada en el mapa. El mapa solo trae lo necesario para pintar (ADR-24): la
 * descripción se pide aquí, y así la ficha sigue abierta aunque su marcador salga del área visible.
 */
export default function useSelectedIncident(id, incidents) {
  const [detail, setDetail] = useState(null);

  useEffect(() => {
    if (!id) return undefined;
    const controller = new AbortController();
    getIncident(id, controller.signal)
      .then((incident) => setDetail({ ...incident, ...incident.location }))
      .catch((error) => { if (error.name !== "AbortError") setDetail({ id, unavailable: true }); });
    return () => controller.abort();
  }, [id]);

  if (!id) return null;
  if (detail?.id === id && !detail.unavailable) return detail;
  const marker = incidents.find((incident) => incident.id === id);
  if (!marker) return null;
  return detail?.id === id ? { ...marker, description: "" } : marker;
}
