import { useEffect, useRef } from "react";
import { useMap } from "react-leaflet";
import L from "leaflet";
import "leaflet.markercluster";
import "leaflet.markercluster/dist/MarkerCluster.css";
import { clusterIcon, incidentIcon } from "./mapUtils.jsx";
import { STATUS_LABEL, categoryLabel } from "../../lib/incidentMeta.js";

function createMarker(incident, onSelect) {
  const label = `${incident.title}. ${STATUS_LABEL[incident.status] || incident.status}. ${categoryLabel(incident.category)}`;
  const marker = L.marker([incident.latitude, incident.longitude], {
    icon: incidentIcon(incident.status, incident.category),
    keyboard: true,
    title: label,
    riseOnHover: true,
  });
  marker.on("add", () => {
    const element = marker.getElement();
    element?.setAttribute("role", "button");
    element?.setAttribute("aria-label", label);
  });
  marker.on("click", (event) => { L.DomEvent.stopPropagation(event); onSelect(incident.id); });
  return marker;
}

/**
 * Incidencias de UrbanPulse sobre el mapa, agrupadas por cercanía (ADR-24). Pulsar un grupo acerca el
 * mapa o, si ya no se puede acercar más, lo abre en abanico; pulsar un marcador la selecciona.
 */
export default function IncidentMarkersLayer({ incidents, selectedId, onSelect }) {
  const map = useMap();
  const layer = useRef(null);

  useEffect(() => {
    const animate = window.matchMedia("(prefers-reduced-motion: no-preference)").matches;
    const cluster = L.markerClusterGroup({
      maxClusterRadius: 60,
      showCoverageOnHover: false,
      animate,
      spiderLegPolylineOptions: { color: "#5b6f6c", weight: 1.25, opacity: 0.7 },
      iconCreateFunction: (group) => clusterIcon(group.getChildCount(), "incidencias. Pulsa para acercar."),
    });
    const markers = new Map();
    incidents.forEach((incident) => markers.set(incident.id, { incident, marker: createMarker(incident, onSelect) }));
    cluster.addLayers([...markers.values()].map(({ marker }) => marker));
    map.addLayer(cluster);
    layer.current = { cluster, markers };
    return () => { map.removeLayer(cluster); layer.current = null; };
  }, [map, incidents, onSelect]);

  // La seleccionada sale de su grupo: se ve siempre, por encima del resto
  useEffect(() => {
    const entry = selectedId && layer.current?.markers.get(selectedId);
    if (!entry) return undefined;
    const { cluster } = layer.current;
    const { incident, marker } = entry;
    cluster.removeLayer(marker);
    marker.setIcon(incidentIcon(incident.status, incident.category, true)).setZIndexOffset(1000).addTo(map);
    return () => {
      marker.remove();
      marker.setIcon(incidentIcon(incident.status, incident.category)).setZIndexOffset(0);
      if (layer.current?.cluster === cluster) cluster.addLayer(marker);
    };
  }, [map, incidents, selectedId, onSelect]);

  return null;
}
