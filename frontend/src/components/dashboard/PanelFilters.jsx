import { useEffect, useState } from "react";
import { Search, SlidersHorizontal, X } from "lucide-react";
import { CATEGORIES, OPEN_STATUSES, STATUSES } from "../../lib/incidentMeta.js";
import useDebounced from "../../lib/useDebounced.js";
import { CategoryIcon, StatusIcon } from "../ui/icons.jsx";

const NO_DISTRICT = "NONE";
const toggle = (values, value) => (values.includes(value) ? values.filter((item) => item !== value) : [...values, value]);
const sameSet = (one, other) => one.length === other.length && one.every((value) => other.includes(value));

/** Filtros comunes del panel: se aplican a la vez a los indicadores, el mapa y la lista. */
export default function PanelFilters({ filters, onChange, onReset, isDefault, isTechnician, districts, invalidRange }) {
  const [open, setOpen] = useState(false);
  const [text, setText] = useState(filters.q);
  const search = useDebounced(text.trim());

  useEffect(() => { if (search !== filters.q) onChange({ q: search }); }, [search]); // eslint-disable-line react-hooks/exhaustive-deps
  // La URL también cambia desde fuera (quitar filtros, botón atrás)
  useEffect(() => { setText((current) => (current.trim() === filters.q ? current : filters.q)); }, [filters.q]);

  const isStatus = (statuses) => sameSet(filters.status, statuses);
  const views = [
    ...(isTechnician ? [["Asignadas a mí", filters.assignedToMe && isStatus(OPEN_STATUSES), { status: OPEN_STATUSES, assignedToMe: true }]] : []),
    ["Activas", !filters.assignedToMe && isStatus(OPEN_STATUSES), { status: OPEN_STATUSES, assignedToMe: false }],
    ...(isTechnician ? [] : [["Pendientes de validar", !filters.assignedToMe && isStatus(["REPORTED"]), { status: ["REPORTED"], assignedToMe: false }]]),
    ["Todas", !filters.assignedToMe && isStatus([]), { status: [], assignedToMe: false }],
  ];
  const activeCount = [filters.category.length, filters.district, filters.from || filters.to, filters.severalReports,
    !views.some(([, active]) => active)].filter(Boolean).length;
  const knownDistricts = [...new Set([...districts, ...(filters.district && filters.district !== NO_DISTRICT ? [filters.district] : [])])]
    .sort((one, other) => one.localeCompare(other, "es"));

  return (
    <section className="panel-filters" aria-label="Filtros del panel">
      <div className="panel-filters-row">
        <div className="segmented" role="group" aria-label="Vistas">
          {views.map(([label, active, changes]) => (
            <button key={label} type="button" aria-pressed={active} onClick={() => onChange(changes)}>{label}</button>
          ))}
        </div>
        <div className="input-icon panel-search">
          <Search size={17} aria-hidden="true" />
          <input className="input" type="search" value={text} onChange={(event) => setText(event.target.value)} placeholder="Buscar por título o descripción" aria-label="Buscar incidencias" />
          {text && <button type="button" className="btn btn-ghost btn-icon btn-sm input-clear" onClick={() => setText("")} aria-label="Borrar búsqueda"><X size={16} aria-hidden="true" /></button>}
        </div>
        <button type="button" className={`btn btn-outline panel-filters-toggle ${activeCount ? "is-active" : ""}`} aria-expanded={open} aria-controls="panel-more-filters" onClick={() => setOpen((current) => !current)}>
          <SlidersHorizontal size={16} aria-hidden="true" /> Más filtros
          {activeCount > 0 && <span className="panel-filters-count" aria-label={`${activeCount} activos`}>{activeCount}</span>}
        </button>
        <button type="button" className="link-button" onClick={onReset} disabled={isDefault}>Quitar filtros</button>
      </div>

      <div id="panel-more-filters" className="panel-filters-grid" hidden={!open}>
        <fieldset>
          <legend>Estado</legend>
          <div className="panel-chips">
            {STATUSES.map(([value, label]) => (
              <button key={value} type="button" className="chip" aria-pressed={filters.status.includes(value)} onClick={() => onChange({ status: toggle(filters.status, value) })}>
                <StatusIcon status={value} />{label}
              </button>
            ))}
          </div>
        </fieldset>
        <fieldset>
          <legend>Categoría</legend>
          <div className="panel-chips">
            {CATEGORIES.map(([value, label]) => (
              <button key={value} type="button" className="chip" aria-pressed={filters.category.includes(value)} onClick={() => onChange({ category: toggle(filters.category, value) })}>
                <CategoryIcon category={value} />{label}
              </button>
            ))}
          </div>
        </fieldset>
        <div className="panel-fields">
          <div className="field">
            <label htmlFor="panel-district">Distrito</label>
            <select id="panel-district" className="select" value={filters.district} onChange={(event) => onChange({ district: event.target.value })}>
              <option value="">Todos</option>
              {knownDistricts.map((name) => <option key={name} value={name}>{name}</option>)}
              <option value={NO_DISTRICT}>Sin distrito</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="panel-from">Desde</label>
            <input id="panel-from" className="input" type="date" value={filters.from} max={filters.to || undefined} onChange={(event) => onChange({ from: event.target.value })} />
          </div>
          <div className="field">
            <label htmlFor="panel-to">Hasta</label>
            <input id="panel-to" className="input" type="date" value={filters.to} min={filters.from || undefined} onChange={(event) => onChange({ to: event.target.value })}
              aria-invalid={invalidRange} aria-describedby={invalidRange ? "panel-range-error" : undefined} />
          </div>
          <div className="panel-checks">
            <label><input type="checkbox" checked={filters.assignedToMe} onChange={(event) => onChange({ assignedToMe: event.target.checked })} /> Asignadas a mí</label>
            <label><input type="checkbox" checked={filters.severalReports} onChange={(event) => onChange({ severalReports: event.target.checked })} /> Avisadas por varias personas</label>
          </div>
        </div>
      </div>
      {invalidRange && <p id="panel-range-error" className="panel-range-error" role="alert">La fecha «Desde» es posterior a «Hasta». Corrígela para ver resultados.</p>}
    </section>
  );
}
