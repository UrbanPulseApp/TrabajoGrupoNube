import { useEffect, useState } from "react";

/** Valor que solo cambia cuando deja de hacerlo durante `delay` ms (búsquedas mientras se escribe). */
export default function useDebounced(value, delay = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay);
    return () => window.clearTimeout(timer);
  }, [value, delay]);
  return debounced;
}
