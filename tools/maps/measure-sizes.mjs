#!/usr/bin/env node
// Measures the real size of the map extract of every place of files/maps/places.json (and the zoom the
// phone would cut it at), from the Protomaps planet build, WITHOUT downloading any tile: it reads only the
// PMTiles v3 directories (≈ 350 MB, by HTTP range requests, cached) and adds up the tile lengths.
//
// PMTiles v3 spec (public): https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md
//
// How (one pass over the 179 M directory entries, a few minutes):
//   - every entry is mapped to its tile (Hilbert id -> z/x/y) and its bytes are added to a grid per zoom:
//     the tile itself up to z12, its z12 parent above (z13–z15); entries per tile go to a z10 grid;
//   - the build is "clustered" (tile data written in tile-id order), so a tile whose offset points back to
//     data already written is a DUPLICATE (ocean, plain forest…): an extract stores it once, so it costs 0;
//   - a box at zoom Z is the sum, for z = 0..Z, of the tiles that intersect it (as `pmtiles extract --bbox`
//     picks them), a z12 cell counting by the share of its z>12 tiles inside the box; plus the directory
//     (DIR_BYTES per entry, the planet's average).
// Checked against `pmtiles extract --dry-run` (catalog/manifest.yaml, build 20261117): see README.
//
// Usage (PC with internet; nothing is downloaded into the repo):
//   node tools/maps/measure-sizes.mjs [--build 20261117] [--cache <dir>] [--places <places.json>] [--out tools/maps/sizes-measured.json]
//   then: node tools/maps/make-places.mjs <natural-earth-dir>   (reads sizes-measured.json)
// --build latest takes the newest build of https://build-metadata.protomaps.dev/builds.json.
// The cache (default: <os tmp>/offark-pmtiles) keeps the directories and the grids for re-runs.
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import zlib from "node:zlib";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "..", "..");
const args = process.argv.slice(2);
const opt = (k, d) => { const i = args.indexOf(k); return i >= 0 ? args[i + 1] : d; };
let build = opt("--build", "20261117");
const cache = path.resolve(opt("--cache", path.join(os.tmpdir(), "offark-pmtiles")));
const placesFile = path.resolve(opt("--places", path.join(repo, "app/composeApp/src/commonMain/composeResources/files/maps/places.json")));
const out = path.resolve(opt("--out", path.join(here, "sizes-measured.json")));
fs.mkdirSync(cache, { recursive: true });

if (build === "latest") {
  const list = await (await fetch("https://build-metadata.protomaps.dev/builds.json")).json();
  build = list.at(-1).key.replace(/\.pmtiles$/, "");
}
const URL_ = `https://build.protomaps.com/${build}.pmtiles`;
const meta = (await (await fetch("https://build-metadata.protomaps.dev/builds.json")).json()).find((b) => b.key === `${build}.pmtiles`) ?? {};

async function range(off, len) {
  for (let attempt = 0; ; attempt++) {
    try {
      const r = await fetch(URL_, { headers: { Range: `bytes=${off}-${off + len - 1}` } });
      if (r.status !== 206) throw new Error(`HTTP ${r.status}`);
      const b = Buffer.from(await r.arrayBuffer());
      if (b.length !== len) throw new Error(`short read ${b.length}/${len}`);
      return b;
    } catch (e) { if (attempt >= 4) throw e; await new Promise((s) => setTimeout(s, 2000 * (attempt + 1))); }
  }
}
async function cached(name, off, len) {
  const f = path.join(cache, `${build}.${name}`);
  if (fs.existsSync(f) && fs.statSync(f).size === len) return fs.readFileSync(f);
  console.error(`downloading ${name}: ${(len / 1e6).toFixed(1)} MB`);
  const parts = [];
  const CH = 32 * 1024 * 1024;
  for (let o = 0; o < len; o += CH) { parts.push(await range(off + o, Math.min(CH, len - o))); process.stderr.write("."); }
  process.stderr.write("\n");
  const b = Buffer.concat(parts);
  fs.writeFileSync(f, b);
  return b;
}

// ------------------------------------------------------------------ PMTiles v3
const hb = await cached("header", 0, 127);
const u64 = (o) => Number(hb.readBigUInt64LE(o));
const H = {
  rootOff: u64(8), rootLen: u64(16), leafOff: u64(40), leafLen: u64(48),
  entries: u64(80), contents: u64(88), clustered: hb[96], ic: hb[97], maxZoom: hb[101],
};
if (hb.toString("latin1", 0, 7) !== "PMTiles" || hb[7] !== 3) throw new Error("not PMTiles v3");
if (!H.clustered) throw new Error("archive is not clustered: duplicate detection would be wrong");
const decompress = (b) => (H.ic === 2 ? zlib.gunzipSync(b) : H.ic === 1 ? b : (() => { throw new Error(`compression ${H.ic}`); })());

