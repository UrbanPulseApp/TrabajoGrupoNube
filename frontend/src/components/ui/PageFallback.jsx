/** Hueco de una ventana mientras se descarga su código. */
export default function PageFallback() {
  return <div className="page" aria-busy="true"><span className="skeleton" style={{ display: "block", height: 240, borderRadius: 16 }} /></div>;
}
