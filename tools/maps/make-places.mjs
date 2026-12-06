#!/usr/bin/env node
// World list of "Descargar mapa" (tool:mapa?v=descargar) and of "Preparar Mi kit" -> Mapas:
// continents, "Todo el mundo", every country, the first-level regions of reasonably sized countries and
// the big cities, with Spanish and English names, a bounding box and the MEASURED size of its map extract.
//
// Source: Natural Earth 1:10m Cultural Vectors (https://www.naturalearthdata.com), PUBLIC DOMAIN
// ("No permission is needed to use Natural Earth. Crediting the authors is unnecessary."),
// GeoJSON copies from https://github.com/nvkelso/natural-earth-vector (geojson/):
//   ne_10m_admin_0_countries.geojson, ne_10m_admin_1_states_provinces.geojson, ne_10m_populated_places.geojson
// Only names, codes, populations and bounding boxes are kept: no geometry goes into the app.
//
// Usage (downloads go to a scratch folder OUTSIDE the repo):
//   mkdir /tmp/ne && cd /tmp/ne
//   for f in ne_10m_admin_0_countries ne_10m_admin_1_states_provinces ne_10m_populated_places; do
//     curl -fLO https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/$f.geojson; done
//   node tools/maps/make-places.mjs /tmp/ne [--out app/composeApp/src/commonMain/composeResources/files/maps/places.json]
//                                            [--sizes tools/maps/sizes-measured.json]
// After a change of names/boxes: run it, then tools/maps/measure-sizes.mjs (measures every place of the new
// file), then this again to take the measured sizes in (see tools/maps/README.md).
//
// Output (compact, read by org.offark.app.maps.Places):
//   { "v": 2, "src": "...", "build": "...", "p": [ [kind, id, nameEs, nameEn, w, s, e, n, parent, mb, q(, z, mbz)], ... ] }
//   kind: 0 whole world, 1 continent, 2 country, 3 region (admin-1 or a group of them), 4 city
//   nameEn: "" when equal to nameEs; parent: index of the country (-1 for world/continents/countries)
//   mb: size of the z15 extract in MB (decimal); q: 1 measured (tools/maps/measure-sizes.mjs), 0 model estimate;
//   z, mbz: only when the phone cuts the place with less detail (KitSizes.phoneMaxZoom < 15): that zoom and
//   the measured MB at it.
//
// The map regions of catalog/manifest.yaml (measured sizes) replace their match in the list, keeping their
// id and bbox, so the kit planner uses the measured size; the ones with no match are added as regions.
//
// Sizes: measured for every place (tools/maps/sizes-measured.json). The model below is only the FALLBACK for
// a place with no measurement (a new Natural Earth name before re-measuring): countries use a log-linear fit
// on the measured countries (box and land area, population, income group, continent; accuracy printed on
// each run), regions and cities the old model calibrated by their country's measured size.
// Old model: the Protomaps planet build is ≈ 140 GB at z15 (measured 139.5 GB, build 20261117). A country weighs LAND_B·km² + perCapita·people, where perCapita reflects how
// densely OpenStreetMap is mapped: by income group (Natural Earth INCOME_GRP; rich countries are mapped in
// much more detail), halved for the middle- and low-income countries of Asia and Africa, and a little more
// for Europe; everything is then scaled so that the whole world sums to PLANET_MB. A region gets its country's size by
// land share, a group the sum of its members, a city its square times twice its country's density (or 15 %
// of its people's weight, whichever is more), a
// continent the sum of the regions/countries whose centre lies inside its box.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "..", "..");
const args = process.argv.slice(2);
const srcDir = args.find((a, i) => !a.startsWith("--") && !["--out", "--sizes"].includes(args[i - 1]));
if (!srcDir) { console.error("usage: node tools/maps/make-places.mjs <natural-earth-geojson-dir> [--out file]"); process.exit(2); }
const outIdx = args.indexOf("--out");
const sizesIdx = args.indexOf("--sizes");
const sizesFile = path.resolve(sizesIdx >= 0 ? args[sizesIdx + 1] : path.join(here, "sizes-measured.json"));
const out = path.resolve(outIdx >= 0 ? args[outIdx + 1] : path.join(repo, "app/composeApp/src/commonMain/composeResources/files/maps/places.json"));

