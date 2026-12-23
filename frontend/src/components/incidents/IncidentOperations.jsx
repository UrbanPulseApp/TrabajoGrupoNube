import { useEffect, useState } from "react";
import {
  createIncidentAssignment,
  getActiveTechnicians,
  getIncidentAssignments,
  patchIncidentStatus,
  updateIncidentAssignment,
} from "../../services/IncidentService.js";
import { ROLE_LABEL } from "../../context/AuthContext.jsx";
import { useToast } from "../../context/ToastContext.jsx";
import { STATUS_LABEL } from "../../lib/incidentMeta.js";

// Status changes offered in the selector. ASSIGNED is missing on purpose: an incident only gets
// there by creating an assignment, and the API rejects it here.
const TRANSITIONS = {
  REPORTED: ["VALIDATED", "REJECTED"],
  VALIDATED: ["REJECTED"],
  ASSIGNED: ["IN_PROGRESS", "VALIDATED"],
  IN_PROGRESS: ["RESOLVED"],
  RESOLVED: ["CLOSED", "REOPENED"],
  REOPENED: ["IN_PROGRESS"],
};
const ASSIGNABLE = ["VALIDATED", "REOPENED"];
const ASSIGNMENT_LABEL = { ACTIVE: "Activa", COMPLETED: "Completada", CANCELLED: "Cancelada" };

