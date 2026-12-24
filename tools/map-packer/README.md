# RYDNEX Offline Map Pack Pipeline (`tools/map-packer`)

This directory builds offline map, routing, and POI search packs for **RYDNEX Standalone (`v3.0.0`)** from OpenStreetMap `.osm.pbf` extracts.

---

## 1. Overview & 9 Indonesian Regions

The pipeline follows a **build once, cut per region** architecture:
- Vector tiles (`Planetiler`), routing graph (`valhalla_build_tiles`, motorcycle-only), and POI database (`extract_poi_fts.py`) are each built **once** from a single `.osm.pbf` source.
- Outputs are then sliced by bounding box across **9 Indonesian regions** (`regions.json`), keeping all Valhalla level-0 highway/ferry tiles in every pack so cross-province roads and inter-island ferries (such as Merak–Bakauheni and Ketapang–Gilimanuk) are never severed.

Each published region consists of **3 files**:
1. `<id>.pmtiles` — MapLibre offline vector tiles
2. `<id>.valhalla.tar.zst` — Zstd-compressed uncompressed-USTAR Valhalla tile tree (extracted to `tile_dir` on device)
3. `<id>.poi.db.zst` — Zstd-compressed SQLite `3.55.0` database (`FTS5` + `R*Tree`)

### Region Catalog (`regions.json`)
| Region ID | Name | Provinces Covered |
| :--- | :--- | :--- |
| `jawa-barat` | Jawa Barat | Banten, DKI Jakarta, Jawa Barat |
| `jawa-tengah` | Jawa Tengah | Jawa Tengah, DI Yogyakarta |
| `jawa-timur` | Jawa Timur | Jawa Timur, Madura |
| `bali-nusa` | Bali & Nusa Tenggara | Bali, NTB, NTT |
| `sumatera-selatan` | Sumatera Selatan | Lampung, Sumatera Selatan, Bengkulu, Jambi, Kep. Bangka Belitung |
| `sumatera-utara` | Sumatera Utara | Sumatera Utara, Aceh, Sumatera Barat, Riau, Kep. Riau |
| `kalimantan` | Kalimantan | Kalimantan Barat, Tengah, Selatan, Timur, Utara |
| `sulawesi` | Sulawesi | Sulawesi Utara, Gorontalo, Tengah, Barat, Selatan, Tenggara |
| `maluku-papua` | Maluku & Papua | Maluku, Maluku Utara, Papua, Papua Barat, Selatan, Tengah, Pegunungan, Barat Daya |

---

## 2. Prerequisites

- **Docker Desktop** running (allocate at least **4–6 GB RAM** to Docker VM for full Indonesia; **2 GB RAM** is sufficient for Jawa-only)
- `python3`, `sqlite3`, `curl`
- `zstd` (`brew install zstd` on macOS)

---

## 3. Full Indonesia Build (All 9 Regions)

Run all steps sequentially from `tools/map-packer/`:

```bash
cd tools/map-packer
mkdir -p work out

# 1. Clear cached full outputs if switching .osm.pbf source
rm -f work/full.pmtiles work/full.poi.db

# 2. Download latest Indonesia extract from Geofabrik
curl -L -o work/indonesia-latest.osm.pbf \
  https://download.geofabrik.de/asia/indonesia-latest.osm.pbf

# 3. Build & split PMTiles, Valhalla tiles, and POI databases for all 9 regions
JAVA_TOOL_OPTIONS="-Xmx4g" bash build_pack.sh work/indonesia-latest.osm.pbf \
  jawa-barat,jawa-tengah,jawa-timur,bali-nusa,sumatera-selatan,sumatera-utara,kalimantan,sulawesi,maluku-papua

# 4. Compress .valhalla.tar and .poi.db to .zst for distribution
for f in out/*.valhalla.tar out/*.poi.db; do
  zstd -9 -T0 -f "$f" -o "$f.zst"
done

# 5. Generate out/latest.json, out/SHA256SUMS, and update bundled catalog
python3 make_manifest.py
```

`make_manifest.py` writes:
- `out/latest.json` — Live manifest consumed by `IslandPackManager`
- `out/SHA256SUMS` — Checksums for all published assets
- `../../nav-engine/src/main/assets/regions_catalog.json` — Bundled offline fallback catalog

---

## 4. Subset / Fast Build (e.g. Pulau Jawa 3 Regions)

For faster iteration or testing on Pulau Jawa only:

```bash
cd tools/map-packer
mkdir -p work out
rm -f work/full.pmtiles work/full.poi.db

curl -L -o work/java-latest.osm.pbf \
  https://download.geofabrik.de/asia/indonesia/java-latest.osm.pbf

JAVA_TOOL_OPTIONS="-Xmx2g" bash build_pack.sh work/java-latest.osm.pbf \
  jawa-barat,jawa-tengah,jawa-timur

for f in out/*.valhalla.tar out/*.poi.db; do
  zstd -9 -T0 -f "$f" -o "$f.zst"
done

python3 make_manifest.py
```

---

## 5. Publishing & Updating Maps on GitHub Releases (`maps-latest`)

RYDNEX fetches map packs from the rolling **`maps-latest`** release on `github.com/edgarjuvianno/rydnex` by default.