const PLANET_MB = 139_500;
const LAND_B = 150; // bytes per km² of land
const PER_CAPITA_INCOME = { "1": 50, "2": 25, "3": 12, "4": 6, "5": 4 };
function perCapita(p) {
  const g = String(p.INCOME_GRP ?? "").charAt(0);
  let v = PER_CAPITA_INCOME[g] ?? 10;
  if ((p.CONTINENT === "Asia" || p.CONTINENT === "Africa") && g >= "3") v /= 2;
  if (p.CONTINENT === "Europe") v *= 1.3;
  return v;
}
const ADMIN1_MAX = 60;        // countries with more first-level units than this only get their groups ("region")
const GROUPS_MAX = 40;
const CITY_POP = 500_000;     // plus every national capital

const read = (f) => JSON.parse(fs.readFileSync(path.join(srcDir, f), "utf8")).features;
const countries = read("ne_10m_admin_0_countries.geojson");
const admin1 = read("ne_10m_admin_1_states_provinces.geojson");
const places = read("ne_10m_populated_places.geojson");

// ------------------------------------------------------------------ geometry helpers
const R = 6371.0088;
const rad = (d) => (d * Math.PI) / 180;
function ringArea(ring) {
  let s = 0;
  for (let i = 0; i < ring.length - 1; i++) {
    const [l1, p1] = ring[i], [l2, p2] = ring[i + 1];
    s += rad(l2 - l1) * (2 + Math.sin(rad(p1)) + Math.sin(rad(p2)));
  }
  return Math.abs((s * R * R) / 2);
}
const polygonsOf = (g) => (!g ? [] : g.type === "Polygon" ? [g.coordinates] : g.type === "MultiPolygon" ? g.coordinates : []);
function polyInfo(poly) {
  let w = 180, s = 90, e = -180, n = -90;
  for (const [x, y] of poly[0]) { w = Math.min(w, x); e = Math.max(e, x); s = Math.min(s, y); n = Math.max(n, y); }
  const area = Math.max(0, ringArea(poly[0]) - poly.slice(1).reduce((a, h) => a + ringArea(h), 0));
  return { bbox: [w, s, e, n], area };
}
const union = (a, b) => [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])];
function gapDeg(a, b) {
  const dx = Math.max(0, Math.max(a[0], b[0]) - Math.min(a[2], b[2]));
  const dy = Math.max(0, Math.max(a[1], b[1]) - Math.min(a[3], b[3]));
  return Math.max(dx, dy);
}
/**
 * Main part of a (multi)polygon: polygons are grouped into clusters (closer than [gap] degrees); the cluster
 * with the most land wins. Overseas parts (French Guiana, the Canaries, Alaska) and the far side of the
 * antimeridian are left out of the box (they come as their own regions).
 */
function mainPart(geom, gap = 4) {
  const ps = polygonsOf(geom).map(polyInfo).filter((p) => p.area > 0).sort((a, b) => b.area - a.area);
  if (!ps.length) return null;
  const total = ps.reduce((a, p) => a + p.area, 0);
  const clusters = [];
  for (const p of ps) {
    const c = clusters.find((c) => gapDeg(c.bbox, p.bbox) <= gap);
    if (c) { c.bbox = union(c.bbox, p.bbox); c.area += p.area; } else clusters.push({ bbox: p.bbox, area: p.area });
  }
  // merge clusters that grew into each other
  for (let changed = true; changed;) {
    changed = false;
    for (let i = 0; i < clusters.length && !changed; i++) for (let j = i + 1; j < clusters.length && !changed; j++) {
      if (gapDeg(clusters[i].bbox, clusters[j].bbox) <= gap) {
        clusters[i].bbox = union(clusters[i].bbox, clusters[j].bbox); clusters[i].area += clusters[j].area; clusters.splice(j, 1); changed = true;
      }
    }
  }
  const best = clusters.sort((a, b) => b.area - a.area)[0];
  return { bbox: best.bbox, area: best.area, total };
}
const r2 = (x) => Math.round(x * 100) / 100;
function roundBox([w, s, e, n]) {
  const lo = (x) => Math.floor(x * 100 + 1e-6) / 100, hi = (x) => Math.ceil(x * 100 - 1e-6) / 100;
  return [Math.max(-180, lo(w)), Math.max(-85, lo(s)), Math.min(180, hi(e)), Math.min(85, hi(n))];
}
const centre = (b) => [(b[0] + b[2]) / 2, (b[1] + b[3]) / 2];
const inside = (b, [x, y]) => x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3];
function slug(s) {
  return s.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 40) || "zona";
}
const clean = (s) => (s ?? "").toString().replace(/\s+/g, " ").trim();

