#!/usr/bin/env node
// OffArk builder, maps step (PC, preparation only): cuts OpenStreetMap vector tiles for the chosen
// zones out of the Protomaps daily planet build and writes them to OffArk/maps/ on the drive.
// The phone then copies zones from the drive inside the app (USB -> phone, no PC, no internet).
//
//   node builder/make-maps.mjs <driveFolder> [--region <name>]... [--zone <name>=<W,S,E,N>[:maxzoom]]...
//        [--world] [--maxzoom 15] [--source latest|YYYYMMDD|<url or file>] [--pmtiles <path to pmtiles>]
//        [--dry-run] [--no-manifest] [--keep-old] [--relief]
//
// --relief (F5): also cut each zone's relief (elevation for hill shading and contour lines) from Mapterhorn's
// planet.pmtiles (terrarium WebP, z0–12; https://mapterhorn.com, open data with attribution, see
// docs/LICENCIAS_CATALOGO.md "Relieve") into OffArk/maps/<name>-relieve_<YYYY-MM-DD>.pmtiles (date = cut day).
// Zoom: 12 up to 60 000 km², 11 up to 400 000 km², 10 above (same rule as the app, ReliefData.zoomFor);
// no relief for the world map. Measured: Comunidad de Madrid z12 52 MB, España peninsular z10 147 MB.
//
// Needs the `pmtiles` CLI (go-pmtiles, BSD-3-Clause): https://github.com/protomaps/go-pmtiles/releases
// (or set PMTILES=<path>). `pmtiles extract` reads only the needed byte ranges of the ~130 GB
// planet over HTTP, so a city takes seconds and a country a few minutes.
//
// Output: OffArk/maps/<name>_<YYYY-MM-DD>.pmtiles (the date of the OSM data). Older dated copies of the
// same zone are deleted unless --keep-old. Then it runs make-manifest.mjs, which adds type "pmtiles"
// entries with bbox, minzoom, maxzoom, date, size, sha256 and licence ODbL-1.0.
// Map data © OpenStreetMap contributors (ODbL-1.0); tiles built by Protomaps (https://protomaps.com).

import fs from "node:fs";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { loadCatalog, resolveOffArkDir } from "./make-manifest.mjs";

const BUILDS = "https://build-metadata.protomaps.dev/builds.json";
const RELIEF_URL = "https://download.mapterhorn.com/planet.pmtiles";
const RELIEF_MAX_KM2 = 2_500_000;

/** Area of a bbox in km² (as KitSizes.areaKm2). */
export function areaKm2(b) {
  const mid = ((b[1] + b[3]) / 2) * Math.PI / 180;
  return Math.abs(b[2] - b[0]) * 111.32 * Math.max(Math.cos(mid), 0.01) * Math.abs(b[3] - b[1]) * 111.32;
}

/** Highest zoom of a zone's relief (as ReliefData.zoomFor in the app). */
export function reliefZoom(bbox) {
  const a = areaKm2(bbox);
  return a <= 60_000 ? 12 : a <= 400_000 ? 11 : 10;
}
const BUILD_URL = (key) => `https://build.protomaps.com/${key}`;

/** "madrid-ciudad=-3.8,40.36,-3.6,40.5:15" -> { name, bbox, maxzoom } */
export function parseZone(spec, defaultMaxzoom) {
  const m = /^([a-z0-9][a-z0-9_-]*)=(-?[\d.]+),(-?[\d.]+),(-?[\d.]+),(-?[\d.]+)(?::(\d+))?$/i.exec(spec.trim());
  if (!m) throw new Error(`bad --zone '${spec}': use name=W,S,E,N[:maxzoom]`);
  const bbox = m.slice(2, 6).map(Number);
  if (!(bbox[0] < bbox[2] && bbox[1] < bbox[3]) || bbox[0] < -180 || bbox[2] > 180 || bbox[1] < -90 || bbox[3] > 90)
    throw new Error(`bad bbox in '${spec}' (west,south,east,north)`);
  return { name: m[1].toLowerCase(), bbox, maxzoom: m[6] ? Number(m[6]) : defaultMaxzoom };
}

