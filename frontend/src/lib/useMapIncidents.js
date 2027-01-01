import { useCallback, useEffect, useState } from "react";
import { getMapIncidents } from "../services/IncidentService.js";

// Agrupa los movimientos seguidos del mapa en una sola petición
const MOVE_DELAY_MS = 150;
const EMPTY = { items: [], totalInBounds: 0, truncated: false };

const clamp = (value, limit) => Math.min(Math.max(value, -limit), limit).toFixed(6);

function visibleArea(map) {
  const bounds = map.getBounds();
  return {
    minLatitude: clamp(bounds.getSouth(), 90),
    maxLatitude: clamp(bounds.getNorth(), 90),
    minLongitude: clamp(bounds.getWest(), 180),
    maxLongitude: clamp(bounds.getEast(), 180),
  };
}

/**
 * Incidencias del área visible del mapa (ADR-24). Vuelve a pedirlas al mover el mapa o al cambiar los
 * filtros, cancela la petición anterior y conserva los datos mostrados mientras llegan los nuevos.
 */
export default function useMapIncidents(map, filters) {
  const [area, setArea] = useState("");
  const [data, setData] = useState(EMPTY);
  const [loaded, setLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [version, setVersion] = useState(0);
  const filterKey = JSON.stringify(filters);

  useEffect(() => {
    if (!map) return undefined;
    const update = () => {
      const size = map.getSize();
      // Con el mapa oculto (vista de lista en el móvil) no hay área visible: se mantiene la última
      if (size.x > 0 && size.y > 0) setArea(JSON.stringify(visibleArea(map)));
    };
    update();
    map.on("moveend resize", update);
    return () => { map.off("moveend resize", update); };
  }, [map]);

  useEffect(() => {
    if (!area) return undefined;
    const controller = new AbortController();
    setLoading(true);
    const timer = window.setTimeout(() => {
      getMapIncidents(JSON.parse(area), JSON.parse(filterKey), controller.signal)
        .then((response) => { setData(response); setLoaded(true); setError(""); })
        .catch((loadError) => { if (loadError.name !== "AbortError") setError(loadError.message); })
        .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    }, MOVE_DELAY_MS);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [area, filterKey, version]);

  const reload = useCallback(() => setVersion((current) => current + 1), []);

  return {
    incidents: data.items, totalInBounds: data.totalInBounds, truncated: data.truncated, loaded, loading, error, reload,
  };
}
