import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  dismissGroupingSuggestion, getGroupingSuggestions, getIncidentReports, mergeIncidents, splitIncident,
} from "../../services/GroupingService.js";
import { useToast } from "../../context/ToastContext.jsx";
import {
  FINAL_STATUSES, MERGEABLE_STATUSES, OPEN_STATUSES, categoryLabel, formatDateTime, reportCountLabel,
} from "../../lib/incidentMeta.js";
import StatusPill from "../ui/StatusPill.jsx";

const LINK_LABEL = {
  ORIGINAL: "Aviso original",
  CITIZEN_CONFIRMED: "Se sumó a la incidencia",
  MERGED: "Llegó al fusionar",
  SPLIT: "Separado de otra incidencia",
};
const NEW_INCIDENT = "";

const optionLabel = (item) => `${item.title} (${categoryLabel(item.category)}, a ${Math.round(item.distanceMeters)} m)`;

/** Which of the two incidents can stay, given that only the ones without work started can be absorbed. */
function mergeOptions(incident, other) {
  const canKeepThis = MERGEABLE_STATUSES.includes(other.status) && OPEN_STATUSES.includes(incident.status);
  const canKeepOther = MERGEABLE_STATUSES.includes(incident.status) && OPEN_STATUSES.includes(other.status);
  const thisIsOlder = new Date(incident.createdAt) <= new Date(other.createdAt);
  return { canKeepThis, canKeepOther, preferred: canKeepThis && (thisIsOlder || !canKeepOther) ? incident.id : other.id };
}

function MergeForm({ incident, other, busy, onSubmit, onCancel }) {
  const { canKeepThis, canKeepOther, preferred } = mergeOptions(incident, other);
  const [keepId, setKeepId] = useState(preferred);
  const [reason, setReason] = useState("");

  if (!canKeepThis && !canKeepOther) {
    return (
      <div className="ops-form grouping-form">
        <p className="field-hint">No se pueden fusionar: las dos tienen ya trabajo asignado. Devuelve antes una de ellas a «Validada».</p>
        <button type="button" className="btn btn-ghost btn-sm" onClick={onCancel}>Cerrar</button>
      </div>
    );
  }

  const [kept, absorbed] = keepId === incident.id ? [incident, other] : [other, incident];
  const options = [
    { item: incident, enabled: canKeepThis, note: "la que estás viendo" },
    { item: other, enabled: canKeepOther, note: `a ${Math.round(other.distanceMeters)} m` },
  ];
  return (
    <form className="ops-form grouping-form" onSubmit={(event) => { event.preventDefault(); onSubmit(kept, absorbed, reason.trim()); }}>
      <fieldset className="grouping-choices">
        <legend className="field-label">¿Qué incidencia se mantiene?</legend>
        {options.map(({ item, enabled, note }) => (
          <label key={item.id} className="grouping-choice">
            <input type="radio" name="merge-keep" value={item.id} checked={keepId === item.id} disabled={!enabled} onChange={() => setKeepId(item.id)} />
            <span>
              <strong>{item.title}</strong>
              <small>{note}</small>
              <StatusPill status={item.status} />
            </span>
          </label>
        ))}
        {!(canKeepThis && canKeepOther) && <p className="field-hint">Una incidencia que ya está asignada o en curso solo puede ser la que se mantiene.</p>}
      </fieldset>
      <p className="field-hint">Los avisos y archivos de «{absorbed.title}» pasarán a «{kept.title}», y su enlace llevará a ella.</p>
      <div className="field">
        <label htmlFor="merge-reason">Motivo</label>
        <textarea id="merge-reason" className="textarea" rows={2} value={reason} onChange={(event) => setReason(event.target.value)} maxLength={1000} required />
      </div>
      <div className="row">
        <button type="submit" className="btn btn-primary btn-sm" disabled={busy || !reason.trim()}>{busy ? "Fusionando…" : "Fusionar incidencias"}</button>
        <button type="button" className="btn btn-ghost btn-sm" disabled={busy} onClick={onCancel}>Cancelar</button>
      </div>
    </form>
  );
}

