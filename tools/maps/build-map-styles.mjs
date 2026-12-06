#!/usr/bin/env node
// Builds the OFFLINE map styles, glyphs and sprites bundled in the Android app
// (app/composeApp/src/androidMain/assets/maps/). Run it again only to update the basemap style.
//
//   npm install --prefix <tmp> @protomaps/basemaps@5.7.2          # BSD-3-Clause
//   curl -L -o assets.zip https://github.com/protomaps/basemaps-assets/archive/refs/heads/main.zip
//   unzip assets.zip -d <tmp>                                      # fonts: OFL-1.1, sprites: MIT
//   node tools/maps/build-map-styles.mjs --basemaps <tmp>/node_modules/@protomaps/basemaps/dist/esm/index.js \
//        --assets <tmp>/basemaps-assets-main [--out app/composeApp/src/androidMain/assets/maps]
//
// Output (committed; the app build never touches the network):
//   styles/{light,dark,night}.json   style TEMPLATES: one vector source "protomaps" with url
//                                    "pmtiles://ZONE"; the app clones the layers once per installed
//                                    zone (app: org.offark.app.maps.MapStyle). Labels use "name:es";
//                                    the app swaps the language.
//   glyphs/<font>/<range>.pbf        only the Latin ranges (see RANGES) carry real glyphs: small APK.
//                                    Every OTHER range is an empty placeholder PBF (~40 bytes): MapLibre
//                                    Native does NOT skip a glyph range it cannot load, it leaves the whole
//                                    tile unrendered (seen with the world map: no roads/places in the tiles
//                                    that also hold Arabic/Tifinagh names). With an empty range the tile
//                                    renders and only those characters are missing.
//   sprites/{light,dark}[@2x].{json,png}   POI icons and road shields (night style uses none).
//
// "night" = red on black for night vision (matches the app's Night theme): derived from the dark
// flavour by luminance, no icons (sprites are colour images), brighter labels.
//
// "Lugares útiles" (maps M3, docs/BACKLOG.md F2): one extra symbol layer per POI_GROUPS entry at the
// end of each style, "offark-poi-<key>", over the basemap's own `pois` layer, hidden by default
// (`visibility: none`; the app switches them on). Their icon "offark-poi-<key>" is NOT in the sprite:
// the app draws it at run time (emoji on a rounded square; in noche roja, in shades of red).

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const args = process.argv.slice(2);
const opt = (n, d) => { const i = args.indexOf(n); return i >= 0 && args[i + 1] ? args[i + 1] : d; };
const here = path.dirname(fileURLToPath(import.meta.url));
const out = path.resolve(opt("--out", path.join(here, "..", "..", "app", "composeApp", "src", "androidMain", "assets", "maps")));
const assets = opt("--assets", null);
const basemapsPath = opt("--basemaps", null);

// Font stacks renamed without spaces (glyph URLs are percent-encoded; keep them trivial).
const FONTS = { "NotoSans-Regular": "Noto Sans Regular", "NotoSans-Medium": "Noto Sans Medium" };
// Basic Latin + Latin-1, Latin Extended-A, General Punctuation: Spanish, English and most of Europe.
// Other scripts (Cyrillic, Greek, Arabic…) are left out to keep the APK small: those characters are
// simply not drawn (empty placeholder ranges, see above). A full glyph pack on the USB drive is planned
// (docs/BACKLOG.md F1, M4).
const RANGES = ["0-255", "256-511", "8192-8447"];
// The basemaps style asks for this stack for Devanagari names; we ship no such font, so it is mapped
// to our Regular stack (whose Devanagari range is an empty placeholder).
const EXTRA_STACKS = { "Noto Sans Devanagari Regular v1": "NotoSans-Regular" };

/** Empty glyph PBF: glyphs { stacks { name = <stack>; range = "<a>-<b>" } } (no glyph entries). */
function emptyGlyphs(stack, range) {
  const str = (field, v) => { const b = Buffer.from(v, "utf8"); return Buffer.concat([Buffer.from([(field << 3) | 2, b.length]), b]); };
  const inner = Buffer.concat([str(1, stack), str(2, range)]);
  return Buffer.concat([Buffer.from([(1 << 3) | 2, inner.length]), inner]);
}

/** Writes the placeholder ranges (all 256 ranges of the BMP not in RANGES) for every font stack. */
function writePlaceholders() {
  let n = 0;
  for (const stack of Object.keys(FONTS)) {
    const dir = path.join(out, "glyphs", stack);
    fs.mkdirSync(dir, { recursive: true });
    for (let a = 0; a < 65536; a += 256) {
      const r = `${a}-${a + 255}`;
      if (RANGES.includes(r)) continue;
      fs.writeFileSync(path.join(dir, `${r}.pbf`), emptyGlyphs(stack, r));
      n++;
    }
  }
  console.log(`glyph placeholders: ${n} empty ranges`);
}

