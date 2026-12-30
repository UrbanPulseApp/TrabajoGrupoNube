import { useCallback, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import { OPEN_STATUSES, STATUS_LABEL } from "./incidentMeta.js";

const ALL_STATUSES = "ALL";
const DAY = /^\d{4}-\d{2}-\d{2}$/;

const split = (value) => (value ? value.split(",").filter(Boolean) : []);
const sameValues = (one, other) => one.length === other.length && one.every((value) => other.includes(value));

/**
 * Filtros del panel, guardados en la URL: se conservan al volver de una incidencia y se pueden
 * compartir. Lo que no está en la URL toma el valor por defecto del rol (ADR-23): incidencias activas
 * y, para el técnico, solo las que tiene asignadas.
 */
export default function usePanelFilters(isTechnician) {
  const [params, setParams] = useSearchParams();

  const filters = useMemo(() => {
    const status = params.get("status");
    const day = (name) => (DAY.test(params.get(name) || "") ? params.get(name) : "");
    return {
      status: status === ALL_STATUSES ? [] : status ? split(status).filter((value) => STATUS_LABEL[value]) : OPEN_STATUSES,
      category: split(params.get("category")),
      district: params.get("district") || "",
      q: params.get("q") || "",
      from: day("from"),
      to: day("to"),
      assignedToMe: params.has("assignedToMe") ? params.get("assignedToMe") === "true" : isTechnician,
      severalReports: params.get("severalReports") === "true",
    };
  }, [params, isTechnician]);

  /** Cambia algunos filtros. Vuelve a la primera página y cierra la ficha del mapa. */
  const change = useCallback((changes) => {
    setParams((current) => {
      const next = new URLSearchParams(current);
      next.delete("page");
      next.delete("i");
      Object.entries(changes).forEach(([name, value]) => {
        let text = Array.isArray(value) ? value.join(",") : String(value);
        if (name === "status") text = sameValues(value, OPEN_STATUSES) ? "" : text || ALL_STATUSES;
        if (name === "assignedToMe" && value === isTechnician) text = "";
        if (name === "severalReports" && !value) text = "";
        if (text) next.set(name, text); else next.delete(name);
      });
      return next;
    }, { replace: true });
  }, [setParams, isTechnician]);

  const reset = useCallback(() => setParams({}, { replace: true }), [setParams]);

  // Filtros comunes tal y como los espera la API
  const apiFilters = useMemo(() => ({
    status: filters.status,
    category: filters.category,
    district: filters.district,
    q: filters.q,
    from: filters.from && `${filters.from}T00:00:00`,
    to: filters.to && `${filters.to}T23:59:59.999`,
    assignedToMe: filters.assignedToMe,
    minReports: filters.severalReports ? 2 : "",
  }), [filters]);

  const invalidRange = !!filters.from && !!filters.to && filters.from > filters.to;
  const isDefault = !["status", "category", "district", "q", "from", "to", "assignedToMe", "severalReports"].some((name) => params.has(name));

  return { params, setParams, filters, apiFilters, change, reset, invalidRange, isDefault };
}
