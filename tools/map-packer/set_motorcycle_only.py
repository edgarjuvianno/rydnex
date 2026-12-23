#!/usr/bin/env python3
"""Set mjolnir motorcycle-only diet in a valhalla_build_config JSON (in place)."""
import json, sys

path = sys.argv[1]
cfg = json.load(open(path))
cfg["mjolnir"].update({
    "include_driving": True,
    "include_pedestrian": False,
    "include_bicycle": False,
})
json.dump(cfg, open(path, "w"), indent=2)
print("motorcycle-only mjolnir set in", path)
