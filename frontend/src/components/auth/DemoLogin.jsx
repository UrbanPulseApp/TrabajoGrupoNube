import { useEffect, useState } from "react";
import { getDemoRoles } from "../../services/AuthService.js";
import { ROLE_LABEL } from "../../context/AuthContext.jsx";

// Acceso de prueba por rol (ADR-12). Solo se muestra si el backend lo tiene activado.
export default function DemoLogin({ disabled, loading, onLogin }) {
  const [roles, setRoles] = useState([]);
  const [role, setRole] = useState("");

  useEffect(() => {
    let active = true;
    getDemoRoles().then((available) => { if (active) setRoles(available); });
    return () => { active = false; };
  }, []);

  if (roles.length === 0) return null;

  function handleSubmit(event) {
    event.preventDefault();
    onLogin(role);
  }

  return (
    <section className="demo-login" aria-labelledby="demo-login-title">
      <h3 id="demo-login-title">Acceso de prueba</h3>
      <form className="field" onSubmit={handleSubmit}>
        <label htmlFor="demo-role">Entrar como</label>
        <div className="demo-login-row">
          <select id="demo-role" className="select" value={role} onChange={(event) => setRole(event.target.value)} required>
            <option value="" disabled>Elige un rol</option>
            {roles.map((value) => <option key={value} value={value}>{ROLE_LABEL[value] || value}</option>)}
          </select>
          <button className="btn btn-outline" type="submit" disabled={disabled || !role}>{loading && <span className="spinner" />} Acceder</button>
        </div>
      </form>
    </section>
  );
}
