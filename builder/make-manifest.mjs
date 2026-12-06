#!/usr/bin/env node
// OffArk builder, step 1: writes OffArk/offark-manifest.json for a drive that is already filled.
//
//   node builder/make-manifest.mjs <driveFolder> [--profile <name>] [--no-hash] [--catalog <yaml>]
//                                                [--label OFFARK] [--dry-run]
//
// <driveFolder> is the OffArk/ folder itself or the drive root that contains it.
// It scans zim/ maps/ ai/ apk/ docs/ lang/ translate/ critical/ (also the plural aliases zims/ and apks/),
// matches every file against catalog/manifest.yaml, computes SHA-256 (streamed, any size;
// cached in OffArk/.offark-hashcache.json by path+size+mtime) and writes the manifest
// atomically. Format: catalog/offark-manifest.schema.json. Design: docs/DISENO_PENDRIVE.md.
//
// APKs: if the Android SDK build-tools are found (ANDROID_HOME, ANDROID_SDK_ROOT or
// %LOCALAPPDATA%/Android/Sdk), `aapt2 dump badging` gives package + version and
// `apksigner verify --print-certs` gives the signer certificate SHA-256. Without them the
// package comes from the catalogue and there is no signer.
// No external dependencies (Node >= 18). Never modifies anything but the manifest + hash cache.

import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { parseYaml } from "../tools/lib/mini-yaml.mjs";

export const BUILDER = "offark-builder 0.1.0";
export const FORMAT = 1;
export const MIN_APP_VERSION = 1;
const MANIFEST = "offark-manifest.json";
const CACHE = ".offark-hashcache.json";
const FAT32_MAX = 4 * 1024 ** 3 - 1;

const OSMAND = ["net.osmand.plus", "net.osmand"];
const ORGANIC = ["app.organicmaps"];

/** Extension -> manifest type. */
export function typeOf(file) {
  const f = file.toLowerCase();
  if (f.endsWith(".zim") || /\.zim[a-z]{2}$/.test(f)) return "zim";
  if (f.endsWith(".pmtiles")) return "pmtiles";
  if (f.endsWith(".obf") || f.endsWith(".obf.zip")) return "obf";
  if (f.endsWith(".gpx")) return "gpx";
  if (f.endsWith(".kml") || f.endsWith(".kmz")) return "kml";
  if (f.endsWith(".gguf")) return "gguf";
  if (f.endsWith(".apk")) return "apk";
  if (f.endsWith(".pdf")) return "pdf";
  if (/\.(md|txt|html?|epub|odt|docx?)$/.test(f)) return "doc";
  return "other";
}

/** Default "open with" packages per type (docs/DISENO_PENDRIVE.md §4). */
export function defaultOpenWith(type) {
  switch (type) {
    case "obf": return OSMAND;
    case "gpx": case "kml": return [...OSMAND, ...ORGANIC];
    default: return [];
  }
}

const DEFAULT_CATEGORY = { zim: "saber", pmtiles: "mapas", obf: "mapas", gpx: "mapas", kml: "mapas", gguf: "ia", apk: "apps", pdf: "documentos", doc: "documentos", lang: "idiomas", mt: "idiomas", other: "otros" };

/** "wikipedia_es_medicine_maxi_2026-10.zim" -> "wikipedia es medicine maxi". */
export function prettyTitle(file) {
  let b = path.posix.basename(file).replace(/\.(obf\.zip|[a-z0-9]+)$/i, "");
  b = b.replace(/[_-]\d{4}-\d{2}(-\d{2})?$/, "");
  return b.replace(/[_]+/g, " ").replace(/\s+/g, " ").trim();
}