/** "20261117.pmtiles" -> "2026-11-17" */
export function buildDate(key) {
  const m = /(\d{4})(\d{2})(\d{2})/.exec(key);
  return m ? `${m[1]}-${m[2]}-${m[3]}` : new Date().toISOString().slice(0, 10);
}

async function latestBuild() {
  const r = await fetch(BUILDS);
  if (!r.ok) throw new Error(`cannot read ${BUILDS}: HTTP ${r.status}`);
  const builds = await r.json();
  const last = builds.filter((b) => /^\d{8}\.pmtiles$/.test(b.key)).sort((a, b) => a.key.localeCompare(b.key)).at(-1);
  if (!last) throw new Error("no Protomaps build found");
  return last.key;
}

function findPmtiles(explicit) {
  const cands = [explicit, process.env.PMTILES, "pmtiles", "pmtiles.exe"].filter(Boolean);
  for (const c of cands) {
    const r = spawnSync(c, ["version"], { encoding: "utf8" });
    if (r.status === 0) return c;
  }
  throw new Error("pmtiles CLI not found: download go-pmtiles (https://github.com/protomaps/go-pmtiles/releases) and pass --pmtiles <path> or set PMTILES");
}

async function main() {
  const args = process.argv.slice(2);
  const valued = new Set(["--region", "--zone", "--maxzoom", "--source", "--pmtiles", "--catalog", "--profile"]);
  const all = (n) => args.flatMap((a, i) => (a === n && args[i + 1] ? [args[i + 1]] : []));
  const opt = (n, d) => all(n).at(-1) ?? d;
  const flags = new Set(args.filter((a) => a.startsWith("--")));
  const positional = args.filter((a, i) => !a.startsWith("--") && !valued.has(args[i - 1]));
  if (!positional.length || flags.has("--help")) {
    console.log("usage: node builder/make-maps.mjs <driveFolder> [--region <name>]... [--zone name=W,S,E,N[:maxzoom]]... [--world] [--maxzoom 15] [--source latest|YYYYMMDD|url] [--pmtiles <exe>] [--dry-run] [--no-manifest] [--keep-old] [--relief]");
    process.exit(positional.length ? 0 : 2);
  }
  const here = path.dirname(fileURLToPath(import.meta.url));
  const catalogFile = path.resolve(opt("--catalog", path.join(here, "..", "catalog", "manifest.yaml")));
  const { regions } = loadCatalog(catalogFile);
  const maxzoom = Number(opt("--maxzoom", "15"));

  const zones = [];
  if (flags.has("--world")) zones.push(regions.find((r) => r.name === "mundo-basico") ?? { name: "mundo-basico", bbox: [-180, -85, 180, 85], maxzoom: 6 });
  for (const r of all("--region")) {
    const reg = regions.find((x) => x.name === r.toLowerCase());
    if (!reg) throw new Error(`unknown region '${r}'. Known: ${regions.map((x) => x.name).join(", ")} (or use --zone)`);
    zones.push({ ...reg, maxzoom: all("--maxzoom").length ? maxzoom : reg.maxzoom ?? maxzoom });
  }
  for (const z of all("--zone")) zones.push(parseZone(z, maxzoom));
  if (!zones.length) throw new Error("nothing to do: add --world, --region <name> or --zone name=W,S,E,N");

  const pm = findPmtiles(opt("--pmtiles", null));
  let source = opt("--source", "latest");
  let key;
  if (source === "latest") { key = await latestBuild(); source = BUILD_URL(key); }
  else if (/^\d{8}$/.test(source)) { key = `${source}.pmtiles`; source = BUILD_URL(key); }
  else key = path.basename(source);
  const date = buildDate(key);
  const dir = resolveOffArkDir(positional[0]);
  const mapsDir = path.join(dir, "maps");
  fs.mkdirSync(mapsDir, { recursive: true });
  console.log(`[make-maps] source ${source} (OSM data ${date})`);

  for (const z of zones) {
    const out = path.join(mapsDir, `${z.name}_${date}.pmtiles`);
    const a = ["extract", source, flags.has("--dry-run") ? path.join(mapsDir, ".dry-run.pmtiles") : out + ".part", `--maxzoom=${z.maxzoom}`];
    if (!(z.bbox[0] <= -179.9 && z.bbox[2] >= 179.9)) a.push(`--bbox=${z.bbox.join(",")}`);
    if (flags.has("--dry-run")) a.push("--dry-run");
    console.log(`[make-maps] ${z.name}: bbox ${z.bbox.join(",")} z0-${z.maxzoom}`);
    const r = spawnSync(pm, a, { encoding: "utf8" });
    const log = (r.stdout || "") + (r.stderr || "");
    const size = /archive size of ([\d.]+ \w+)/.exec(log)?.[1];
    if (r.status !== 0) { fs.rmSync(out + ".part", { force: true }); throw new Error(`pmtiles extract failed for ${z.name}:\n${log.slice(-800)}`); }
    if (flags.has("--dry-run")) { console.log(`  would be ${size ?? "?"}`); continue; }
    fs.renameSync(out + ".part", out);
    console.log(`  wrote ${path.relative(dir, out)} (${(fs.statSync(out).size / 1048576).toFixed(1)} MB)`);
    if (!flags.has("--keep-old")) {
      for (const f of fs.readdirSync(mapsDir)) {
        if (f !== path.basename(out) && new RegExp(`^${z.name}_\\d{4}-\\d{2}-\\d{2}\\.pmtiles$`).test(f)) {
          fs.rmSync(path.join(mapsDir, f)); console.log(`  removed old ${f}`);
        }
      }
    }
  }
  if (flags.has("--relief")) {
    const today = new Date().toISOString().slice(0, 10);
    for (const z of zones) {
      const world = z.bbox[0] <= -179.9 && z.bbox[2] >= 179.9;
      if (world || areaKm2(z.bbox) > RELIEF_MAX_KM2) { console.log(`[make-maps] ${z.name}: no relief (too big)`); continue; }
      const name = `${z.name}-relieve`;
      const out = path.join(mapsDir, `${name}_${today}.pmtiles`);
      const old = fs.readdirSync(mapsDir).filter((f) => new RegExp(`^${name}_\\d{4}-\\d{2}-\\d{2}\\.pmtiles$`).test(f));
      // Elevation hardly changes: an existing relief is kept (delete it to cut it again).
      if (old.length && !flags.has("--dry-run")) { console.log(`[make-maps] ${name}: already there (${old.at(-1)})`); continue; }
      const zoom = reliefZoom(z.bbox);
      const a = ["extract", RELIEF_URL, flags.has("--dry-run") ? path.join(mapsDir, ".dry-run.pmtiles") : out + ".part", `--maxzoom=${zoom}`, `--bbox=${z.bbox.join(",")}`];
      if (flags.has("--dry-run")) a.push("--dry-run");
      console.log(`[make-maps] ${name}: relief z0-${zoom} (Mapterhorn)`);
      const r = spawnSync(pm, a, { encoding: "utf8" });
      const log = (r.stdout || "") + (r.stderr || "");
      if (r.status !== 0) { fs.rmSync(out + ".part", { force: true }); throw new Error(`pmtiles extract failed for ${name}:
${log.slice(-800)}`); }
      if (flags.has("--dry-run")) { console.log(`  would be ${/archive size of ([\d.]+ \w+)/.exec(log)?.[1] ?? "?"}`); continue; }
      fs.renameSync(out + ".part", out);
      console.log(`  wrote ${path.relative(dir, out)} (${(fs.statSync(out).size / 1048576).toFixed(1)} MB)`);
    }
  }
  if (flags.has("--dry-run") || flags.has("--no-manifest")) return;
  const mm = path.join(here, "make-manifest.mjs");
  const margs = [mm, dir, ...(opt("--profile", null) ? ["--profile", opt("--profile")] : []), "--catalog", catalogFile];
  const r = spawnSync(process.execPath, margs, { stdio: "inherit" });
  process.exit(r.status ?? 1);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch((e) => { console.error(`[make-maps] ${e.message}`); process.exit(1); });
}
