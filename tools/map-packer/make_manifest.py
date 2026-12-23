#!/usr/bin/env python3
"""Generates the pack manifest for the in-app IslandPackManager.

Reads regions.json (9 Indonesian regions) and the built assets in out/, and writes
  out/latest.json      - live manifest (regions with all three assets get a `files` block)
  out/SHA256SUMS       - sha256sum-compatible list of every published asset
  <catalog>            - bundled fallback catalog (nav-engine/src/main/assets/regions_catalog.json)
Per region the three assets are <id>.pmtiles, <id>.valhalla.tar.zst and <id>.poi.db.zst.
"""
import hashlib, json, os, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out")
CATALOG = os.path.join(HERE, "..", "..", "nav-engine", "src", "main", "assets", "regions_catalog.json")
BASE_URL = os.environ.get("MAPS_BASE_URL", "https://github.com/edgarjuvianno/rydnex/releases/download/maps-latest")
NAMES = {
    "jawa-barat": "Jawa Barat", "jawa-tengah": "Jawa Tengah", "jawa-timur": "Jawa Timur",
    "bali-nusa": "Bali & Nusa Tenggara", "sumatera-selatan": "Sumatera Selatan", "sumatera-utara": "Sumatera Utara",
    "kalimantan": "Kalimantan", "sulawesi": "Sulawesi", "maluku-papua": "Maluku & Papua",
}


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    regions = json.load(open(os.path.join(HERE, "regions.json")))["regions"]
    out_regions, sums = {}, []
    for rid, meta in regions.items():
        entry = {"name": NAMES.get(rid, rid), "provinces": meta["provinces"], "bbox": meta["bbox"]}
        names = {"pmtiles": f"{rid}.pmtiles", "valhalla": f"{rid}.valhalla.tar.zst", "poi": f"{rid}.poi.db.zst"}
        unpacked = {"valhalla": f"{rid}.valhalla.tar", "poi": f"{rid}.poi.db"}
        if all(os.path.isfile(os.path.join(OUT, n)) for n in names.values()):
            files = {}
            for kind, n in names.items():
                p = os.path.join(OUT, n)
                files[kind] = {"name": n, "size": os.path.getsize(p), "sha256": sha256(p)}
                if kind in unpacked and os.path.isfile(os.path.join(OUT, unpacked[kind])):
                    files[kind]["unpacked_size"] = os.path.getsize(os.path.join(OUT, unpacked[kind]))
                sums.append(f"{files[kind]['sha256']}  {n}")
            entry["files"] = files
        out_regions[rid] = entry
    doc = {"version": int(time.time()), "base_url": BASE_URL, "regions": out_regions}
    with open(os.path.join(OUT, "latest.json"), "w") as f:
        json.dump(doc, f, indent=2)
    with open(os.path.join(OUT, "SHA256SUMS"), "w") as f:
        f.write("\n".join(sums) + "\n")
    os.makedirs(os.path.dirname(CATALOG), exist_ok=True)
    with open(CATALOG, "w") as f:
        json.dump(doc, f, indent=2)
    print(f"{len(out_regions)} regions, {sum(1 for r in out_regions.values() if 'files' in r)} published, {len(sums)} assets")


if __name__ == "__main__":
    sys.exit(main())
