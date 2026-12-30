import { Link } from "react-router-dom";
import { ChartNoAxesColumn } from "lucide-react";
import { OPEN_STATUSES, STATUSES, STATUS_LABEL, categoryLabel, formatDate } from "../../lib/incidentMeta.js";
import BarList from "../ui/BarList.jsx";
import StatusPill from "../ui/StatusPill.jsx";
import { StatusIcon } from "../ui/icons.jsx";

const number = (value) => value.toLocaleString("es-ES");

/** Horas en la unidad que mejor se lee: «45 min», «5,5 h» o «3,2 días». */
function duration(hours) {
  if (hours === null || hours === undefined) return "Sin datos";
  if (hours < 1) return `${Math.round(hours * 60)} min`;
  const [value, unit] = hours < 48 ? [hours, "h"] : [hours / 24, "días"];
  return `${value.toLocaleString("es-ES", { maximumFractionDigits: 1 })} ${unit}`;
}

function period({ from, to }) {
  if (from && to) return `Del ${formatDate(from)} al ${formatDate(to)}`;
  if (from) return `Desde el ${formatDate(from)}`;
  if (to) return `Hasta el ${formatDate(to)}`;
  return "Desde el principio";
}

export function IndicatorsUnavailable({ message, onRetry }) {
  return (
    <div className="panel-unavailable" role="status">
      <ChartNoAxesColumn size={20} aria-hidden="true" />
      <p><strong>Indicadores no disponibles</strong> {message} El mapa y la lista siguen funcionando.</p>
      <button type="button" className="btn btn-outline btn-sm" onClick={onRetry}>Reintentar</button>
    </div>
  );
}

/** Cifras de las incidencias filtradas: cómo están ahora y qué ha pasado en el periodo. */
export function IndicatorsBand({ data, filters }) {
  const shown = filters.status.length ? filters.status : STATUSES.map(([value]) => value);
  const statuses = STATUSES.map(([value]) => value).filter((value) => shown.includes(value));
  const max = Math.max(...statuses.map((status) => data.byStatus[status]), 1);
  const onlyActive = filters.status.length > 0 && filters.status.every((status) => OPEN_STATUSES.includes(status));
  const activity = [
    ["Nuevas", number(data.created)],
    ["Resueltas", number(data.resolved)],
    ["Validación media", duration(data.averageHoursToValidation)],
    ["Resolución media", duration(data.averageHoursToResolution)],
  ];
  return (
    <div className="panel-band">
      <section className="panel-now" aria-labelledby="panel-now-title">
        <h2 id="panel-now-title"><strong className="tabular">{number(data.total)}</strong> {data.total === 1 ? "incidencia" : "incidencias"}{onlyActive ? (data.total === 1 ? " activa" : " activas") : ""}</h2>
        <ul className="panel-statuses">
          {statuses.map((status) => (
            <li key={status} className={`status-${status.toLowerCase()}`}>
              <span className="panel-status-name"><StatusIcon status={status} size={15} /> {STATUS_LABEL[status]}</span>
              <strong className="tabular">{number(data.byStatus[status])}</strong>
              <span className="panel-meter" aria-hidden="true"><span style={{ width: `${(data.byStatus[status] / max) * 100}%` }} /></span>
            </li>
          ))}
        </ul>
      </section>
      <section className="panel-activity" aria-labelledby="panel-activity-title">
        <h2 id="panel-activity-title">Actividad <small>{period(filters)}, en cualquier estado</small></h2>
        <dl>{activity.map(([label, value]) => <div key={label}><dt>{label}</dt><dd className="tabular">{value}</dd></div>)}</dl>
      </section>
      {data.myAssignments && (
        <section className="panel-activity" aria-labelledby="panel-mine-title">
          <h2 id="panel-mine-title">Mis asignaciones</h2>
          <dl>
            {[["En marcha", "ACTIVE"], ["Completadas", "COMPLETED"], ["Canceladas", "CANCELLED"]].map(([label, status]) => (
              <div key={status}><dt>{label}</dt><dd className="tabular">{number(data.myAssignments[status])}</dd></div>
            ))}
          </dl>
        </section>
      )}
    </div>
  );
}

export function IndicatorsBreakdown({ data }) {
  if (data.total === 0) return null;
  const entries = (groups) => groups.map(({ name, count }) => [name, count]);
  return (
    <div className="panel-breakdown">
      <section className="panel">
        <h2 className="panel-title">Por categoría</h2>
        <BarList entries={entries(data.byCategory)} total={data.total} label={categoryLabel} />
      </section>
      <section className="panel">
        <h2 className="panel-title">Por distrito</h2>
        <BarList entries={entries(data.byDistrict)} total={data.total} label={(name) => name || "Sin distrito"} />
      </section>
      <section className="panel">
        <h2 className="panel-title">Con más avisos</h2>
        {data.mostReported.length === 0 ? <p className="field-hint">Ninguna de estas incidencias la ha avisado más de una persona.</p> : (
          <ol className="panel-reported">
            {data.mostReported.map((incident) => (
              <li key={incident.id}>
                <b className="tabular" aria-label={`${incident.reportCount} personas`}>{incident.reportCount}</b>
                <Link to={`/incidencias/${incident.id}`}>{incident.title}</Link>
                <StatusPill status={incident.status} />
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  );
}