// ------------------------------------------------------------------ countries
const C = [];
for (const f of countries) {
  const p = f.properties;
  const part = mainPart(f.geometry);
  if (!part) continue;
  const a3 = p.ADM0_A3;
  const es = clean(p.NAME_ES) || clean(p.NAME), en = clean(p.NAME_EN) || clean(p.NAME);
  const raw = LAND_B * part.total + perCapita(p) * Math.max(0, p.POP_EST || 0);
  C.push({ a3, es, en, cont: p.CONTINENT, bbox: part.bbox, land: part.total, mainLand: part.area, raw, perCapita: perCapita(p), pop: Math.max(0, p.POP_EST || 0), grp: String(p.INCOME_GRP ?? "").charAt(0), units: [] });
}
const byA3 = new Map(C.map((c) => [c.a3, c]));

// ------------------------------------------------------------------ admin-1 and groups
const unitsBy = new Map();
for (const f of admin1) {
  const p = f.properties;
  const c = byA3.get(p.adm0_a3);
  if (!c) continue;
  const part = mainPart(f.geometry, 2);
  if (!part) continue;
  const es = clean(p.name_es) || clean(p.name), en = clean(p.name_en) || clean(p.name);
  if (!es) continue;
  const u = { es, en, region: clean(p.region), bbox: part.bbox, land: part.total };
  (unitsBy.get(c.a3) ?? unitsBy.set(c.a3, []).get(c.a3)).push(u);
}
// Plain names for some groups ("region" values in Natural Earth are terse or local).
const GROUP_NAMES = {
  "ESP:Valenciana": ["Comunidad Valenciana", "Valencian Community"],
  "ESP:Canary Is.": ["Canarias", "Canary Islands"],
  "ESP:Madrid": ["Comunidad de Madrid", "Community of Madrid"],
  "ESP:Foral de Navarra": ["Navarra", "Navarre"],
  "ESP:Murcia": ["Región de Murcia", "Region of Murcia"],
  "ESP:Islas Baleares": ["Islas Baleares", "Balearic Islands"],
  "ESP:Cataluña": ["Cataluña", "Catalonia"],
  "ESP:Andalucía": ["Andalucía", "Andalusia"],
  "ESP:País Vasco": ["País Vasco", "Basque Country"],
  "ESP:Castilla y León": ["Castilla y León", "Castile and León"],
  "ESP:Castilla-La Mancha": ["Castilla-La Mancha", "Castile-La Mancha"],
  "ESP:Aragón": ["Aragón", "Aragon"],
  "GBR:Greater London": ["Gran Londres", "Greater London"],
  "GBR:Northern Ireland": ["Irlanda del Norte", "Northern Ireland"],
};

// ------------------------------------------------------------------ catalogue regions (measured sizes)
const yaml = fs.readFileSync(path.join(repo, "catalog/manifest.yaml"), "utf8");
const catalog = [];
for (const m of yaml.matchAll(/^\s*-\s*\{\s*name:\s*([a-z0-9-]+),\s*title:\s*"([^"]*)",\s*bbox:\s*\[([^\]]+)\],\s*maxzoom:\s*(\d+)(?:,\s*size_mb:\s*([\d.]+))?/gm)) {
  catalog.push({ name: m[1], title: m[2], bbox: m[3].split(",").map(Number), maxzoom: +m[4], mb: m[5] ? +m[5] : null });
}
// catalogue name -> [kind, country, Spanish name in the list]
const CATALOG_MATCH = {
  "espana": [2, "ESP", "España"],
  "portugal": [2, "PRT", "Portugal"],
  "canarias": [3, "ESP", "Canarias"],
  "comunidad-madrid": [3, "ESP", "Madrid"],
  "barcelona-provincia": [3, "ESP", "Barcelona"],
  "valencia-provincia": [3, "ESP", "Valencia"],
  "madrid-ciudad": [4, "ESP", "Madrid"],
};

