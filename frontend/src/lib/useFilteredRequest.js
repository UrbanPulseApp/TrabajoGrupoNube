import { useEffect, useState } from "react";

/**
 * Petición que depende de unos filtros. Al cambiar cancela la anterior y conserva los datos mostrados
 * mientras llegan los nuevos. `request(filters, signal)` debe ser una función estable; `version` la repite.
 */
export default function useFilteredRequest(request, filters, version = 0) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const filterKey = JSON.stringify(filters);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    request(JSON.parse(filterKey), controller.signal)
      .then((response) => { setData(response); setError(""); })
      .catch((requestError) => { if (requestError.name !== "AbortError") setError(requestError.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [request, filterKey, version]);

  return { data, loading, error };
}
