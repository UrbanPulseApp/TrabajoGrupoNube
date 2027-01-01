import { Suspense } from "react";
import { NavLink, Outlet, useLocation, Link } from "react-router-dom";
import { ChartColumn, History, LayoutDashboard, Map, Plus, UserRound } from "lucide-react";
import { useAuth } from "../../context/AuthContext.jsx";
import PageFallback from "../ui/PageFallback.jsx";
import BrandMark from "../ui/BrandMark.jsx";
import ThemeToggle from "./ThemeToggle.jsx";
import UserMenu from "./UserMenu.jsx";
import "./AppShell.css";

function Topbar() {
  const { canAnalytics, isStaff } = useAuth();
  const linkClass = ({ isActive }) => `nav-link ${isActive ? "is-active" : ""}`;
  return (
    <header className="topbar">
      <Link className="brand" to="/" aria-label="UrbanPulse, ir al mapa">
        <BrandMark />
        <span className="brand-name">UrbanPulse</span>
        <span className="brand-city">Málaga</span>
      </Link>
      <nav className="topbar-nav" aria-label="Principal">
        <NavLink to="/" end className={linkClass}>Explorar</NavLink>
        {isStaff && <NavLink to="/panel" className={linkClass}>Panel</NavLink>}
        <NavLink to="/historico" className={linkClass}>Histórico municipal</NavLink>
        {canAnalytics && <NavLink to="/analitica" className={linkClass}>Analítica</NavLink>}
      </nav>
      <div className="topbar-actions">
        <Link className="btn btn-accent btn-sm topbar-report" to="/reportar"><Plus size={17} aria-hidden="true" /> Reportar incidencia</Link>
        <ThemeToggle />
        <span className="topbar-user"><UserMenu /></span>
      </div>
    </header>
  );
}

function BottomNav() {
  const { user, canAnalytics, isStaff } = useAuth();
  const location = useLocation();
  const linkClass = ({ isActive }) => `bottom-link ${isActive ? "is-active" : ""}`;
  const historic = <NavLink to="/historico" className={linkClass}><History size={21} aria-hidden="true" /><span>Histórico</span></NavLink>;
  return (
    <nav className="bottom-nav" aria-label="Navegación móvil">
      <NavLink to="/" end className={linkClass}><Map size={21} aria-hidden="true" /><span>Mapa</span></NavLink>
      {isStaff && <NavLink to="/panel" className={linkClass}><LayoutDashboard size={21} aria-hidden="true" /><span>Panel</span></NavLink>}
      {!isStaff && historic}
      <NavLink to="/reportar" className="bottom-report" aria-label="Reportar incidencia"><Plus size={24} aria-hidden="true" /></NavLink>
      {isStaff && historic}
      {canAnalytics && <NavLink to="/analitica" className={linkClass}><ChartColumn size={21} aria-hidden="true" /><span>Analítica</span></NavLink>}
      {!isStaff && !canAnalytics && <span className="bottom-spacer" aria-hidden="true" />}
      <NavLink to="/login" state={{ from: location.pathname }} className={linkClass}>
        <UserRound size={21} aria-hidden="true" /><span>{user ? "Cuenta" : "Entrar"}</span>
      </NavLink>
    </nav>
  );
}

export default function AppShell() {
  const { pathname } = useLocation();
  return (
    <div className="app-shell">
      <a className="skip-link" href="#main">Saltar al contenido</a>
      <Topbar />
      <main id="main" className="app-main">
        {/* Con `key`, la ventana anterior se desmonta al salir de ella. Sin él queda oculta mientras se
            descarga la nueva, y volver atrás en ese momento rompe su mapa de Leaflet. */}
        <Suspense key={pathname} fallback={<PageFallback />}><Outlet /></Suspense>
      </main>
      <BottomNav />
    </div>
  );
}