function readDir(buf) {
  let p = 0;
  const v = () => { let r = 0, s = 1, b; do { b = buf[p++]; r += (b & 0x7f) * s; s *= 128; } while (b & 0x80); return r; };
  const n = v();
  const ids = new Float64Array(n), rl = new Uint32Array(n), len = new Uint32Array(n), off = new Float64Array(n);
  let last = 0;
  for (let i = 0; i < n; i++) { last += v(); ids[i] = last; }
  for (let i = 0; i < n; i++) rl[i] = v();
  for (let i = 0; i < n; i++) len[i] = v();
  for (let i = 0; i < n; i++) { const o = v(); off[i] = o === 0 && i > 0 ? off[i - 1] + len[i - 1] : o - 1; }
  return { n, ids, rl, len, off };
}

// Hilbert tile id -> z, x, y (spec v3)
const LEVEL_START = [0]; for (let z = 0; z < 16; z++) LEVEL_START.push(LEVEL_START[z] + 4 ** z);
function zxy(id) {
  let z = 0; while (LEVEL_START[z + 1] <= id) z++;
  let t = id - LEVEL_START[z], x = 0, y = 0;
  const n = 2 ** z;
  for (let s = 1; s < n; s *= 2) {
    const rx = 1 & (t / 2), ry = 1 & (t ^ rx);
    if (ry === 0) { if (rx === 1) { x = s - 1 - x; y = s - 1 - y; } const tmp = x; x = y; y = tmp; }
    x += s * rx; y += s * ry; t = Math.floor(t / 4);
  }
  return [z, x, y];
}

// ------------------------------------------------------------------ grids
const CELL = 12, CNT = 10, MAXZ = 15;
const cellLevel = (z) => Math.min(z, CELL), cntLevel = (z) => Math.min(z, CNT);
const gridFile = path.join(cache, `${build}.grids.bin`);
let bytes, counts;
const byteSize = (z) => 4 ** cellLevel(z), cntSize = (z) => 4 ** cntLevel(z);
const totalB = [...Array(MAXZ + 1).keys()].reduce((a, z) => a + byteSize(z), 0);
const totalC = [...Array(MAXZ + 1).keys()].reduce((a, z) => a + cntSize(z), 0);
if (fs.existsSync(gridFile)) {
  const b = fs.readFileSync(gridFile);
  bytes = new Float32Array(b.buffer, b.byteOffset, totalB);
  counts = new Uint32Array(b.buffer.slice(b.byteOffset + totalB * 4, b.byteOffset + totalB * 4 + totalC * 4));
} else {
  bytes = new Float32Array(totalB); counts = new Uint32Array(totalC);
  const bStart = [], cStart = [];
  for (let z = 0, a = 0, c = 0; z <= MAXZ; z++) { bStart.push(a); cStart.push(c); a += byteSize(z); c += cntSize(z); }
  const root = readDir(decompress(await cached("root", H.rootOff, H.rootLen)));
  const leaves = await cached("leaves", H.leafOff, H.leafLen);
  let nextNew = 0, seen = 0, dup = 0;
  const t0 = Date.now();
  const visit = (d) => {
    for (let i = 0; i < d.n; i++) {
      if (d.rl[i] === 0) { visit(readDir(decompress(leaves.subarray(d.off[i], d.off[i] + d.len[i])))); continue; }
      const [z, x, y] = zxy(d.ids[i]);
      seen++;
      let b = 0;
      if (d.off[i] >= nextNew) { b = d.len[i]; nextNew = d.off[i] + d.len[i]; } else dup++;
      const lb = cellLevel(z), sb = z - lb, lc = cntLevel(z), sc = z - lc;
      bytes[bStart[z] + (y >> sb) * 2 ** lb + (x >> sb)] += b;
      counts[cStart[z] + (y >> sc) * 2 ** lc + (x >> sc)] += 1;
      if (seen % 10_000_000 === 0) console.error(`  ${seen / 1e6} M entries, ${((Date.now() - t0) / 1000).toFixed(0)} s`);
    }
  };
  visit(root);
  console.error(`entries ${seen} (header ${H.entries}), duplicates ${dup}, unique ${seen - dup} (header contents ${H.contents})`);
  fs.writeFileSync(gridFile, Buffer.concat([Buffer.from(bytes.buffer), Buffer.from(counts.buffer)]));
}
const bStart = [], cStart = [];
for (let z = 0, a = 0, c = 0; z <= MAXZ; z++) { bStart.push(a); cStart.push(c); a += byteSize(z); c += cntSize(z); }

