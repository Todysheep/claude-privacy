import * as L from "leaflet";
import { useEffect, useRef } from "react";

import { cities, type Point, type Terrain } from "./atlas";

import "leaflet/dist/leaflet.css";

function labelCities(map: L.Map) {
  const labels = L.layerGroup().addTo(map);
  function render() {
    labels.clearLayers();
    const placed: L.Point[] = [];
    const bounds = map.getBounds();
    const size = map.getSize();
    for (const city of cities) {
      const pos = L.latLng(city.latitude, city.longitude);
      if (!bounds.contains(pos)) continue;
      const pixel = map.latLngToContainerPoint(pos);
      if (
        pixel.x < 6 ||
        pixel.y < 16 ||
        pixel.x > size.x - 46 ||
        pixel.y > size.y - 20 ||
        placed.some((p) => Math.abs(p.x - pixel.x) < 84 && Math.abs(p.y - pixel.y) < 27)
      )
        continue;
      placed.push(pixel);
      const text = document.createElement("span");
      text.textContent = city.name;
      L.marker(pos, {
        interactive: false,
        keyboard: false,
        icon: L.divIcon({
          className: "atlas-label",
          html: text,
          iconSize: [80, 20],
          iconAnchor: [3, 10],
        }),
      }).addTo(labels);
      if (placed.length >= 48) break;
    }
  }
  map.on("moveend", render);
  render();
}

export function OfflineMap({
  terrain,
  selection,
  onPick,
}: {
  terrain: Terrain;
  selection: Point;
  onPick: (point: Point) => void;
}) {
  const container = useRef<HTMLDivElement>(null);
  const view = useRef<{ map: L.Map; pin: L.Marker } | null>(null);
  const initial = useRef(selection);
  useEffect(() => {
    const element = container.current;
    if (!element) return;
    const center = L.latLng(initial.current.latitude, initial.current.longitude);
    const map = L.map(element, {
      attributionControl: false,
      zoomControl: false,
      minZoom: 2,
      maxZoom: 11,
      zoomAnimation: false,
      doubleClickZoom: false,
      maxBounds: [
        [-85.05113, -180],
        [85.05113, 180],
      ],
      maxBoundsViscosity: 1,
    }).setView(center, 6);
    L.control
      .zoom({ zoomInTitle: "放大地图", zoomOutTitle: "缩小地图", position: "topright" })
      .addTo(map);
    L.control.scale({ imperial: false, maxWidth: 90 }).addTo(map);
    const water = "#acd6ed";
    L.polygon(terrain.land, {
      interactive: false,
      color: "#889d8b",
      weight: 1,
      fillColor: "#edf2df",
      fillOpacity: 1,
    }).addTo(map);
    L.polyline(terrain.boundaries, {
      interactive: false,
      color: "#abb5a3",
      weight: 1,
      dashArray: "4 3",
    }).addTo(map);
    L.polyline(terrain.rivers, { interactive: false, color: "#92c9eb", weight: 1.3 }).addTo(map);
    L.polygon(terrain.lakes, {
      interactive: false,
      color: water,
      weight: 1,
      fillColor: water,
      fillOpacity: 1,
    }).addTo(map);
    labelCities(map);
    const pin = L.marker(center, {
      icon: L.divIcon({ className: "atlas-pin", iconSize: [24, 24], iconAnchor: [12, 27] }),
      interactive: false,
      keyboard: false,
      zIndexOffset: 1000,
    }).addTo(map);
    view.current = { map, pin };
    const resize = new ResizeObserver(() => map.invalidateSize({ pan: false }));
    resize.observe(element);
    return () => {
      resize.disconnect();
      map.remove();
      view.current = null;
    };
  }, [terrain]);

  useEffect(() => {
    if (!view.current) return;
    const { map, pin } = view.current;
    const position = L.latLng(selection.latitude, selection.longitude);
    pin.setLatLng(position);
    map.setView(position, map.getZoom(), { animate: false });
  }, [selection, terrain]);

  useEffect(() => {
    if (!view.current) return;
    const { map } = view.current;
    const pick = ({ latlng }: L.LeafletMouseEvent) => {
      if (Math.abs(latlng.lng) <= 180)
        onPick({
          latitude: Number(latlng.lat.toFixed(6)),
          longitude: Number(latlng.lng.toFixed(6)),
        });
    };
    map.on("click", pick);
    return () => {
      map.off("click", pick);
    };
  }, [terrain, onPick]);

  return (
    <div className="atlas-frame">
      <div className="atlas-map" ref={container} role="region" aria-label="选点地图" />
      <small>Natural Earth · 离线</small>
    </div>
  );
}
