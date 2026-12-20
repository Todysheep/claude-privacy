import type { LatLngTuple } from "leaflet";

import { regionPresets } from "../claude-protection";
import rawCities from "./cities.tsv?raw";
import terrainUrl from "./terrain.dat?url";

export interface Point {
  latitude: number;
  longitude: number;
}

export function validPoint(point: Point) {
  return Math.abs(point.latitude) <= 90 && Math.abs(point.longitude) <= 180;
}

const regionNames = new Intl.DisplayNames("zh-CN", { type: "region" });
const priority = new Set(regionPresets.map((place) => place.country.toUpperCase()));
export const cities = rawCities
  .trim()
  .split("\n")
  .map((line, index) => {
    const [country, name, english, lat, lon] = line.split("\t");
    const point = { latitude: Number(lat), longitude: Number(lon) };
    if (!country || !/^[A-Z]{2}$/.test(country) || !name || !english || !validPoint(point))
      throw new Error("内置城市数据无效");
    // Keep the same city centre when opening a saved regional preset.
    const preset = regionPresets.find(
      (item) => item.country.toUpperCase() === country && item.name.split(" · ").at(-1) === name,
    );
    return {
      id: String(index),
      country,
      name,
      english,
      latitude: preset?.latitude ?? point.latitude,
      longitude: preset?.longitude ?? point.longitude,
    };
  });

export const countries = [...new Set(cities.map((city) => city.country))]
  .map((code) => [code, regionNames.of(code) ?? code] as const)
  .sort(
    ([a, nameA], [b, nameB]) =>
      Number(priority.has(b)) - Number(priority.has(a)) || nameA.localeCompare(nameB, "zh-CN"),
  );

export function cityAt(point: Point) {
  const city = cities.find(
    (city) => city.latitude === point.latitude && city.longitude === point.longitude,
  );
  return city && { ...city, region: regionNames.of(city.country) ?? city.country };
}

function isLine(line: unknown): line is LatLngTuple[] {
  return (
    Array.isArray(line) &&
    line.length >= 2 &&
    line.every(
      (p: unknown) =>
        Array.isArray(p) &&
        p.length === 2 &&
        typeof p[0] === "number" &&
        typeof p[1] === "number" &&
        validPoint({ latitude: p[0], longitude: p[1] }),
    )
  );
}

function lines(value: unknown): value is LatLngTuple[][] {
  return Array.isArray(value) && value.length > 0 && value.every(isLine);
}

function polygons(value: unknown): value is LatLngTuple[][][] {
  return Array.isArray(value) && value.length > 0 && value.every(lines);
}

export async function loadTerrain() {
  const response = await fetch(terrainUrl);
  if (!response.ok) throw new Error("无法读取离线地图");
  const data: unknown = await response.json();
  if (
    !data ||
    typeof data !== "object" ||
    !("land" in data && polygons(data.land)) ||
    !("lakes" in data && polygons(data.lakes)) ||
    !("rivers" in data && lines(data.rivers)) ||
    !("boundaries" in data && lines(data.boundaries))
  )
    throw new Error("离线地图数据无效");
  return { land: data.land, lakes: data.lakes, rivers: data.rivers, boundaries: data.boundaries };
}

export type Terrain = Awaited<ReturnType<typeof loadTerrain>>;