// ------------------------------------------------------------------ entries
const E = []; // { kind, id, es, en, bbox, parent, raw }
const ids = new Set();
function uid(base) { let id = base, k = 2; while (ids.has(id)) id = `${base}-${k++}`; ids.add(id); return id; }

const CONTINENTS = [
  ["europe", "Europa", "Europe", [-25, 34, 45, 72]],
  ["africa", "África", "Africa", [-26, -35.5, 52, 38]],
  ["asia", "Asia", "Asia", [25, -11, 180, 78]],
  ["north-america", "América del Norte y Central", "North and Central America", [-170, 5, -50, 75]],
  ["south-america", "América del Sur", "South America", [-82, -56, -34, 13]],
  ["oceania", "Oceanía", "Oceania", [110, -48, 180, 0]],
];
E.push({ kind: 0, id: uid("todo-el-mundo"), es: "Todo el mundo", en: "Whole world", bbox: [-180, -85, 180, 85], parent: -1 });
for (const [id, es, en, bbox] of CONTINENTS) E.push({ kind: 1, id: uid(id), es, en, bbox, parent: -1 });

for (const c of C.sort((a, b) => a.es.localeCompare(b.es, "es"))) {
  c.index = E.length;
  E.push({ kind: 2, id: uid(slug(c.en)), es: c.es, en: c.en, bbox: c.bbox, parent: -1, raw: c.raw * (c.mainLand / c.land), country: c });
}
const leafRaw = []; // [centre, raw] of the finest pieces, for continent sums
for (const c of C) {
  const units = unitsBy.get(c.a3) ?? [];
  const landSum = units.reduce((a, u) => a + u.land, 0) || 1;
  for (const u of units) u.raw = c.raw * (u.land / landSum);
  if (units.length) for (const u of units) leafRaw.push([centre(u.bbox), u.raw]); else leafRaw.push([centre(c.bbox), c.raw]);
  if (units.length < 2) continue;
  if (units.length <= ADMIN1_MAX) for (const u of units) {
    E.push({ kind: 3, id: uid(slug(`${c.en}-${u.en}`)), es: u.es, en: u.en, bbox: u.bbox, parent: c.index, raw: u.raw });
  }
  const groups = new Map();
  for (const u of units) if (u.region) (groups.get(u.region) ?? groups.set(u.region, []).get(u.region)).push(u);
  if (groups.size >= 2 && groups.size <= GROUPS_MAX) for (const [g, us] of groups) {
    if (us.length < 2 && units.length <= ADMIN1_MAX) continue; // same as its only unit
    const [es, en] = GROUP_NAMES[`${c.a3}:${g}`] ?? [g, g];
    const bbox = us.map((u) => u.bbox).reduce(union);
    if (bbox[2] - bbox[0] > 180) continue; // members on both sides of the antimeridian: a box around the world
    E.push({ kind: 3, id: uid(slug(`${c.en}-${en}`)), es, en, bbox, parent: c.index, raw: us.reduce((a, u) => a + u.raw, 0) });
  }
}
for (const f of [...places].sort((a, b) => (b.properties.POP_MAX || 0) - (a.properties.POP_MAX || 0))) {
  const p = f.properties;
  const capital = /Admin-0 capital/.test(p.FEATURECLA);
  if (!(p.POP_MAX >= CITY_POP || capital)) continue;
  const c = byA3.get(p.ADM0_A3) ?? byA3.get(p.SOV_A3);
  if (!c) continue;
  const [lon, lat] = f.geometry.coordinates;
  const km = p.POP_MAX >= 5e6 ? 35 : p.POP_MAX >= 1e6 ? 25 : 15;
  const dLat = km / 111.32, dLon = km / (111.32 * Math.max(0.05, Math.cos(rad(lat))));
  const bbox = [lon - dLon, Math.max(-85, lat - dLat), lon + dLon, Math.min(85, lat + dLat)];
  const es = clean(p.NAME_ES) || clean(p.NAME), en = clean(p.NAME_EN) || clean(p.NAME);
  const area = (2 * km) * (2 * km);
  const density = c.raw / Math.max(1, c.land);
  // Twice the country's density, or 15 % of what its people weigh (a big city in a large, empty country).
  const raw = Math.max(area * density * 2, 0.15 * c.perCapita * p.POP_MAX);
  E.push({ kind: 4, id: uid(slug(en)), es, en, bbox, parent: c.index, raw, pop: p.POP_MAX });
}

