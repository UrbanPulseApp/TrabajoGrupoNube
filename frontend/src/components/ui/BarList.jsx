import "./BarList.css";

/** Reparto de un total: `entries` es una lista de pares [nombre, recuento]. */
export default function BarList({ entries, total, label = (name) => name }) {
  const max = Math.max(...entries.map(([, count]) => count), 1);
  return (
    <ul className="bar-list">
      {entries.map(([name, count]) => (
        <li key={name}>
          <span className="bar-name" title={label(name)}>{label(name)}</span>
          <span className="bar-track"><span className="bar-fill" style={{ width: `${(count / max) * 100}%` }} /></span>
          <b className="tabular">{count.toLocaleString("es-ES")}</b>
          <small className="tabular">{total > 0 ? Math.round((count / total) * 100) : 0}%</small>
        </li>
      ))}
    </ul>
  );
}
