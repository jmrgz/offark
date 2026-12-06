#!/usr/bin/env node
// Measures the size of a relief (terrain) extract of Mapterhorn's planet.pmtiles for a few boxes and zooms,
// WITHOUT downloading any tile: it reads the PMTiles v3 header, the root directory and only the leaf
// directories that hold tiles of the box (HTTP range requests), and adds up the lengths of the tiles an
// extract would keep (a tile repeated in the archive, e.g. the sea, is counted once, as `pmtiles extract`
// stores it once). Directory bytes of the extract are left out (< 1 %).
//
// Data: Mapterhorn (https://mapterhorn.com), terrarium-encoded elevation as 512 px WebP tiles, z0–12 in
// planet.pmtiles. Code BSD-3; data from open sources (Copernicus GLO-30 worldwide, national DEMs such as
// IGN/CNIG MDT02/MDT05 CC BY 4.0 in Spain): attribution list https://download.mapterhorn.com/attribution.json.
//
// Usage (PC with internet; nothing is written to the repo):
//   node tools/maps/measure-relief.mjs [--url <planet.pmtiles>] [--zooms 10,11,12] [name=W,S,E,N ...]
// Without boxes it measures the catalogue's small regions and two rural "Mi zona" squares (25 km radius).
import zlib from "node:zlib";

const args = process.argv.slice(2);
const opt = (k, d) => { const i = args.indexOf(k); return i >= 0 ? args[i + 1] : d; };
const URL_ = opt("--url", "https://download.mapterhorn.com/planet.pmtiles");
const zooms = opt("--zooms", "10,11,12").split(",").map(Number);
const boxes = args.filter((a) => /^[\w-]+=/.test(a)).map((a) => { const [n, b] = a.split("="); return [n, b.split(",").map(Number)]; });
if (!boxes.length) {
  // "Mi zona actual" (KitZone.around, 25 km): a square of ±25 km around the point.
  const around = (lat, lon, km = 25) => { const dLat = km / 111.32, dLon = km / (111.32 * Math.cos(lat * Math.PI / 180)); return [lon - dLon, lat - dLat, lon + dLon, lat + dLat]; };
  boxes.push(
    ["madrid-ciudad", [-3.80, 40.36, -3.60, 40.50]],
    ["comunidad-madrid", [-4.58, 39.88, -3.05, 41.17]],
    ["valencia-provincia", [-1.53, 38.69, 0.03, 40.22]],
    ["mi-zona-guadarrama-25km", around(40.79, -4.0)],
    ["mi-zona-picos-europa-25km", around(43.2, -4.85)],
    ["mi-zona-la-mancha-25km", around(39.0, -3.0)],
  );
}

let requests = 0, fetched = 0;
async function range(off, len) {
  for (let attempt = 0; ; attempt++) {
    try {
      const r = await fetch(URL_, { headers: { Range: `bytes=${off}-${off + len - 1}` } });
      if (r.status !== 206) throw new Error(`HTTP ${r.status}`);
      const b = Buffer.from(await r.arrayBuffer());
      if (b.length !== len) throw new Error(`short read ${b.length}/${len}`);
      requests++; fetched += len;
      return b;
    } catch (e) { if (attempt >= 4) throw e; await new Promise((s) => setTimeout(s, 1500 * (attempt + 1))); }
  }
}

const hb = await range(0, 127);
if (hb.toString("latin1", 0, 7) !== "PMTiles" || hb[7] !== 3) throw new Error("not PMTiles v3");
const u64 = (o) => Number(hb.readBigUInt64LE(o));
const H = { rootOff: u64(8), rootLen: u64(16), leafOff: u64(40), leafLen: u64(48), dataOff: u64(56), ic: hb[97], tc: hb[98], type: hb[99], minZ: hb[100], maxZ: hb[101], clustered: hb[96] };
const TYPES = { 1: "mvt", 2: "png", 3: "jpeg", 4: "webp", 5: "avif" };
console.error(`${URL_}: tiles ${TYPES[H.type] ?? H.type}, z${H.minZ}-${H.maxZ}, clustered ${H.clustered}, internal compression ${H.ic}, tile compression ${H.tc}`);
const decompress = (b) => (H.ic === 2 ? zlib.gunzipSync(b) : H.ic === 1 ? b : (() => { throw new Error(`compression ${H.ic}`); })());