// Catalogue regions: replace the match (id, bbox, Spanish title from the catalogue) or add as a region.
for (const r of catalog) {
  if (r.bbox[0] <= -179.9 && r.bbox[2] >= 179.9) continue; // the basic world map is not a zone
  const m = CATALOG_MATCH[r.name];
  const e = m && E.find((x) => x.kind === m[0] && x.es === m[2] && (x.kind === 2 ? x.country.a3 === m[1] : E[x.parent]?.country?.a3 === m[1]));
  if (m && !e) throw new Error(`catalogue region ${r.name}: no match for ${m}`);
  if (e) {
    ids.delete(e.id); e.id = r.name; ids.add(r.name); e.bbox = r.bbox; e.es = r.title; e.cat = true;
  } else {
    const parent = E.findIndex((x) => x.kind === 2 && inside(x.bbox, centre(r.bbox)));
    E.push({ kind: 3, id: r.name, es: r.title, en: r.title, bbox: r.bbox, parent, raw: 0, cat: true, mb: r.mb });
  }
}

// ------------------------------------------------------------------ sizes
const rawWorld = leafRaw.reduce((a, [, v]) => a + v, 0);
const scale = PLANET_MB / rawWorld; // raw bytes -> MB, so that the world is PLANET_MB
for (const e of E) {
  if (e.kind === 0) e.mb = PLANET_MB;
  else if (e.kind === 1) e.mb = leafRaw.filter(([c]) => inside(e.bbox, c)).reduce((a, [, v]) => a + v, 0) * scale;
  else if (e.mb == null) e.mb = e.raw * scale;
  const cat = e.cat && catalog.find((r) => r.name === e.id);
  if (cat && cat.mb != null) e.mb = cat.mb;
}

// ------------------------------------------------------------------ measured sizes + fallback model
const measured = fs.existsSync(sizesFile) ? JSON.parse(fs.readFileSync(sizesFile, "utf8")) : null;
if (!measured) console.warn(`WARNING: no ${sizesFile}: model estimates only`);
const M = measured?.mb ?? {};
const km2 = (b) => Math.abs(b[2] - b[0]) * 111.32 * Math.max(0.01, Math.cos(rad((b[1] + b[3]) / 2))) * Math.abs(b[3] - b[1]) * 111.32;
const boxOf = (e) => (e.cat ? e.bbox : roundBox(e.bbox)); // the box written (and measured)
const CONTS = ["Europe", "Asia", "Africa", "Oceania", "South America"];
/** Country features: ln box km², ln land km², ln people, income group, continent. */
function feats(e) {
  const c = e.country;
  return [1, Math.log(km2(boxOf(e)) + 1), Math.log(c.mainLand + 1), Math.log(c.pop + 1),
    ...["1", "2", "3", "4"].map((g) => (c.grp === g ? 1 : 0)), ...CONTS.map((k) => (c.cont === k ? 1 : 0))];
}
/** Ridge least squares (no penalty on the intercept): returns the coefficients. */
function fit(X, y, lambda = 0.5) {
  const k = X[0].length, A = Array.from({ length: k }, () => new Array(k + 1).fill(0));
  X.forEach((x, n) => { for (let i = 0; i < k; i++) { for (let j = 0; j < k; j++) A[i][j] += x[i] * x[j]; A[i][k] += x[i] * y[n]; } });
  for (let i = 1; i < k; i++) A[i][i] += lambda;
  for (let i = 0; i < k; i++) { // Gauss-Jordan
    let p = i; for (let r = i + 1; r < k; r++) if (Math.abs(A[r][i]) > Math.abs(A[p][i])) p = r;
    [A[i], A[p]] = [A[p], A[i]];
    for (let r = 0; r < k; r++) if (r !== i) { const f = A[r][i] / A[i][i]; for (let c = i; c <= k; c++) A[r][c] -= f * A[i][c]; }
  }
  return A.map((row, i) => row[k] / row[i]);
}
const dot = (a, b) => a.reduce((t, v, i) => t + v * b[i], 0);
const stats = (errs) => { // errs: ln(estimate / measured)
  const a = errs.map(Math.abs).sort((x, y) => x - y), q = (p) => Math.exp(a[Math.floor(p * (a.length - 1))]);
  return `n ${a.length}: median ×${q(0.5).toFixed(2)}, 90 % within ×${q(0.9).toFixed(2)}, ${Math.round((a.filter((x) => x <= Math.log(1.5)).length / a.length) * 100)} % within ±50 %`;
};
const measuredCountries = E.filter((e) => e.kind === 2 && M[e.id]);
let beta = null;
if (measuredCountries.length >= 30) {
  const X = measuredCountries.map(feats), y = measuredCountries.map((e) => Math.log(M[e.id][0]));
  beta = fit(X, y);
  // leave-one-out: how good the fallback is for a country that was not measured
  const loo = measuredCountries.map((e, n) => dot(fit(X.filter((_, i) => i !== n), y.filter((_, i) => i !== n)), X[n]) - y[n]);
  const oldErr = measuredCountries.filter((e) => !e.cat).map((e) => Math.log(e.mb / M[e.id][0]));
  console.log(`fallback model, countries (leave-one-out) ${stats(loo)}`);
  console.log(`old model (before measuring), countries     ${stats(oldErr)}`);
}
// Countries: measured, else the fit. Regions and cities: measured, else the old model × their country's
// correction (measured / old model). World and continents: measured, else the old sums.
const oldMb = new Map(E.map((e) => [e, e.mb]));
for (const e of E) if (e.kind === 2 && !M[e.id] && !e.cat && beta) e.mb = Math.exp(dot(beta, feats(e)));
const corr = (c) => (M[c.id] ? M[c.id][0] : c.mb) / oldMb.get(c);
const childErr = [];
for (const e of E) {
  const c = E[e.parent];
  if (!c || e.cat || (e.kind !== 3 && e.kind !== 4)) continue;
  const est = oldMb.get(e) * corr(c);
  if (M[e.id]) childErr.push(Math.log(est / M[e.id][0]));
  e.mb = est;
}
if (childErr.length) console.log(`fallback model, regions and cities         ${stats(childErr)}`);
for (const e of E) {
  const m = M[e.id];
  if (e.cat) e.q = 1; // dry-run size of the catalogue (the measurement agrees within a few %)
  if (!m) continue;
  if (!e.cat) e.mb = m[0];
  e.q = 1;
  if (m.length >= 3) { e.z = m[1]; e.mbz = m[2]; }
}

