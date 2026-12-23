#!/usr/bin/env bash
# Build world-base.pmtiles from the public OpenFreeMap planet snapshot WITHOUT
# downloading a planet PBF: go-pmtiles range-extracts only the requested bbox/zooms.
# Schema is Planetiler's default (same source-layers as jawa.pmtiles:
# water, transportation, boundary, place, ...).
#
# Usage: build_world_base.sh [bbox] [maxzoom]     defaults: 90.0,-13.0,144.0,9.0  8
# Env:   OPENFREEMAP_PLANET_URL to pin a specific snapshot.
# Output: tools/map-packer/work/world-base.pmtiles (copy to nav-engine assets to bundle).
set -euo pipefail
cd "$(dirname "$0")"
BBOX="${1:-90.0,-13.0,144.0,9.0}"
MAXZOOM="${2:-8}"
mkdir -p work
if [ -z "${OPENFREEMAP_PLANET_URL:-}" ]; then
  echo "== resolving latest OpenFreeMap planet snapshot"
  OPENFREEMAP_PLANET_URL="https://btrfs.openfreemap.com/$(curl -sS https://btrfs.openfreemap.com/files.txt \
    | grep "areas/planet/" | grep "tiles.pmtiles" | tail -1)"
fi
echo "== extract bbox=$BBOX maxzoom=$MAXZOOM from $OPENFREEMAP_PLANET_URL"
docker run --rm -v "$(pwd)/work:/data" protomaps/go-pmtiles extract \
  "$OPENFREEMAP_PLANET_URL" /data/world-base.pmtiles \
  --bbox="$BBOX" --maxzoom="$MAXZOOM"
ls -lh work/world-base.pmtiles