function SplitForm({ incident, reports, total, targets, busy, onSubmit }) {
  const [selected, setSelected] = useState([]);
  const [targetId, setTargetId] = useState(NEW_INCIDENT);
  const [title, setTitle] = useState("");
  const [reason, setReason] = useState("");
  const allSelected = selected.length === total;
  const createsIncident = targetId === NEW_INCIDENT;
  const ready = selected.length > 0 && !allSelected && reason.trim() && (!createsIncident || title.trim());

  const toggle = (reportId) => setSelected((current) => (
    current.includes(reportId) ? current.filter((id) => id !== reportId) : [...current, reportId]));

  return (
    <form className="ops-form" onSubmit={(event) => {
      event.preventDefault();
      onSubmit({
        reportIds: selected,
        targetIncidentId: createsIncident ? undefined : targetId,
        title: createsIncident ? title.trim() : undefined,
        reason: reason.trim(),
      });
    }}>
      <fieldset className="grouping-choices">
        <legend className="field-hint">Marca los que describen otro problema para separarlos.</legend>
        {reports.map((report) => (
          <label key={report.reportId} className="grouping-choice">
            <input type="checkbox" checked={selected.includes(report.reportId)} onChange={() => toggle(report.reportId)} />
            <span>
              <span className="grouping-text">{report.description}</span>
              <small>{LINK_LABEL[report.linkType] || report.linkType}, {formatDateTime(report.createdAt)}</small>
            </span>
          </label>
        ))}
      </fieldset>
      {total > reports.length && <p className="field-hint">Se muestran los {reports.length} primeros de {total}.</p>}
      {allSelected && <p className="field-hint" role="status">La incidencia tiene que conservar al menos un aviso.</p>}
      {selected.length > 0 && !allSelected && (
        <>
          <div className="field">
            <label htmlFor="split-target">Moverlos a</label>
            <select id="split-target" className="select" value={targetId} onChange={(event) => setTargetId(event.target.value)}>
              <option value={NEW_INCIDENT}>Una incidencia nueva</option>
              {targets.map((item) => <option key={item.id} value={item.id}>{optionLabel(item)}</option>)}
            </select>
          </div>
          {createsIncident && (
            <div className="field">
              <label htmlFor="split-title">Título de la incidencia nueva</label>
              <input id="split-title" className="input" value={title} onChange={(event) => setTitle(event.target.value)} maxLength={120} placeholder={incident.title} required />
            </div>
          )}
          <div className="field">
            <label htmlFor="split-reason">Motivo</label>
            <textarea id="split-reason" className="textarea" rows={2} value={reason} onChange={(event) => setReason(event.target.value)} maxLength={1000} required />
          </div>
          <button type="submit" className="btn btn-primary btn-sm" disabled={busy || !ready}>
            {busy ? "Separando…" : selected.length === 1 ? "Separar 1 aviso" : `Separar ${selected.length} avisos`}
          </button>
        </>
      )}
    </form>
  );
}

/**
 * Review of possible duplicates, merge and split (ADR-26 and ADR-27). Only for OPERATOR and ADMIN.
 * `nearby` are the active incidents around, of any category: the operator can also merge with one that
 * was not suggested or move reports to it.
 */