/** Style JSON text with the font stacks we do not ship replaced by ours. */
function patchStacks(json) {
  for (const [from, to] of Object.entries(EXTRA_STACKS)) json = json.split(JSON.stringify(from)).join(JSON.stringify(to));
  return json;
}

// --placeholders-only: refresh the placeholders and patch the committed styles, without the inputs.
if (args.includes("--placeholders-only")) {
  for (const n of ["light", "dark", "night"]) {
    const f = path.join(out, "styles", `${n}.json`);
    fs.writeFileSync(f, patchStacks(fs.readFileSync(f, "utf8")));
  }
  writePlaceholders();
  process.exit(0);
}
if (!assets || !basemapsPath) {
  console.error("usage: node tools/maps/build-map-styles.mjs --basemaps <.../@protomaps/basemaps/dist/esm/index.js> --assets <basemaps-assets dir> [--out <dir>]");
  process.exit(2);
}
const basemaps = await import(pathToFileURL(path.resolve(basemapsPath)).href);

const SPRITE_URL = "asset://maps/sprites/";
const GLYPHS_URL = "asset://maps/glyphs/{fontstack}/{range}.pbf";

// ---------------------------------------------------------------- colours
function parseColor(s) {
  let m = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(s);
  if (m) {
    let h = m[1];
    if (h.length === 3) h = [...h].map((c) => c + c).join("");
    return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16), 1];
  }
  m = /^rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)\s*(?:,\s*([\d.]+)\s*)?\)$/i.exec(s);
  if (m) return [+m[1], +m[2], +m[3], m[4] == null ? 1 : +m[4]];
  return null;
}
const hex = (v) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, "0");

/** Grey/colour -> red of the same perceived brightness (steeper curve: dark stays near black). */
function toNightRed(s) {
  const c = parseColor(s);
  if (!c) return s;
  const l = (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]) / 255;
  const r = 255 * Math.min(1, Math.pow(l, 1.3) * 2.4);
  const rgb = `#${hex(r)}${hex(r * 0.16)}${hex(r * 0.1)}`;
  return c[3] < 1 ? `rgba(${Math.round(r)}, ${Math.round(r * 0.16)}, ${Math.round(r * 0.1)}, ${c[3]})` : rgb;
}

function mapFlavor(f, fn) {
  const o = {};
  for (const [k, v] of Object.entries(f)) o[k] = typeof v === "string" ? fn(v) : v && typeof v === "object" ? mapFlavor(v, fn) : v;
  return o;
}

function nightFlavor() {
  const f = mapFlavor(basemaps.DARK, toNightRed);
  Object.assign(f, {
    background: "#000000",
    earth: "#140404",
    water: "#2a0806",
    buildings: "#1e0605",
    city_label: "#ff6b5e", city_label_halo: "#000000",
    subplace_label: "#d9544a", subplace_label_halo: "#000000",
    state_label: "#a8392f", state_label_halo: "#000000",
    country_label: "#d9544a",
    roads_label_major: "#d9544a", roads_label_major_halo: "#000000",
    roads_label_minor: "#a8392f", roads_label_minor_halo: "#000000",
    address_label: "#a8392f", address_label_halo: "#000000",
    ocean_label: "#a8392f",
    boundaries: "#8a2a22",
  });
  return f;
}

// ---------------------------------------------------------------- useful places (maps M3)
// Kinds of the Protomaps v4 `pois` layer. Keep in sync with PoiGroup in
// app/composeApp/src/commonMain/kotlin/org/offark/app/maps/poi/Poi.kt (PoiStyleSyncTest checks it).
// pharmacy, drinking_water, water_point, shelter and convenience only exist in z15 tiles.
// "fountain" is left out: the basemap does not say whether it is drinkable.
const POI_GROUPS = [
  { key: "health", kinds: ["hospital", "clinic", "doctors"], minzoom: 12 },
  { key: "pharmacy", kinds: ["pharmacy"], minzoom: 14 },
  { key: "water", kinds: ["drinking_water", "water_point"], minzoom: 14 },
  { key: "shelter", kinds: ["shelter", "alpine_hut", "wilderness_hut", "refugee_site", "hostel"], minzoom: 13 },
  { key: "emergency", kinds: ["fire_station", "police"], minzoom: 13 },
  { key: "fuel", kinds: ["fuel"], minzoom: 13 },
  { key: "food", kinds: ["supermarket", "convenience", "marketplace"], minzoom: 14 },
];
const POI_TEXT = {
  light: { text: "#1B1B1B", halo: "#FFFFFF" },
  dark: { text: "#E8EEF0", halo: "#0E1518" },
  night: { text: "#FF8A70", halo: "#000000" },
};

