"""Rebuild the packaged offline atlas from the public-domain Natural Earth release."""

import json
import re
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / "artifacts" / "natural-earth"
OUT = ROOT / "apps" / "web" / "src" / "atlas"
REVISION = "ca96624a56bd078437bca8184e78163e5039ad19"


def features(name):
    path = CACHE / (name + ".geojson")
    if not path.exists():
        url = f"https://raw.githubusercontent.com/nvkelso/natural-earth-vector/{REVISION}/geojson/{path.name}"
        with urlopen(url, timeout=60) as response:
            payload = response.read()
        path.write_bytes(payload)
    return json.loads(path.read_bytes())["features"]


def path_points(path):
    points = []
    for longitude, latitude in path:
        point = [round(latitude, 3), round(longitude, 3)]
        if not points or points[-1] != point:
            points.append(point)
    return points


def shapes(name):
    for feature in features(name):
        geometry = feature["geometry"]
        coordinates = geometry["coordinates"]
        parts = coordinates if geometry["type"].startswith("Multi") else [coordinates]
        for part in parts:
            if geometry["type"].endswith("Polygon"):
                rings = [path_points(ring) for ring in part]
                if len(rings[0]) >= 4:
                    yield [ring for ring in rings if len(ring) >= 4]
            else:
                points = path_points(part)
                if len(points) >= 2:
                    yield points


def cities():
    places = [f["properties"] for f in features("ne_10m_populated_places")]
    seen = set()
    for p in sorted(places, key=lambda entry: -entry["POP_MAX"]):
        code = p["ISO_A2"]
        if not re.fullmatch("[A-Z]{2}", code) or p["FEATURECLA"] in (
            "Scientific station", "Meteorological Station", "Historic place"
        ):
            continue
        name = p["NAME_ZH"]
        if (code, name) in seen:
            name += " · " + (p["ADM1NAME"] or p["NAME"])
        seen.add((code, p["NAME_ZH"]))
        fields = (code, name, p["NAMEASCII"] or p["NAME"], round(p["LATITUDE"], 5), round(p["LONGITUDE"], 5))
        assert all(not re.search(r"[\r\n\t]", str(field)) for field in fields)
        yield "\t".join(map(str, fields))


if __name__ == "__main__":
    CACHE.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    layers = {
        "land": "ne_50m_admin_0_countries",
        "lakes": "ne_50m_lakes",
        "rivers": "ne_50m_rivers_lake_centerlines",
        "boundaries": "ne_50m_admin_1_states_provinces_lines",
    }
    atlas = {key: list(shapes(name)) for key, name in layers.items()}
    (OUT / "terrain.dat").write_text(json.dumps(atlas, separators=(",", ":")), encoding="utf8")
    (OUT / "cities.tsv").write_text("\n".join(cities()) + "\n", encoding="utf8", newline="\n")