export default function IncidentGrouping({ incident, nearby, onChanged }) {
  const toast = useToast();
  const navigate = useNavigate();
  const [suggestions, setSuggestions] = useState([]);
  const [reports, setReports] = useState([]);
  const [total, setTotal] = useState(0);
  const [merging, setMerging] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const active = OPEN_STATUSES.includes(incident.status);
  const canSplit = !FINAL_STATUSES.includes(incident.status) && total > 1;

  // `incident` is a new object after each reload, so the lists follow every change.
  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    Promise.all([getGroupingSuggestions(incident.id, signal), getIncidentReports(incident.id, { signal })])
      .then(([candidates, page]) => {
        setSuggestions(candidates.map(({ incidentId, ...rest }) => ({ id: incidentId, ...rest })));
        setReports(page.content);
        setTotal(page.totalElements);
      })
      .catch((loadError) => { if (loadError.name !== "AbortError") setError(loadError.message); });
    return () => controller.abort();
  }, [incident]);

  async function run(action) {
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (actionError) {
      setError(actionError.message);
      // Somebody changed the incidents first: show them as they are now.
      if (actionError.status === 409) onChanged();
    } finally {
      setBusy(false);
    }
  }

  const show = (targetId) => {
    if (targetId === incident.id) onChanged();
    else navigate(`/incidencias/${targetId}`);
  };

  const merge = (kept, absorbed, reason) => run(async () => {
    await mergeIncidents(kept.id, [absorbed.id], reason);
    setMerging(null);
    toast("Incidencias fusionadas");
    show(kept.id);
  });

  const dismiss = (candidate) => run(async () => {
    await dismissGroupingSuggestion(incident.id, candidate.id);
    setSuggestions((current) => current.filter((item) => item.id !== candidate.id));
    toast("Sugerencia descartada");
  });

  const split = (request) => run(async () => {
    const destination = await splitIncident(incident.id, request);
    toast(request.reportIds.length === 1 ? "Aviso separado" : "Avisos separados");
    show(destination.id);
  });

  const others = nearby.filter((item) => !suggestions.some((suggestion) => suggestion.id === item.id));
  if (!active && !canSplit && !error) return null;

  return (
    <section className="panel ops-panel" aria-label="Unificación de avisos">
      <h2 className="panel-title">Unificación de avisos</h2>

      {active && (
        <>
          <h3 className="ops-subtitle">Posibles duplicadas</h3>
          {suggestions.length === 0 ? <p className="field-hint">No hay incidencias parecidas cerca.</p> : (
            <ul className="assignment-list">
              {suggestions.map((candidate) => (
                <li key={candidate.id}>
                  <div>
                    <Link to={`/incidencias/${candidate.id}`}><strong>{candidate.title}</strong></Link>
                    <StatusPill status={candidate.status} />
                    <small>A {Math.round(candidate.distanceMeters)} m, del {formatDateTime(candidate.createdAt)}. {reportCountLabel(candidate.reportCount)}.</small>
                  </div>
                  {merging?.id !== candidate.id && (
                    <div className="row">
                      <button type="button" className="btn btn-outline btn-sm" disabled={busy} onClick={() => setMerging(candidate)}>Fusionar</button>
                      <button type="button" className="btn btn-ghost btn-sm" disabled={busy} onClick={() => dismiss(candidate)}>No es la misma</button>
                    </div>
                  )}
                  {merging?.id === candidate.id && <MergeForm incident={incident} other={candidate} busy={busy} onSubmit={merge} onCancel={() => setMerging(null)} />}
                </li>
              ))}
            </ul>
          )}
          {others.length > 0 && (
            <div className="ops-form grouping-other">
              <div className="field">
                <label htmlFor="merge-other">Fusionar con otra cercana</label>
                <select id="merge-other" className="select" value={others.some((item) => item.id === merging?.id) ? merging.id : ""}
                  onChange={(event) => setMerging(others.find((item) => item.id === event.target.value) || null)}>
                  <option value="">Elige una incidencia</option>
                  {others.map((item) => <option key={item.id} value={item.id}>{optionLabel(item)}</option>)}
                </select>
              </div>
              {others.some((item) => item.id === merging?.id) && (
                <MergeForm key={merging.id} incident={incident} other={merging} busy={busy} onSubmit={merge} onCancel={() => setMerging(null)} />
              )}
            </div>
          )}
        </>
      )}

      {canSplit && (
        <div className={active ? "ops-divider" : undefined}>
          <h3 className="ops-subtitle">Avisos de esta incidencia <span className="count-tag">{total}</span></h3>
          <SplitForm key={reports.map((report) => report.reportId).join()} incident={incident} reports={reports} total={total}
            targets={[...suggestions, ...others]} busy={busy} onSubmit={split} />
        </div>
      )}
      {error && <div className="alert" role="alert" style={{ marginTop: 12 }}>{error}</div>}
    </section>
  );
}
