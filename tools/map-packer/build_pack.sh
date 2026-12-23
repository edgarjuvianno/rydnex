#!/usr/bin/env bash
# RYDNEX multi-region pack builder (locked product decisions 2026-12-23):
#  * Motorcycle-only Valhalla (include_driving=true, pedestrian/bicycle=false)
#  * ONE build per source, then CUT per region - borders/ferries never severed:
#      PMTiles   : planetiler full -> go-pmtiles extract --bbox=<region>
#      Valhalla  : build_tiles once -> split_valhalla_regions.py (.gph subset + manifest,
#                  all level-0 tiles in every pack)
#      POI       : extract_poi_fts.py once (with osm_id) -> sqlite split by bbox
# Usage: build_pack.sh <source.osm.pbf> <region>[,<region>...]
#   e.g. build_pack.sh work/java-latest.osm.pbf jawa-barat,jawa-tengah,jawa-timur
# Host needs docker + python3 + sqlite3. Heavy docker jobs run SEQUENTIALLY (2GiB Docker VM).
set -euo pipefail
cd "$(dirname "$0")"
PBF="${1:?usage: build_pack.sh <source.osm.pbf> <region>[,<region>...]}"
IFS=',' read -ra REGIONS <<< "${2:?usage: build_pack.sh <source.osm.pbf> <region>[,<region>...]}"
mkdir -p work out
PBF_NAME="$(basename "$PBF")"

region_bbox() { python3 -c "import json,sys; print(','.join(str(v) for v in json.load(open('regions.json'))['regions'][sys.argv[1]]['bbox']))" "$1"; }

echo "== PMTiles: planetiler full (once, cached in work/full.pmtiles)"
if [ ! -f work/full.pmtiles ]; then
  docker run --rm -e JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:--Xmx2g}" \
    -v "$(pwd)/work:/data" ghcr.io/onthegomap/planetiler:latest \
    --osm-path=/data/$PBF_NAME --output=/data/full.pmtiles --force
fi
for region in "${REGIONS[@]}"; do
  echo "== PMTiles cut: $region $(region_bbox "$region")"
  docker run --rm -v "$(pwd)/work:/data" protomaps/go-pmtiles extract \
    /data/full.pmtiles /data/$region.pmtiles --bbox="$(region_bbox "$region")"
  cp "work/$region.pmtiles" out/
done

echo "== Valhalla: build_tiles once (motorcycle-only)"
cp set_motorcycle_only.py work/
docker run --rm --entrypoint bash -v "$(pwd)/work:/data" ghcr.io/valhalla/valhalla-scripted:latest -c "valhalla_build_config --mjolnir-tile-dir /data/valhalla_tiles_mc --mjolnir-tile-extract '' > /data/valhalla_mc.json && python3 /data/set_motorcycle_only.py /data/valhalla_mc.json && valhalla_build_tiles -c /data/valhalla_mc.json /data/$PBF_NAME"
echo "== Valhalla: split .gph subsets per region"
python3 split_valhalla_regions.py work/valhalla_tiles_mc regions.json out "${REGIONS[@]}"

echo "== POI: extract once (osm_id), then split per region"
docker run --rm -v "$(pwd):/pack" -w /pack python:3.12-slim \
  bash -c "apt-get update -qq >/dev/null 2>&1; apt-get install -y -qq osmium-tool >/dev/null 2>&1; \
           python3 extract_poi_fts.py work/$PBF_NAME work/full.poi.db"
python3 split_poi_regions.py work/full.poi.db regions.json out "${REGIONS[@]}"
rm -rf work/valhalla_tiles_mc
echo "done: out/<region>.{pmtiles,valhalla.tar,poi.db,manifest}"
ls -lh out
