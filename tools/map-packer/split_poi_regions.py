#!/usr/bin/env python3
"""Split a full poi.db (with osm_id/osm_type) into per-region poi.db files by bbox.
Each output gets a fresh poi table (schema copied verbatim from source sqlite_master)
plus populated FTS5 + R-Tree indexes.
Usage: split_poi_regions.py <full.poi.db> <regions.json> <out_dir> [region ...]
"""
import json, os, sqlite3, sys


def main():
    full_path, regions_path, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
    only = sys.argv[4:]
    regions = json.load(open(regions_path))["regions"]
    if only:
        regions = {k: regions[k] for k in only}
    src = sqlite3.connect(full_path)
    poi_schema = src.execute(
        "SELECT sql FROM sqlite_master WHERE type='table' AND name='poi'").fetchone()[0]
    os.makedirs(out_dir, exist_ok=True)
    for region, cfg in regions.items():
        minlon, minlat, maxlon, maxlat = cfg["bbox"]
        out_path = os.path.join(out_dir, f"{region}.poi.db")
        if os.path.exists(out_path):
            os.remove(out_path)
        db = sqlite3.connect(out_path)
        db.executescript(poi_schema + """;
            CREATE VIRTUAL TABLE poi_fts USING fts5(name, category, extra,
              content='poi', content_rowid='id', tokenize='unicode61 remove_diacritics 2');
            CREATE VIRTUAL TABLE poi_rtree USING rtree(id, minLat, maxLat, minLon, maxLon);
        """)
        db.execute(f"ATTACH '{os.path.abspath(full_path)}' AS src")
        db.execute("""INSERT INTO poi(osm_type,osm_id,lat,lon,name,category,extra)
                      SELECT osm_type,osm_id,lat,lon,name,category,extra FROM src.poi
                      WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?""",
                   (minlat, maxlat, minlon, maxlon))
        db.commit()
        db.execute("DETACH src")
        db.executescript("""
            INSERT INTO poi_fts(rowid,name,category,extra) SELECT id,name,category,extra FROM poi;
            INSERT INTO poi_rtree(id,minLat,maxLat,minLon,maxLon) SELECT id,lat,lat,lon,lon FROM poi;
        """)
        db.commit()
        count = db.execute("SELECT count(*) FROM poi").fetchone()[0]
        db.close()
        print(f"{region}: {count} rows -> {out_path}")


if __name__ == "__main__":
    main()
