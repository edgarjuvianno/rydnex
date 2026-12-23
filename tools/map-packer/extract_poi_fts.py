#!/usr/bin/env python3
"""Extract POI rows from an OSM PBF into <island>.poi.db (T0.4, v2).

Why v2: in Indonesia 40-50% of large SPBU/mosque/hospital/parking/rest-area
features are closed <way>/ multipolygon areas, not <node>. So:
  1) osmium tags-filter nwr/* (nodes+ways+relations) -> small filtered PBF
  2) osmium export -f geojsonseq --geometry-types=point,polygon (C++ resolves
     way/relation coordinates), streamed line-by-line in Python
  3) Point -> [lon,lat]; Polygon/MultiPolygon -> centroid = mean of the
     largest outer ring's vertices.
Kept rows: has name/brand, OR belongs to one of the 7 touring chips
(Fuel/Food/Parking/ATM/Repair/Mosque/Toilet) - keeps the .db lean.
Schema: poi(id,osm_type,osm_id,lat,lon,name,category,extra) + poi_fts (FTS5
unicode61 remove_diacritics 2) + poi_rtree (R*Tree). osm_id/osm_type come from
osmium export type_id ("n123"/"w456"/"r789") for Phase-4 cross-region dedup.
Usage: extract_poi_fts.py <island.osm.pbf> <out.poi.db>  (needs `osmium` CLI)
"""
import json, sqlite3, subprocess, sys, tempfile

CHIPS = ("Fuel", "Food", "Parking", "ATM", "Repair", "Mosque", "Toilet")


def category_of(t):
    amenity, shop, tourism = t.get("amenity", ""), t.get("shop", ""), t.get("tourism", "")
    if amenity == "fuel" or t.get("highway") in ("rest_area", "services"):
        return "Fuel"
    if amenity in ("restaurant", "fast_food", "cafe", "food_court"):
        return "Food"
    if amenity == "parking":
        return "Parking"
    if amenity == "atm" or shop == "money_exchange":
        return "ATM"
    if (amenity in ("car_repair", "motorcycle_repair")
            or shop in ("car_repair", "motorcycle_repair", "motorcycle", "tyres")
            or t.get("craft")):
        return "Repair"
    if amenity == "place_of_worship":
        return "Mosque" if t.get("religion", "muslim") == "muslim" else "Worship"
    if amenity == "toilets":
        return "Toilet"
    if shop in ("convenience", "supermarket"):
        return "Minimarket"
    if amenity == "hospital":
        return "Hospital"
    if amenity in ("clinic", "doctors"):
        return "Clinic"
    if amenity == "pharmacy" or t.get("healthcare") == "pharmacy":
        return "Pharmacy"
    if amenity == "police":
        return "Police"
    if t.get("place"):
        return "Place"
    if tourism:
        return "Tourism"
    if t.get("healthcare"):
        return "Health"
    return "POI"


def centroid(geom):
    gtype, coords = geom.get("type"), geom.get("coordinates") or []
    if gtype == "Point":
        lon, lat = coords[:2]
        return lat, lon
    rings = []
    if gtype == "Polygon" and coords:
        rings = [coords[0]]
    elif gtype == "MultiPolygon" and coords:
        rings = [poly[0] for poly in coords if poly]
    if not rings:
        return None
    ring = max(rings, key=len)
    n = max(1, len(ring) - 1)  # last point duplicates the first
    lon = sum(p[0] for p in ring[:n]) / n
    lat = sum(p[1] for p in ring[:n]) / n
    return lat, lon


def main():
    pbf, out = sys.argv[1], sys.argv[2]
    db = sqlite3.connect(out)
    db.executescript("""
        DROP TABLE IF EXISTS poi;
        DROP TABLE IF EXISTS poi_fts;
        DROP TABLE IF EXISTS poi_rtree;
        CREATE TABLE poi(id INTEGER PRIMARY KEY, osm_type TEXT, osm_id INTEGER, lat REAL, lon REAL, name TEXT, category TEXT, extra TEXT);
        CREATE VIRTUAL TABLE poi_fts USING fts5(name, category, extra,
          content='poi', content_rowid='id', tokenize='unicode61 remove_diacritics 2');
        CREATE VIRTUAL TABLE poi_rtree USING rtree(id, minLat, maxLat, minLon, maxLon);
    """)
    exprs = ["nwr/amenity", "nwr/shop", "nwr/tourism", "nwr/place", "nwr/healthcare",
             "nwr/highway=rest_area,services", "nwr/craft"]
    with tempfile.TemporaryDirectory() as tmp:
        filtered = f"{tmp}/filtered.osm.pbf"
        subprocess.run(["osmium", "tags-filter", "--overwrite", pbf, *exprs, "-o", filtered], check=True)
        proc = subprocess.Popen(
            ["osmium", "export", filtered, "-f", "geojsonseq",
             "-x", "print_record_separator=false",
             "--geometry-types=point,polygon", "-u", "type_id"],
            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, bufsize=1)
        batch, count = [], 0
        for line in proc.stdout:
            line = line.strip().lstrip("\x1e")
            if not line:
                continue
            feat = json.loads(line)
            props = feat.get("properties") or {}
            name = props.get("name") or props.get("brand") or ""
            category = category_of(props)
            if not name and category not in CHIPS:
                continue
            c = centroid(feat.get("geometry") or {})
            if c is None:
                continue
            extra = " ".join([props.get("place", ""), props.get("addr:street", ""),
                              props.get("addr:city", ""), props.get("addr:full", "")]).strip()
            fid = feat.get("id") or ""
            osm_type, osm_id = (fid[:1], int(fid[1:])) if len(fid) > 1 and fid[1:].isdigit() else ("n", 0)
            batch.append((osm_type, osm_id, c[0], c[1], name, category, extra))
            if len(batch) >= 5000:
                db.executemany("INSERT INTO poi(osm_type,osm_id,lat,lon,name,category,extra) VALUES (?,?,?,?,?,?,?)", batch)
                count += len(batch)
                batch = []
        proc.wait()
        if proc.returncode != 0:
            raise SystemExit(f"osmium export failed rc={proc.returncode}")
        if batch:
            db.executemany("INSERT INTO poi(osm_type,osm_id,lat,lon,name,category,extra) VALUES (?,?,?,?,?,?,?)", batch)
            count += len(batch)
    db.executescript("""
        INSERT INTO poi_fts(rowid,name,category,extra) SELECT id,name,category,extra FROM poi;
        INSERT INTO poi_rtree(id,minLat,maxLat,minLon,maxLon) SELECT id,lat,lat,lon,lon FROM poi;
    """)
    db.commit()
    print(f"{count} POI rows -> {out}")


if __name__ == "__main__":
    main()
