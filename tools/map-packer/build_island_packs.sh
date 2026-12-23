#!/usr/bin/env bash
# Superseded by build_pack.sh (Docker-based, OpenMapTiles v3). Kept as a stable entry point.
exec "$(dirname "$0")/build_pack.sh" "$@"