/** Finds the catalogue entry for one file (longest ZIM name prefix, else APK/GGUF regex). */
export function matchCatalog(relPath, type, catalog) {
  const base = path.posix.basename(relPath).toLowerCase();
  if (type === "zim") {
    let best = null;
    for (const it of catalog) {
      if (it.type !== "zim" || !it.name) continue;
      const n = String(it.name).toLowerCase();
      if ((base === n + ".zim" || base.startsWith(n + "_")) && (!best || n.length > best.name.length)) best = it;
    }
    return best;
  }
  if (type === "apk" || type === "gguf") {
    return catalog.find((it) => it.type === type && it.match && new RegExp(String(it.match), "i").test(base)) ?? null;
  }
  if (type === "obf") return catalog.find((it) => it.type === "obf" && it.per_region) ?? null;
  if (type === "mt") {
    // "translate/es-en/model.esen…" -> the translator item of the non-English language (mt_es_en).
    const [a, b] = (relPath.split("/")[1] ?? "").split("-");
    const lang = a === "en" ? b : b === "en" ? a : null;
    return lang ? catalog.find((it) => it.type === "mt" && String(it.lang) === lang) ?? null : null;
  }
  if (type === "pmtiles") {
    // "mundo-basico_2026-11-17.pmtiles" -> catalogue name "mundo-basico"; else the per-region entry.
    const n = mapName(relPath);
    // "<zone>-relieve_<date>.pmtiles": elevation tiles of a zone (relief, F5, catalogue item maps_relief).
    if (n.endsWith(RELIEF_SUFFIX)) { const r = catalog.find((it) => it.id === RELIEF_ITEM); if (r) return r; }
    return catalog.find((it) => it.type === "pmtiles" && it.name && String(it.name).toLowerCase() === n)
      ?? catalog.find((it) => it.type === "pmtiles" && it.per_region && it.id !== RELIEF_ITEM) ?? null;
  }
  return null;
}

export const RELIEF_ITEM = "maps_relief";
export const RELIEF_SUFFIX = "-relieve";

/** "maps/madrid-ciudad_2026-11-17.pmtiles" -> "madrid-ciudad" (the app uses the same rule for the zone id). */
export function mapName(relPath) {
  return path.posix.basename(relPath).toLowerCase().replace(/\.pmtiles$/, "").replace(/[_-]\d{4}-\d{2}(-\d{2})?$/, "");
}

/** "madrid-ciudad" -> "Madrid ciudad". */
function mapTitle(name) {
  const t = name.replace(/[_-]+/g, " ").trim();
  return t.charAt(0).toUpperCase() + t.slice(1);
}

/**
 * PMTiles v3 header (first 127 bytes): zoom range and bounds, so the app can show them before copying.
 * Returns null if the file is not a PMTiles v3 archive.
 */
export function readPmtilesHeader(file) {
  const b = Buffer.alloc(127);
  const fd = fs.openSync(file, "r");
  try { if (fs.readSync(fd, b, 0, 127, 0) < 127) return null; } finally { fs.closeSync(fd); }
  if (b.toString("latin1", 0, 7) !== "PMTiles" || b[7] !== 3) return null;
  const deg = (o) => Math.round(b.readInt32LE(o) / 10) / 1e6;
  return { tileType: b[99], minzoom: b[100], maxzoom: b[101], bbox: [deg(102), deg(106), deg(110), deg(114)] };
}

// ---------------------------------------------------------------------------
// Files
// ---------------------------------------------------------------------------
export function resolveOffArkDir(arg) {
  const p = path.resolve(arg);
  if (!fs.existsSync(p) || !fs.statSync(p).isDirectory()) throw new Error(`not a folder: ${p}`);
  const sub = path.join(p, "OffArk");
  if (path.basename(p) !== "OffArk" && fs.existsSync(sub) && fs.statSync(sub).isDirectory()) return sub;
  return p;
}

function walk(dir, rel = "") {
  const out = [];
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (e.name.startsWith(".") || e.name === "System Volume Information" || e.name === "$RECYCLE.BIN") continue;
    const r = rel ? rel + "/" + e.name : e.name;
    const p = path.join(dir, e.name);
    if (e.isDirectory()) out.push(...walk(p, r));
    else if (e.isFile() && !e.name.endsWith(".part") && !e.name.endsWith(".tmp") && r !== MANIFEST) out.push(r);
  }
  return out;
}

export async function sha256File(file) {
  const h = crypto.createHash("sha256");
  await new Promise((resolve, reject) => {
    fs.createReadStream(file, { highWaterMark: 4 * 1024 * 1024 })
      .on("data", (c) => h.update(c)).on("end", resolve).on("error", reject);
  });
  return h.digest("hex");
}

