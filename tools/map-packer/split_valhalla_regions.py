#!/usr/bin/env python3
"""Split a built Valhalla tile tree into per-region .valhalla.tar packs.

Tile path encoding (valhalla GraphTile::FileSuffix): <level>/<groups>/<file>.gph
where concatenating the numeric groups yields the tileid (zero-padded per level).
Tileid = row * ncols + col, origin (-180,-90); sizes: L0=4deg/90col, L1=1deg/360col,
L2=0.25deg/1440col. A tile belongs to a region if its bbox intersects the region
bbox; ALL level-0 tiles are included in every pack (main highway skeleton).
Also writes <region>.manifest (relative .gph paths) used by Android's ref-counted
tile_dir installer, and includes index.bin in every pack.

Usage: split_valhalla_regions.py <tiles_dir> <regions.json> <out_dir> [region ...]
"""
import json, os, sys, tarfile

SIZES = {0: (4.0, 90), 1: (1.0, 360), 2: (0.25, 1440)}


def parse_tile(path):
    parts = path.split(os.sep)
    level = int(parts[0])
    groups = parts[1:-1] + [os.path.splitext(parts[-1])[0]]
    tileid = int("".join(groups))
    return level, tileid


def tile_bbox(level, tileid):
    size, ncols = SIZES[level]
    row, col = divmod(tileid, ncols)
    lon0 = -180.0 + col * size
    lat0 = -90.0 + row * size
    return lon0, lat0, lon0 + size, lat0 + size


def intersects(a, b):
    return a[0] <= b[2] and a[2] >= b[0] and a[1] <= b[3] and a[3] >= b[1]


def main():
    tiles_dir, regions_path, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
    only = sys.argv[4:]
    regions = json.load(open(regions_path))["regions"]
    if only:
        regions = {k: regions[k] for k in only}
    os.makedirs(out_dir, exist_ok=True)
    files = []
    for root, _dirs, names in os.walk(tiles_dir):
        for name in names:
            if name.endswith(".gph") or name == "index.bin":
                files.append(os.path.relpath(os.path.join(root, name), tiles_dir))
    parsed = {}
    for rel in files:
        if rel.endswith(".gph"):
            level, tileid = parse_tile(rel)
            parsed[rel] = (level, tile_bbox(level, tileid))
    for region, cfg in regions.items():
        bbox = cfg["bbox"]
        selected = []
        for rel, (level, tb) in parsed.items():
            if level == 0 or intersects(tb, bbox):
                selected.append(rel)
        tar_path = os.path.join(out_dir, f"{region}.valhalla.tar")
        with tarfile.open(tar_path, "w", format=tarfile.USTAR_FORMAT) as tar:
            for rel in ["index.bin"] + sorted(selected):
                src = os.path.join(tiles_dir, rel)
                if os.path.exists(src):
                    tar.add(src, arcname=rel)
        with open(os.path.join(out_dir, f"{region}.manifest"), "w") as f:
            f.write("\n".join(sorted(selected)) + "\n")
        total = sum(os.path.getsize(os.path.join(tiles_dir, r)) for r in selected)
        print(f"{region}: {len(selected)} tiles, {total / 1e6:.0f} MB -> {tar_path}")


if __name__ == "__main__":
    main()
