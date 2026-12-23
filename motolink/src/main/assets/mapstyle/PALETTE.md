# RYDNEX map palette (shared HU + LINK)

One palette for both apps so the head unit (RYDNEX) and the phone companion
(RYDNEX LINK) draw the same map:

- Head unit canonical source: `data/styles/default/light/colors.mapcss` and
  `data/styles/default/dark/colors.mapcss` in this repository (the Organic
  Maps drape styles RYDNEX renders with today).
- LINK: `rydnex-light.json` / `rydnex-dark.json` in this folder are MapLibre
  styles (OpenFreeMap "liberty" layer structure over
  `tiles.openfreemap.org/planet` vector tiles) recoloured with the values
  below, taken verbatim from the canonical files.

Key values (light <- dark):

| Feature    | Light                  | Dark                   |
|------------|------------------------|------------------------|
| Background | `@background #F5F5F6`  | `@background #1A2A3E`  |
| Water      | `@water #8CD8EC`       | `@water #00102C`       |
| River      | `@river #9CD4E0`       | derived `#1D4E7A`      |
| Forest     | `@forest #D0F8E0`      | `@forest #103848`      |
| Farmland   | `@farmland #EFF5E6`    | `@farmland #18303E`    |
| Building   | `@building0 #E8E8EC`   | `@building0 #203C68`   |
| Trunk/mway | `@trunk0 #A9BDD1`      | `@trunk0 #5A7898`      |
| Secondary  | `@secondary0 #CDD8E1`  | `@secondary0 #405C7A`  |
| Residential| `@residential #D2DCE4` | `@residential #3C5874` |
| Road casing| `@bridge_casing #B4C2CF` | `@residential_tunnel_casing #14202E` |
| Label      | `@label_dark #3C4248`  | `@label_dark #ECF0F4`  |
| City label | `@city_label #2E3338`  | `@city_label #F0F4F8`  |
| Water label| `@water_label #2F7DA6`| derived `#6FB6D6`      |

Values marked "derived" have no direct counterpart in the OM palette (dark
river / dark label colours) and were picked to keep the same hue family at
readable contrast on the dark background. Everything else is copied by
variable name; when `colors.mapcss` changes, update the two JSON files here
to match.

Attribution: © OpenFreeMap © OpenStreetMap contributors.