function poiLayers(name) {
  const c = POI_TEXT[name];
  return POI_GROUPS.map((g, i) => ({
    id: `offark-poi-${g.key}`,
    type: "symbol",
    source: "protomaps",
    "source-layer": "pois",
    minzoom: g.minzoom,
    filter: ["in", ["get", "kind"], ["literal", g.kinds]],
    layout: {
      visibility: "none",
      "icon-image": `offark-poi-${g.key}`,
      "icon-size": ["interpolate", ["linear"], ["zoom"], 12, 0.7, 16, 1],
      "icon-padding": 1,
      // Earlier groups win when icons collide (health first).
      "symbol-sort-key": i,
      // Names from z16 only, and never at the cost of an icon.
      "text-field": ["step", ["zoom"], "", 16, ["coalesce", ["get", "name:es"], ["get", "name"]]],
      "text-font": ["NotoSans-Medium"],
      "text-size": 11,
      "text-anchor": "top",
      "text-offset": [0, 1.2],
      "text-optional": true,
      "text-max-width": 8,
    },
    paint: { "text-color": c.text, "text-halo-color": c.halo, "text-halo-width": 1.5 },
  }));
}

// ---------------------------------------------------------------- style
function style(name, flavor, { sprite }) {
  const fl = { ...flavor, regular: "NotoSans-Regular", bold: "NotoSans-Medium", italic: "NotoSans-Regular" };
  let layers = basemaps.layers("protomaps", fl, { lang: "es" });
  if (!sprite) {
    // No sprite in the night style: drop icon-only layers and the icons of labelled ones.
    layers = layers.filter((l) => !["roads_oneway", "roads_shields"].includes(l.id));
    for (const l of layers) if (l.layout) { delete l.layout["icon-image"]; }
  }
  layers = layers.concat(poiLayers(name));
  const s = {
    version: 8,
    name: `OffArk ${name}`,
    metadata: { "offark:generator": "tools/maps/build-map-styles.mjs", "offark:basemaps": basemaps.VERSION ?? "5.7.2" },
    glyphs: GLYPHS_URL,
    sources: {
      protomaps: {
        type: "vector",
        url: "pmtiles://ZONE",
        attribution: "© OpenStreetMap contributors · Protomaps",
      },
    },
    layers,
  };
  if (sprite) s.sprite = SPRITE_URL + sprite;
  return s;
}

fs.mkdirSync(path.join(out, "styles"), { recursive: true });
const styles = {
  light: style("light", basemaps.LIGHT, { sprite: "light" }),
  dark: style("dark", basemaps.DARK, { sprite: "dark" }),
  night: style("night", nightFlavor(), { sprite: null }),
};
for (const [n, s] of Object.entries(styles)) {
  const f = path.join(out, "styles", `${n}.json`);
  fs.writeFileSync(f, patchStacks(JSON.stringify(s)));
  console.log(`style ${n}: ${s.layers.length} layers, ${(fs.statSync(f).size / 1024).toFixed(0)} KB`);
}

// ---------------------------------------------------------------- glyphs + sprites
let total = 0;
for (const [stack, src] of Object.entries(FONTS)) {
  const dir = path.join(out, "glyphs", stack);
  fs.mkdirSync(dir, { recursive: true });
  for (const r of RANGES) {
    fs.copyFileSync(path.join(assets, "fonts", src, `${r}.pbf`), path.join(dir, `${r}.pbf`));
    total += fs.statSync(path.join(dir, `${r}.pbf`)).size;
  }
}
writePlaceholders();
fs.copyFileSync(path.join(assets, "fonts", "OFL.txt"), path.join(out, "glyphs", "OFL.txt"));
console.log(`glyphs: ${Object.keys(FONTS).length} fonts x ${RANGES.length} ranges, ${(total / 1024).toFixed(0)} KB`);
fs.mkdirSync(path.join(out, "sprites"), { recursive: true });
for (const n of ["light", "dark"]) for (const sfx of ["", "@2x"]) for (const ext of ["json", "png"]) {
  fs.copyFileSync(path.join(assets, "sprites", "v4", `${n}${sfx}.${ext}`), path.join(out, "sprites", `${n}${sfx}.${ext}`));
}
console.log(`wrote ${out}`);
