import { Link } from "react-router-dom";
import { ChevronLeft, ChevronRight, MapPin, SearchX, TriangleAlert, Users } from "lucide-react";
import { formatDateTime, relativeTime, reportCountLabel } from "../../lib/incidentMeta.js";
import CategoryBadge from "../ui/CategoryBadge.jsx";
import StateBox from "../ui/StateBox.jsx";
import StatusPill from "../ui/StatusPill.jsx";

const SORTS = [["-createdAt", "Más recientes"], ["createdAt", "Más antiguas"]];

/** Lista de trabajo paginada (ADR-20). */
export default function PanelList({ page, loading, error, onRetry, onPage, sort, onSort, selectedId, onLocate, onReset, isDefault, ownWork }) {
  const incidents = page?.content || [];
  const first = page ? page.number * page.size + 1 : 0;
  return (
    <section className="panel-list" aria-labelledby="panel-list-title" aria-busy={loading}>
      <div className="panel-list-head">
        <h2 id="panel-list-title">Lista de trabajo</h2>
        <select className="select" value={sort} onChange={(event) => onSort(event.target.value)} aria-label="Ordenar la lista">
          {SORTS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select>
      </div>

      {error && (
        <StateBox icon={TriangleAlert} title="No se pudo cargar la lista" error action={<button type="button" className="btn btn-outline btn-sm" onClick={onRetry}>Reintentar</button>}>{error}</StateBox>
      )}
      {!error && !page && <div className="panel-list-skeleton" aria-hidden="true">{[0, 1, 2, 3, 4].map((key) => <span key={key} className="skeleton" />)}</div>}
      {!error && page && incidents.length === 0 && (
        <StateBox icon={SearchX} title={ownWork && isDefault ? "No tienes incidencias asignadas" : "Ninguna incidencia coincide"}
          action={isDefault ? null : <button type="button" className="btn btn-outline btn-sm" onClick={onReset}>Quitar filtros</button>}>
          {ownWork && isDefault ? "Cuando te asignen una, aparecerá aquí. Pulsa «Activas» para ver las del resto del equipo." : "Prueba con otros filtros."}
        </StateBox>
      )}
      {!error && incidents.length > 0 && (
        <ul className="panel-rows">
          {incidents.map((incident) => (
            <li key={incident.id} className={incident.id === selectedId ? "is-selected" : ""}>
              <div className="panel-row-main">
                <Link to={`/incidencias/${incident.id}`}>{incident.title}</Link>
                <div className="panel-row-meta">
                  <StatusPill status={incident.status} />
                  <CategoryBadge category={incident.category} />
                  <time className="meta-item" dateTime={incident.createdAt} title={formatDateTime(incident.createdAt)}>{relativeTime(incident.createdAt)}</time>
                  {incident.reportCount > 1 && <span className="meta-item" title={reportCountLabel(incident.reportCount)}><Users aria-hidden="true" /> {incident.reportCount}<span className="sr-only"> personas han avisado</span></span>}
                </div>
              </div>
              <button type="button" className="btn btn-ghost btn-icon btn-sm" onClick={() => onLocate(incident)} aria-label={`Ver en el mapa: ${incident.title}`} title="Ver en el mapa"><MapPin size={17} aria-hidden="true" /></button>
            </li>
          ))}
        </ul>
      )}

      {!error && incidents.length > 0 && (
        <nav className="panel-pages" aria-label="Páginas de la lista">
          <span className="tabular" aria-live="polite">{first.toLocaleString("es-ES")}–{(first + incidents.length - 1).toLocaleString("es-ES")} de {page.totalElements.toLocaleString("es-ES")}</span>
          <button type="button" className="btn btn-outline btn-icon btn-sm" onClick={() => onPage(page.number - 1)} disabled={page.number === 0} aria-label="Página anterior"><ChevronLeft size={17} aria-hidden="true" /></button>
          <button type="button" className="btn btn-outline btn-icon btn-sm" onClick={() => onPage(page.number + 1)} disabled={page.last} aria-label="Página siguiente"><ChevronRight size={17} aria-hidden="true" /></button>
        </nav>
      )}
    </section>
  );
}