// ------------------------------------------------------------------ measuring a box
const DIR_BYTES = (H.rootLen + H.leafLen) / H.entries; // ≈ 2 bytes per entry
function tileRange(b, z) {
  const n = 2 ** z;
  const x = (lon) => Math.min(n - 1, Math.max(0, Math.floor(((lon + 180) / 360) * n)));
  const y = (lat) => {
    const l = (Math.min(85.0511, Math.max(-85.0511, lat)) * Math.PI) / 180;
    return Math.min(n - 1, Math.max(0, Math.floor(((1 - Math.log(Math.tan(l) + 1 / Math.cos(l)) / Math.PI) / 2) * n)));
  };
  return [x(b[0]), y(b[3]), x(b[2]), y(b[1])];
}
/** Sum over the tiles [x0..x1]×[y0..y1] at zoom z of a grid at level L (z >= L): cells weighted by their share. */
function sumGrid(arr, start, L, z, [x0, y0, x1, y1]) {
  const s = z - L, side = 2 ** s, n = 2 ** L;
  let t = 0;
  for (let cy = y0 >> s; cy <= y1 >> s; cy++) {
    const fy = (Math.min(y1, (cy + 1) * side - 1) - Math.max(y0, cy * side) + 1) / side;
    for (let cx = x0 >> s; cx <= x1 >> s; cx++) {
      const fx = (Math.min(x1, (cx + 1) * side - 1) - Math.max(x0, cx * side) + 1) / side;
      t += arr[start + cy * n + cx] * fx * fy;
    }
  }
  return t;
}
/** Bytes of the extract of [b] at zooms 0..z, per zoom. */
function measure(b) {
  const per = [];
  for (let z = 0; z <= MAXZ; z++) {
    const r = tileRange(b, z);
    per.push(sumGrid(bytes, bStart[z], cellLevel(z), z, r) + DIR_BYTES * sumGrid(counts, cStart[z], cntLevel(z), z, r));
  }
  return per;
}
const upTo = (per, z) => per.slice(0, z + 1).reduce((a, v) => a + v, 0);

// Same as KitSizes.phoneMaxZoom / tileCount in the app.
const PHONE_MAX_TILES = 80_000_000;
function tileCount(b, maxZoom) { let t = 0; for (let z = 0; z <= maxZoom; z++) { const [x0, y0, x1, y1] = tileRange(b, z); t += (x1 - x0 + 1) * (y1 - y0 + 1); } return t; }
function phoneMaxZoom(b) { let z = 15; while (z > 6 && tileCount(b, z) > PHONE_MAX_TILES) z--; return z; }

// ------------------------------------------------------------------ check against the dry-run sizes
const yaml = fs.readFileSync(path.join(repo, "catalog/manifest.yaml"), "utf8");
console.log(`build ${build} (${meta.version ?? "?"}), ${H.entries} entries, ${H.contents} unique tiles, directory ${DIR_BYTES.toFixed(2)} B/entry`);
console.log("check vs `pmtiles extract --dry-run` (catalog/manifest.yaml, build 20261117):");
for (const m of yaml.matchAll(/name:\s*([a-z0-9-]+),\s*title:\s*"[^"]*",\s*bbox:\s*\[([^\]]+)\],\s*maxzoom:\s*(\d+),\s*size_mb:\s*([\d.]+)/g)) {
  const b = m[2].split(",").map(Number), z = +m[3], real = +m[4];
  const est = upTo(measure(b), z) / 1e6;
  console.log(`  ${m[1].padEnd(22)} z${z}  dry-run ${String(real).padStart(7)} MB  measured ${est.toFixed(1).padStart(8)} MB  (${(((est - real) / real) * 100).toFixed(1)} %)`);
}

// ------------------------------------------------------------------ every place
const mb = (x) => { const m = x / 1e6; return m >= 100 ? Math.round(m) : Math.max(0.1, Math.round(m * 10) / 10); };
const doc = JSON.parse(fs.readFileSync(placesFile, "utf8"));
const res = {};
for (const r of doc.p) {
  const id = r[1], b = r.slice(4, 8);
  const per = measure(b);
  const z = phoneMaxZoom(b);
  const row = [mb(upTo(per, 15))];
  if (z < 15) row.push(z, mb(upTo(per, z)));
  res[id] = row;
}
// Size of each zoom level relative to the next one (whole world and the median country), for the app's fallback.
const world = measure([-180, -85, 180, 85]);
const ratios = [];
for (let z = 6; z < 15; z++) ratios.push(Math.round((upTo(world, z) / upTo(world, z + 1)) * 1000) / 1000);
const outDoc = {
  build, version: meta.version ?? null, measured: new Date().toISOString().slice(0, 10),
  method: "sum of tile lengths in the PMTiles directory (duplicates once) + directory, see tools/maps/measure-sizes.mjs",
  worldZoomRatios_z6_z14: ratios,
  mb: res,
};
fs.writeFileSync(out, JSON.stringify(outDoc).replace(/\],"/g, '],\n"') + "\n");
console.log(`${out}: ${Object.keys(res).length} places; world z0..z15 ${(upTo(world, 15) / 1e9).toFixed(1)} GB; ratios z(n)/z(n+1) for n=6..14: ${ratios.join(" ")}`);