export default function IncidentOperations({ incident, role, onChanged }) {
  const toast = useToast();
  const canManage = role === "OPERATOR" || role === "ADMIN";
  const canAssign = canManage && ASSIGNABLE.includes(incident.status);
  const nextStates = TRANSITIONS[incident.status] || [];
  const [status, setStatus] = useState(nextStates[0] || "");
  const [reason, setReason] = useState("");
  const [department, setDepartment] = useState("");
  const [technicianId, setTechnicianId] = useState("");
  const [technicians, setTechnicians] = useState([]);
  const [techniciansFailed, setTechniciansFailed] = useState(false);
  const [notes, setNotes] = useState("");
  const [assignments, setAssignments] = useState([]);
  const [assignmentTotal, setAssignmentTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => { setStatus(TRANSITIONS[incident.status]?.[0] || ""); }, [incident.status]);

  useEffect(() => {
    // The newest page is enough here: the active assignment is always the most recent one.
    getIncidentAssignments(incident.id)
      .then((page) => { setAssignments(page.content); setAssignmentTotal(page.totalElements); })
      .catch((loadError) => setError(loadError.message));
  }, [incident.id, incident.status]);

  useEffect(() => {
    if (!canAssign) return undefined;
    const controller = new AbortController();
    setTechniciansFailed(false);
    getActiveTechnicians(controller.signal)
      .then(setTechnicians)
      // The technician is optional, so a failure here must not block the assignment.
      .catch((loadError) => { if (loadError.name !== "AbortError") setTechniciansFailed(true); });
    return () => controller.abort();
  }, [canAssign]);

  const hasActiveAssignment = assignments.some((assignment) => assignment.status === "ACTIVE");
  const cancelsAssignment = hasActiveAssignment && incident.status === "ASSIGNED" && status === "VALIDATED";

  async function run(action, successMessage) {
    setLoading(true);
    setError("");
    try {
      await action();
      if (successMessage) toast(successMessage);
    } catch (actionError) {
      setError(actionError.message);
    } finally {
      setLoading(false);
    }
  }

  const changeStatus = (event) => {
    event.preventDefault();
    run(async () => {
      await patchIncidentStatus(incident.id, status, reason || null);
      setReason("");
      onChanged?.();
    }, `Estado actualizado: ${STATUS_LABEL[status]}`);
  };

  const createAssignment = (event) => {
    event.preventDefault();
    run(async () => {
      const created = await createIncidentAssignment(incident.id, {
        department, technicianId: technicianId || null, notes: notes || null,
      });
      setAssignments((current) => [created, ...current]);
      setAssignmentTotal((total) => total + 1);
      setDepartment("");
      setTechnicianId("");
      setNotes("");
      onChanged?.();
    }, "Asignación creada");
  };

  const closeAssignment = (assignmentId, nextStatus) => run(async () => {
    const updated = await updateIncidentAssignment(incident.id, assignmentId, nextStatus);
    setAssignments((current) => current.map((item) => (item.id === assignmentId ? updated : item)));
  }, nextStatus === "COMPLETED" ? "Asignación completada" : "Asignación cancelada");

  return (
    <section className="panel ops-panel" aria-label="Gestión municipal">
      <h2 className="panel-title">Gestión municipal <span className="role-tag">{ROLE_LABEL[role] || role}</span></h2>

      {canAssign && !hasActiveAssignment && (
        <form className="ops-form" onSubmit={createAssignment}>
          <div className="field">
            <label htmlFor="ops-dept">Asignar a un departamento</label>
            <input id="ops-dept" className="input" value={department} onChange={(event) => setDepartment(event.target.value)} maxLength={120} placeholder="Ej. Alumbrado público" required />
          </div>
          <div className="field">
            <label htmlFor="ops-technician">Técnico <span className="field-optional">(opcional)</span></label>
            <select id="ops-technician" className="select" value={technicianId} onChange={(event) => setTechnicianId(event.target.value)} aria-describedby={techniciansFailed ? "ops-technician-hint" : undefined}>
              <option value="">Sin técnico concreto</option>
              {technicians.map((technician) => <option value={technician.id} key={technician.id}>{technician.name}</option>)}
            </select>
            {techniciansFailed && <p id="ops-technician-hint" className="field-hint">No se pudo cargar la lista de técnicos. Puedes asignar solo al departamento.</p>}
          </div>
          <div className="field">
            <label htmlFor="ops-notes">Notas <span className="field-optional">(opcional)</span></label>
            <input id="ops-notes" className="input" value={notes} onChange={(event) => setNotes(event.target.value)} maxLength={1000} />
          </div>
          <button type="submit" className="btn btn-primary btn-sm" disabled={loading}>Crear asignación</button>
        </form>
      )}
      {canAssign && hasActiveAssignment && (
        <p className="field-hint">Para asignarla de nuevo, completa o cancela antes la asignación activa.</p>
      )}

      {canManage && nextStates.length > 0 && (
        <form className={`ops-form${canAssign ? " ops-divider" : ""}`} onSubmit={changeStatus}>
          <div className="field">
            <label htmlFor="ops-status">Cambiar estado a</label>
            <select id="ops-status" className="select" value={status} onChange={(event) => setStatus(event.target.value)} aria-describedby={cancelsAssignment ? "ops-status-hint" : undefined}>
              {nextStates.map((value) => <option value={value} key={value}>{STATUS_LABEL[value]}</option>)}
            </select>
            {cancelsAssignment && <p id="ops-status-hint" className="field-hint">Se cancelará la asignación activa.</p>}
          </div>
          {status === "REJECTED" && (
            <div className="field">
              <label htmlFor="ops-reason">Motivo del rechazo</label>
              <textarea id="ops-reason" className="textarea" rows={3} value={reason} onChange={(event) => setReason(event.target.value)} maxLength={1000} required />
            </div>
          )}
          <button type="submit" className={`btn btn-sm ${canAssign ? "btn-outline" : "btn-primary"}`} disabled={loading}>{loading ? "Guardando…" : "Guardar estado"}</button>
        </form>
      )}

      <div className="ops-divider">
        <h3 className="ops-subtitle">Asignaciones</h3>
        {assignments.length === 0 ? <p className="field-hint">Todavía no hay asignaciones.</p> : (
          <ul className="assignment-list">
            {assignments.map((assignment) => (
              <li key={assignment.id}>
                <div>
                  <strong>{assignment.department}</strong>
                  <span className={`assign-state is-${String(assignment.status).toLowerCase()}`}>{ASSIGNMENT_LABEL[assignment.status] || assignment.status}</span>
                  {assignment.technicianName && <small>Técnico: {assignment.technicianName}</small>}
                  {assignment.notes && <small>{assignment.notes}</small>}
                </div>
                {assignment.status === "ACTIVE" && (
                  <div className="row">
                    <button type="button" className="btn btn-outline btn-sm" disabled={loading} onClick={() => closeAssignment(assignment.id, "COMPLETED")}>Completar</button>
                    <button type="button" className="btn btn-ghost btn-sm" disabled={loading} onClick={() => closeAssignment(assignment.id, "CANCELLED")}>Cancelar</button>
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
        {assignmentTotal > assignments.length && (
          <p className="field-hint">Se muestran las {assignments.length} más recientes de {assignmentTotal}.</p>
        )}
      </div>
      {error && <div className="alert" role="alert" style={{ marginTop: 12 }}>{error}</div>}
    </section>
  );
}