function readDir(buf) {
  let p = 0;
  const v = () => { let r = 0, s = 1, b; do { b = buf[p++]; r += (b & 0x7f) * s; s *= 128; } while (b & 0x80); return r; };
  const n = v();
  const ids = new Array(n), rl = new Array(n), len = new Array(n), off = new Array(n);
  let last = 0;
  for (let i = 0; i < n; i++) { last += v(); ids[i] = last; }
  for (let i = 0; i < n; i++) rl[i] = v();
  for (let i = 0; i < n; i++) len[i] = v();
  for (let i = 0; i < n; i++) { const o = v(); off[i] = o === 0 && i > 0 ? off[i - 1] + len[i - 1] : o - 1; }
  return { n, ids, rl, len, off };
}

// Hilbert z/x/y -> tile id (spec v3)
function zxyToId(z, x, y) {
  let acc = 0; for (let t = 0; t < z; t++) acc += 4 ** t;
  const n = 2 ** z; let d = 0, xx = x, yy = y;
  for (let s = n / 2; s >= 1; s /= 2) {
    const rx = (xx & s) > 0 ? 1 : 0, ry = (yy & s) > 0 ? 1 : 0;
    d += s * s * ((3 * rx) ^ ry);
    if (ry === 0) { if (rx === 1) { xx = s - 1 - xx; yy = s - 1 - yy; } const t = xx; xx = yy; yy = t; }
  }
  return acc + d;
}
const lonX = (lon, z) => Math.min(2 ** z - 1, Math.max(0, Math.floor((lon + 180) / 360 * 2 ** z)));
const latY = (lat, z) => { const r = lat * Math.PI / 180; return Math.min(2 ** z - 1, Math.max(0, Math.floor((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * 2 ** z))); };

const root = readDir(decompress(await range(H.rootOff, H.rootLen)));
const leafCache = new Map();
async function leaf(off, len) {
  if (!leafCache.has(off)) leafCache.set(off, readDir(decompress(await range(H.leafOff + off, len))));
  return leafCache.get(off);
}
/** Entry (offset, length) of tile id, or null. */
async function find(id) {
  let d = root;
  for (let depth = 0; depth < 4; depth++) {
    let lo = 0, hi = d.n - 1, i = -1;
    while (lo <= hi) { const m = (lo + hi) >> 1; if (d.ids[m] <= id) { i = m; lo = m + 1; } else hi = m - 1; }
    if (i < 0) return null;
    if (d.rl[i] > 0) return id < d.ids[i] + d.rl[i] ? { off: d.off[i], len: d.len[i] } : null;
    d = await leaf(d.off[i], d.len[i]);
  }
  return null;
}

const rows = [];
for (const [name, b] of boxes) {
  const km2 = (b[2] - b[0]) * 111.32 * Math.cos((b[1] + b[3]) / 2 * Math.PI / 180) * (b[3] - b[1]) * 111.32;
  const seen = new Set(); let bytes = 0, tiles = 0;
  const byZoom = {};
  for (let z = 0; z <= Math.max(...zooms); z++) {
    const x0 = lonX(b[0], z), x1 = lonX(b[2], z), y0 = latY(b[3], z), y1 = latY(b[1], z);
    for (let x = x0; x <= x1; x++) for (let y = y0; y <= y1; y++) {
      const e = await find(zxyToId(z, x, y));
      if (!e) continue;
      tiles++;
      if (!seen.has(e.off)) { seen.add(e.off); bytes += e.len; }
    }
    if (zooms.includes(z)) byZoom[z] = { bytes, tiles };
  }
  rows.push({ name, km2: Math.round(km2), ...Object.fromEntries(Object.entries(byZoom).map(([z, v]) => [`z${z}_MB`, +(v.bytes / 1e6).toFixed(2)])), tilesMax: tiles });
  console.error(`${name}: ${Math.round(km2)} km² ` + Object.entries(byZoom).map(([z, v]) => `z0-${z}: ${(v.bytes / 1e6).toFixed(2)} MB (${v.tiles} tiles)`).join(", "));
}
console.log(JSON.stringify(rows, null, 1));
console.error(`${requests} range requests, ${(fetched / 1e6).toFixed(1)} MB of directories read`);