// ---------------------------------------------------------------------------
// APK metadata (optional, needs the Android SDK build-tools)
// ---------------------------------------------------------------------------
function buildTools() {
  const roots = [process.env.ANDROID_HOME, process.env.ANDROID_SDK_ROOT,
    process.env.LOCALAPPDATA && path.join(process.env.LOCALAPPDATA, "Android", "Sdk")].filter(Boolean);
  for (const r of roots) {
    const bt = path.join(r, "build-tools");
    if (!fs.existsSync(bt)) continue;
    const vs = fs.readdirSync(bt).sort((a, b) => b.localeCompare(a, undefined, { numeric: true }));
    for (const v of vs) {
      const d = path.join(bt, v);
      const win = process.platform === "win32";
      const aapt2 = path.join(d, win ? "aapt2.exe" : "aapt2");
      const apksigner = path.join(d, win ? "apksigner.bat" : "apksigner");
      if (fs.existsSync(aapt2)) return { aapt2, apksigner: fs.existsSync(apksigner) ? apksigner : null };
    }
  }
  return null;
}

let tools; // lazily resolved
function apkInfo(file) {
  if (tools === undefined) tools = buildTools();
  if (!tools) return {};
  const info = {};
  const b = spawnSync(tools.aapt2, ["dump", "badging", file], { encoding: "utf8" });
  const m = b.stdout && b.stdout.match(/package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'/);
  if (m) { info.package = m[1]; info.version_code = Number(m[2]); if (m[3]) info.version_name = m[3]; }
  if (tools.apksigner) {
    const win = process.platform === "win32";
    const s = spawnSync(win ? `"${tools.apksigner}"` : tools.apksigner, ["verify", "--print-certs", `"${file}"`],
      { encoding: "utf8", shell: win });
    const certs = [...(s.stdout || "").matchAll(/certificate SHA-256 digest: ([0-9a-f]{64})/g)].map((x) => x[1]);
    if (certs.length) info.signer_sha256 = [...new Set(certs)];
  }
  return info;
}

// ---------------------------------------------------------------------------
// Manifest
// ---------------------------------------------------------------------------
export function loadCatalog(file) {
  const y = parseYaml(fs.readFileSync(file, "utf8"));
  return { items: Array.isArray(y.items) ? y.items : [], profiles: y.profiles ?? {}, regions: Array.isArray(y.map_regions) ? y.map_regions : [] };
}

/** Profiles that no longer exist and what they mean now: "total" was merged into "completo" (29 nov 2026). */
export const LEGACY_PROFILES = { total: "completo" };
export const canonicalProfile = (p) => LEGACY_PROFILES[p] ?? p;

export async function buildManifest(offarkDir, { catalog, regions = [], profile = "custom", hash = true, label = "OFFARK", log = () => {} } = {}) {
  profile = canonicalProfile(profile);
  const cachePath = path.join(offarkDir, CACHE);
  let cache = {};
  try { cache = JSON.parse(fs.readFileSync(cachePath, "utf8")); } catch { /* none yet */ }
  const newCache = {};
  const items = [];
  const usedIds = new Set();
  const warnings = [];

  for (const rel of walk(offarkDir).sort()) {
    const abs = path.join(offarkDir, ...rel.split("/"));
    const st = fs.statSync(abs);
    const type = rel.startsWith("lang/") ? "lang" : rel.startsWith("translate/") ? "mt" : typeOf(rel);
    const cat = matchCatalog(rel, type, catalog);
    const inCritical = rel.startsWith("critical/");
    let id = cat && !cat.per_region && !inCritical ? String(cat.id) : `file:${rel}`;
    if (usedIds.has(id)) id = `file:${rel}`;
    usedIds.add(id);

    const it = { id, type, path: rel, size: st.size };
    if (hash) {
      const key = `${st.size}:${Math.round(st.mtimeMs)}`;
      let h = cache[rel]?.key === key ? cache[rel].sha256 : null;
      if (!h) { log(`  sha256 ${rel} (${(st.size / 1048576).toFixed(1)} MB)`); h = await sha256File(abs); }
      it.sha256 = h;
      newCache[rel] = { key, sha256: h };
    }
    if (type === "zim" && cat?.name) it.name = String(cat.name);
    it.title = cat?.title && !cat.per_region ? String(cat.title) : prettyTitle(rel);
    if (cat?.lang) it.lang = String(cat.lang);
    it.category = String(cat?.category ?? DEFAULT_CATEGORY[type] ?? "otros");
    if (type === "obf") it.title = it.region = prettyTitle(rel).replace(/ (europe|asia|africa|northamerica|southamerica|oceania|centralamerica)( \d+)?$/i, "");
    if (type === "pmtiles") {
      const n = mapName(rel);
      const relief = n.endsWith(RELIEF_SUFFIX);
      const base = relief ? n.slice(0, -RELIEF_SUFFIX.length) : n;
      if (!cat || cat.per_region) it.title = String(regions.find((r) => r.name === base)?.title ?? mapTitle(base)) + (relief ? " (relieve)" : "");
      it.region = n;
      const h = readPmtilesHeader(abs);
      if (!h) warnings.push(`${rel}: not a PMTiles v3 archive`);
      else {
        // Maps are vector tiles (1); a relief is PNG (2) or WebP (4) elevation tiles.
        if (h.tileType !== 1 && !(relief && (h.tileType === 2 || h.tileType === 4)))
          warnings.push(`${rel}: tile type ${h.tileType}; the app reads vector maps and PNG/WebP relief (<zone>-relieve_<date>.pmtiles)`);
        it.bbox = h.bbox; it.minzoom = h.minzoom; it.maxzoom = h.maxzoom;
      }
      const d = /[_-](\d{4}-\d{2}(-\d{2})?)\.pmtiles$/i.exec(rel);
      if (d) it.date = d[1];
      if (!it.license) it.license = "ODbL-1.0";
    }
    if (cat?.license) it.license = String(cat.license);
    const ow = defaultOpenWith(type);
    if (ow.length) it.open_with = ow;
    if (type === "gguf" || type === "obf") it.needs_copy = true;
    if (cat?.critical || inCritical || ((type === "gpx" || type === "kml" || type === "pdf") && st.size <= 20 * 1048576)) it.critical = true;
    if (type === "apk") {
      const a = apkInfo(abs);
      const pkg = a.package ?? (cat?.package ? String(cat.package) : undefined);
      if (pkg) it.package = pkg;
      if (a.version_code != null) it.version_code = a.version_code;
      if (a.version_name) it.version_name = a.version_name;
      if (a.signer_sha256) it.signer_sha256 = a.signer_sha256;
      if (cat?.package && a.package && a.package !== cat.package) warnings.push(`${rel}: package ${a.package}, catalogue expects ${cat.package}`);
    }
    if (st.size > FAT32_MAX) warnings.push(`${rel}: ${(st.size / 1024 ** 3).toFixed(1)} GB > 4 GB: needs exFAT (does not fit FAT32)`);
    if (!cat && type !== "other" && type !== "lang" && !inCritical && type !== "pdf" && type !== "doc" && type !== "gpx" && type !== "kml" && type !== "pmtiles")
      warnings.push(`${rel}: not in catalog/manifest.yaml`);
    items.push(it);
  }

  // Catalogue items of the chosen profile that are missing on the drive
  if (profile !== "custom") {
    for (const c of catalog) {
      if (!Array.isArray(c.profiles) || !c.profiles.includes(profile) || c.per_region) continue;
      if (!items.some((it) => it.id === c.id)) warnings.push(`missing for profile '${profile}': ${c.id}`);
    }
  }

  const manifest = {
    format: FORMAT,
    generated: new Date().toISOString().replace(/\.\d{3}Z$/, "Z"),
    builder: BUILDER,
    profile,
    min_app_version: MIN_APP_VERSION,
    volume_label: label,
    items,
  };
  return { manifest, cache: newCache, warnings };
}

/** Light structural check against catalog/offark-manifest.schema.json (no validator dependency). */
export function validate(m) {
  const errs = [];
  if (m.format !== FORMAT) errs.push(`format must be ${FORMAT}`);
  if (!Array.isArray(m.items)) return [...errs, "items must be an array"];
  const types = new Set(["zim", "pmtiles", "obf", "gpx", "kml", "gguf", "apk", "pdf", "doc", "lang", "mt", "other"]);
  const ids = new Set();
  m.items.forEach((it, i) => {
    const w = `items[${i}]`;
    if (!it.id) errs.push(`${w}.id missing`);
    if (ids.has(it.id)) errs.push(`${w}.id duplicated: ${it.id}`);
    ids.add(it.id);
    if (!types.has(it.type)) errs.push(`${w}.type invalid: ${it.type}`);
    if (typeof it.path !== "string" || it.path.startsWith("/") || it.path.split("/").includes("..") || it.path.includes("\\")) errs.push(`${w}.path invalid: ${it.path}`);
    if (!Number.isInteger(it.size) || it.size < 0) errs.push(`${w}.size invalid`);
    if (it.sha256 != null && !/^[0-9a-f]{64}$/.test(it.sha256)) errs.push(`${w}.sha256 invalid`);
    if (it.signer_sha256 != null && !(Array.isArray(it.signer_sha256) && it.signer_sha256.every((s) => /^[0-9a-f]{64}$/.test(s)))) errs.push(`${w}.signer_sha256 invalid`);
    if (it.open_with != null && !(Array.isArray(it.open_with) && it.open_with.every((s) => typeof s === "string"))) errs.push(`${w}.open_with invalid`);
    if (it.bbox != null && !(Array.isArray(it.bbox) && it.bbox.length === 4 && it.bbox.every((v) => typeof v === "number" && Number.isFinite(v)))) errs.push(`${w}.bbox invalid`);
  });
  return errs;
}

// ---------------------------------------------------------------------------
// CLI
// ---------------------------------------------------------------------------
async function main() {
  const args = process.argv.slice(2);
  const opt = (n, d) => { const i = args.indexOf(n); return i >= 0 && args[i + 1] ? args[i + 1] : d; };
  const flags = new Set(args.filter((a) => a.startsWith("--")));
  const positional = args.filter((a, i) => !a.startsWith("--") && !["--profile", "--catalog", "--label"].includes(args[i - 1]));
  if (!positional.length || flags.has("--help")) {
    console.log("usage: node builder/make-manifest.mjs <driveFolder> [--profile esencial|completo] [--no-hash] [--catalog <yaml>] [--label OFFARK] [--dry-run]");
    process.exit(positional.length ? 0 : 2);
  }
  const here = path.dirname(fileURLToPath(import.meta.url));
  const catalogFile = path.resolve(opt("--catalog", path.join(here, "..", "catalog", "manifest.yaml")));
  const { items: catalog, profiles, regions } = loadCatalog(catalogFile);
  const profile = canonicalProfile(opt("--profile", "custom"));
  if (profile !== "custom" && !(profile in profiles)) throw new Error(`unknown profile '${profile}' (${Object.keys(profiles).join(", ")})`);

  const dir = resolveOffArkDir(positional[0]);
  console.log(`[make-manifest] ${dir}`);
  const { manifest, cache, warnings } = await buildManifest(dir, {
    catalog, regions, profile, hash: !flags.has("--no-hash"), label: opt("--label", "OFFARK"), log: (m) => console.log(m),
  });
  const errs = validate(manifest);
  if (errs.length) { console.error(errs.join("\n")); process.exit(1); }
  for (const w of warnings) console.warn(`  ! ${w}`);
  const total = manifest.items.reduce((s, it) => s + it.size, 0);
  console.log(`[make-manifest] ${manifest.items.length} items, ${(total / 1024 ** 3).toFixed(2)} GB`);
  if (flags.has("--dry-run")) { console.log(JSON.stringify(manifest, null, 2)); return; }
  const out = path.join(dir, MANIFEST);
  fs.writeFileSync(out + ".tmp", JSON.stringify(manifest, null, 2) + "\n");
  fs.renameSync(out + ".tmp", out);
  if (!flags.has("--no-hash")) fs.writeFileSync(path.join(dir, CACHE), JSON.stringify(cache));
  console.log(`[make-manifest] wrote ${out}`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch((e) => { console.error(`[make-manifest] ${e.message}`); process.exit(1); });
}
