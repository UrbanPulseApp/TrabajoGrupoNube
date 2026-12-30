import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { useMapEvents } from "react-leaflet";
import { RefreshCw, ShieldAlert, TriangleAlert } from "lucide-react";
import { useAuth } from "../context/AuthContext.jsx";
import useDocumentTitle from "../lib/useDocumentTitle.js";
import useFilteredRequest from "../lib/useFilteredRequest.js";
import useMapIncidents from "../lib/useMapIncidents.js";
import usePanelFilters from "../lib/usePanelFilters.js";
import useSelectedIncident from "../lib/useSelectedIncident.js";
import { getDashboardSummary } from "../services/DashboardService.js";
import { getIncidents } from "../services/IncidentService.js";
import PanelFilters from "../components/dashboard/PanelFilters.jsx";
import { IndicatorsBand, IndicatorsBreakdown, IndicatorsUnavailable } from "../components/dashboard/PanelIndicators.jsx";
import PanelList from "../components/dashboard/PanelList.jsx";
import IncidentPreview from "../components/incidents/IncidentPreview.jsx";
import IncidentMarkersLayer from "../components/map/IncidentMarkersLayer.jsx";
import MapSurface from "../components/map/MapSurface.jsx";
import StateBox from "../components/ui/StateBox.jsx";
import "./DashboardPage.css";

const PAGE_SIZE = 10;
const DEFAULT_SORT = "-createdAt";
const NO_FILTERS = {};

function DeselectOnMapClick({ onDeselect }) {
  useMapEvents({ click: onDeselect });
  return null;
}