### 5.1 Initial Publish (`maps-latest` GitHub Release)

1. Create a GitHub Release with tag **`maps-latest`** (must use a hyphen, separate from app release tags such as `v3.0.0`).
2. Upload **only** these files from `out/`:
   - `latest.json`
   - `SHA256SUMS`
   - `*.pmtiles`
   - `*.valhalla.tar.zst`
   - `*.poi.db.zst`
   > **Important:** Do **not** upload raw uncompressed `*.valhalla.tar`, `*.poi.db`, or `*.manifest` files to the release.
3. **CRITICAL GitHub Releases Rule:** When publishing or editing `maps-latest`, **UNCHECK `"Set as the latest release"`** (or check `"Set as a pre-release"`).
   - **Why:** `MotoUpdater` queries `/releases/latest` expecting the latest app APK release (`v3.0.0+`). Meanwhile, `IslandPackManager` fetches `.../releases/download/maps-latest/latest.json` directly by tag URL, which works regardless of the `"Latest"` badge or pre-release status.

### 5.2 Updating / Regenerating Maps Later (Rolling `maps-latest` Tag)

Do **not** create a new tag (`maps-v2`, `maps-2027`, etc.) and no app APK rebuild is required — keep reusing the exact same **`maps-latest`** rolling release.

1. **Regenerate packs & manifest:**
   ```bash
   cd tools/map-packer
   rm -f work/full.pmtiles work/full.poi.db
   curl -L -o work/indonesia-latest.osm.pbf \
     https://download.geofabrik.de/asia/indonesia-latest.osm.pbf
   JAVA_TOOL_OPTIONS="-Xmx4g" bash build_pack.sh work/indonesia-latest.osm.pbf \
     jawa-barat,jawa-tengah,jawa-timur,bali-nusa,sumatera-selatan,sumatera-utara,kalimantan,sulawesi,maluku-papua
   for f in out/*.valhalla.tar out/*.poi.db; do
     zstd -9 -T0 -f "$f" -o "$f.zst"
   done
   python3 make_manifest.py
   ```
   `make_manifest.py` writes a new Unix timestamp `"version"` and updated `"sha256"` hashes into `out/latest.json`.
2. **Overwrite assets on the existing `maps-latest` release:**
   - **GitHub CLI (`gh`) one-liner (recommended):**
     ```bash
     cd tools/map-packer
     gh release upload maps-latest --clobber \
       out/latest.json out/SHA256SUMS \
       out/*.pmtiles out/*.valhalla.tar.zst out/*.poi.db.zst
     ```
   - **GitHub Web UI:** Edit the `maps-latest` release -> remove replaced assets -> upload the new files from `out/` -> keep **`"Set as the latest release"` unchecked** -> click **Update release**.
3. **How devices react automatically:** `MotoMapsUpdater` / `IslandPackManager` compares `latest.json` `sha256` hashes against each region's `.installed.json`, surfaces an **Update** action (or auto-updates over Wi-Fi) only for changed regions, downloads with HTTP Range resume, verifies `SHA-256`, streams `.zst` decompression (64 KB buffers), and swaps files atomically via `AtomicPackInstaller` (`nativeClose()` mmap guard).

### 5.3 Custom Mirror / Self-Hosting

- Set `MAPS_BASE_URL` when generating the manifest:
  ```bash
  MAPS_BASE_URL="https://your-cdn.example.com/rydnex-maps" python3 make_manifest.py
  ```
- Point the Android build to your custom `latest.json` URL:
  ```bash
  ./gradlew :app:assembleNorootRelease -PmotoMapsLatest="https://your-cdn.example.com/rydnex-maps/latest.json"
  ```

---

## 6. Refreshing Bundled Assets (Rarely Needed)

### World Basemap (`world-base.pmtiles`, Zoom `0–8`)
Range-extracts zoom `0–8` from the latest OpenFreeMap planet snapshot without downloading a planet PBF:
```bash
cd tools/map-packer
bash build_world_base.sh
cp work/world-base.pmtiles ../../nav-engine/src/main/assets/world-base.pmtiles
```

### Offline SDF Font Glyphs (`0-255.pbf`, `256-511.pbf`, `8192-8447.pbf`)
Regenerates MapLibre SDF glyph PBFs from `motolink/src/main/assets/fonts/RobotoCondensed.ttf` using FreeType:
```bash
python3 tools/generate_glyphs.py
```
Outputs are written directly to `nav-engine/src/main/assets/fonts/Roboto Medium/`.

---

## 7. Troubleshooting

- **Docker OOM Kill (`Exit 137`):** Increase Docker Desktop VM memory (`>= 4 GB` for Indonesia, `>= 2 GB` for Jawa) and adjust `JAVA_TOOL_OPTIONS="-Xmx2g"` or `"-Xmx4g"`. Never run Planetiler, Valhalla, and POI extraction containers in parallel; `build_pack.sh` runs them sequentially by design.
- **Stale Cached Tiles After Changing `.osm.pbf`:** `build_pack.sh` reuses `work/full.pmtiles` if it already exists. Always run `rm -f work/full.pmtiles work/full.poi.db` before building from a new `.osm.pbf` file.