// ------------------------------------------------------------------ write
const mb = (x) => (x >= 100 ? Math.round(x) : Math.max(0.1, Math.round(x * 10) / 10));
const rows = E.map((e) => [e.kind, e.id, e.es, e.en === e.es ? "" : e.en, ...boxOf(e), e.parent, mb(e.mb), e.q ? 1 : 0, ...(e.z != null ? [e.z, mb(e.mbz)] : [])]);
for (const r of rows) if (!/^[a-z0-9][a-z0-9_-]*$/.test(r[1])) throw new Error(`bad id ${r[1]}`);
const src = "Natural Earth 1:10m (public domain), naturalearthdata.com; sizes: " +
  (measured ? `measured on the Protomaps build ${measured.build} (${measured.version}) on ${measured.measured}, see tools/maps/measure-sizes.mjs` : "estimates, see tools/maps/make-places.mjs");
const doc = { v: 2, src, build: measured?.build ?? null, p: rows };
fs.mkdirSync(path.dirname(out), { recursive: true });
const text = JSON.stringify(doc).replace(/\],\[/g, "],\n[");
fs.writeFileSync(out, text + "\n");
const count = (k) => rows.filter((r) => r[0] === k).length;
console.log(`${out}: ${rows.length} places (${count(1)} continents, ${count(2)} countries, ${count(3)} regions, ${count(4)} cities), ${rows.filter((r) => r[10]).length} measured, ${(text.length / 1024).toFixed(0)} KB`);
for (const id of ["todo-el-mundo", "europe", "asia", "africa", "north-america", "south-america", "oceania", "espana", "portugal", "france", "germany", "russia", "united-states-of-america", "japan", "china", "india", "mexico", "brazil", "nigeria", "comunidad-madrid", "madrid-ciudad", "paris", "mexico-city"]) {
  const r = rows.find((x) => x[1] === id); if (r) console.log(`  ${id}: ${r[9]} MB${r[11] != null ? ` (z${r[11]}: ${r[12]} MB)` : ""}  [${r.slice(4, 8)}]`);
}