/** Indicadores, mapa y lista con los mismos filtros. Cada zona falla por separado (ADR-23). */
function Dashboard({ isTechnician }) {
  const { params, setParams, filters, apiFilters, change, reset, invalidRange, isDefault } = usePanelFilters(isTechnician);
  const [version, setVersion] = useState(0);
  const [map, setMap] = useState(null);
  const mapRef = useRef(null);

  // Con un rango de fechas imposible se mantiene la última consulta válida
  const validFilters = useRef(apiFilters);
  if (!invalidRange) validFilters.current = apiFilters;
  const applied = validFilters.current;

  const pageNumber = Math.max(Number.parseInt(params.get("page"), 10) || 1, 1) - 1;
  const sort = params.get("sort") === "createdAt" ? "createdAt" : DEFAULT_SORT;
  const listFilters = useMemo(() => ({ ...applied, page: pageNumber, size: PAGE_SIZE, sort }), [applied, pageNumber, sort]);

  const summary = useFilteredRequest(getDashboardSummary, applied, version);
  const list = useFilteredRequest(getIncidents, listFilters, version);
  const area = useMapIncidents(map, applied);
  // Sin filtros, para ofrecer todos los distritos y no solo los de las incidencias filtradas
  const everything = useFilteredRequest(getDashboardSummary, NO_FILTERS);
  const districts = useMemo(() => (everything.data?.byDistrict || []).map(({ name }) => name).filter(Boolean), [everything.data]);

  const selectedId = params.get("i");
  const selected = useSelectedIncident(selectedId, area.incidents);

  // Al volver de una incidencia o abrir un enlace, el mapa se sitúa en la que estaba seleccionada
  const placed = useRef(!selectedId);
  useEffect(() => {
    if (!map || placed.current || !selected) return;
    placed.current = true;
    map.setView([selected.latitude, selected.longitude], 16, { animate: false });
  }, [map, selected]);

  const setParam = useCallback((name, value) => {
    setParams((current) => {
      const next = new URLSearchParams(current);
      if (value) next.set(name, value); else next.delete(name);
      if (name === "sort") next.delete("page");
      return next;
    }, { replace: true });
  }, [setParams]);
  const select = useCallback((id) => setParam("i", id), [setParam]);
  const goToPage = useCallback((number) => setParam("page", number > 0 ? String(number + 1) : ""), [setParam]);

  // La página pedida ya no existe (por ejemplo, un enlace antiguo): se vuelve a la primera
  useEffect(() => {
    if (list.data && list.data.number > 0 && list.data.content.length === 0) goToPage(0);
  }, [list.data, goToPage]);

  const refresh = () => { setVersion((current) => current + 1); area.reload(); };
  const refreshing = summary.loading || list.loading || area.loading;

  function locate(incident) {
    const { latitude, longitude } = incident.location;
    const smooth = window.matchMedia("(prefers-reduced-motion: no-preference)").matches;
    select(incident.id);
    mapRef.current?.scrollIntoView({ block: "nearest", behavior: smooth ? "smooth" : "auto" });
    map?.setView([latitude, longitude], Math.max(map.getZoom(), 16), { animate: smooth });
  }

  const showIndicators = summary.data && !summary.error;

  return (
    <div className="page dashboard">
      <div className="page-head">
        <div>
          <h1>Panel</h1>
          <p>{isTechnician ? "Tus incidencias asignadas y el estado del trabajo en la ciudad." : "Las incidencias de la ciudad y su avance."}</p>
        </div>
        <button type="button" className="btn btn-outline" onClick={refresh} disabled={refreshing}><RefreshCw size={16} className={refreshing ? "spin" : ""} aria-hidden="true" /> Actualizar</button>
      </div>

      <PanelFilters filters={filters} onChange={change} onReset={reset} isDefault={isDefault} isTechnician={isTechnician} districts={districts} invalidRange={invalidRange} />

      <div className="panel-indicators" aria-busy={summary.loading}>
        {summary.error && <IndicatorsUnavailable message={summary.error} onRetry={() => setVersion((current) => current + 1)} />}
        {!summary.error && !summary.data && <span className="skeleton panel-band-skeleton" />}
        {showIndicators && <IndicatorsBand data={summary.data} filters={filters} />}
      </div>

      <div className="panel-work">
        <section className="panel-map map-stage" ref={mapRef} aria-label="Mapa de incidencias">
          <MapSurface mapRef={setMap}>
            <DeselectOnMapClick onDeselect={() => select("")} />
            <IncidentMarkersLayer incidents={area.incidents} selectedId={selectedId} onSelect={select} />
          </MapSurface>
          {area.error && !area.loading && (
            <div className="panel-map-note is-error" role="alert">
              <TriangleAlert size={16} aria-hidden="true" /> No se pudo cargar el mapa. <button type="button" className="link-button" onClick={area.reload}>Reintentar</button>
            </div>
          )}
          {!area.error && area.loaded && (area.truncated || area.totalInBounds === 0) && (
            <div className="panel-map-note" role="status">
              {area.truncated
                ? `Se muestran las ${area.incidents.length.toLocaleString("es-ES")} más recientes de ${area.totalInBounds.toLocaleString("es-ES")}. Acércate o filtra para verlas todas.`
                : "No hay incidencias en esta zona con estos filtros."}
            </div>
          )}
          {selected && <IncidentPreview incident={selected} onClose={() => select("")} />}
        </section>
        <PanelList
          page={list.data} loading={list.loading} error={list.error} onRetry={() => setVersion((current) => current + 1)}
          onPage={goToPage} sort={sort} onSort={(value) => setParam("sort", value === DEFAULT_SORT ? "" : value)}
          selectedId={selectedId} onLocate={locate} onReset={reset} isDefault={isDefault} ownWork={isTechnician}
        />
      </div>

      {showIndicators && <IndicatorsBreakdown data={summary.data} />}
    </div>
  );
}

export default function DashboardPage() {
  useDocumentTitle("Panel");
  const { user, loading, isStaff } = useAuth();
  if (loading) return <div className="page"><span className="skeleton" style={{ display: "block", height: 300, borderRadius: 16 }} /></div>;
  if (!isStaff) {
    return (
      <div className="page page-narrow"><div className="panel">
        <StateBox icon={ShieldAlert} title="Sección para el equipo municipal" action={<Link className="btn btn-outline" to="/">Volver al mapa</Link>}>
          El panel está disponible para operadores, técnicos y administradores.
        </StateBox>
      </div></div>
    );
  }
  return <Dashboard key={user.id} isTechnician={user.role === "TECHNICIAN"} />;
}
