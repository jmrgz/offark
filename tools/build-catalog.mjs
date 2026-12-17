#!/usr/bin/env node
// Catalogue for the app's "Preparar Mi kit" engine (org.offark.app.kit, docs/BACKLOG.md F4b).
//
//   node tools/build-catalog.mjs [--out <dir>] [--catalog catalog/manifest.yaml]
//
// catalog/manifest.yaml stays the single source of truth (the PC builder reads it too). This only
// converts it to JSON (<out>/catalog.json, default app/composeApp/src/commonMain/composeResources/files/kit)
// with the same YAML subset parser, so the app does not need a YAML parser. Gradle runs it before
// the compose resources are processed (task buildCatalog). The output is git-ignored.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { parseYaml } from "./lib/mini-yaml.mjs";

/** Pseudo-profiles: separate packs added on top of any profile (Leisure, local AI), not entries of `profiles`. */
export const PSEUDO_PROFILES = ["ocio", "ia"];
/** Levels of the local AI pack (`tier`), smallest first: one model each. */
export const AI_TIERS = ["basica", "media", "avanzada"];
export const APP_LANGS = ["es", "en", "fr", "pt"];

/** The catalogue JSON for the parsed YAML [y]; throws on anything the app or the builder could not use. */
export function buildCatalog(y) {
const catalog = {
  profiles: y.profiles ?? {},
  items: Array.isArray(y.items) ? y.items : [],
  map_regions: Array.isArray(y.map_regions) ? y.map_regions : [],
  // Short plain description of each item, { es, en, fr, pt } (shown by "Descargar packs").
  item_text: y.item_text ?? {},
  // Visible title by language when `title` depends on it, and the visible licence note.
  item_title: y.item_title ?? {},
  license_text: y.license_text ?? {},
  // Visible name of each map zone by language, { "<region name>": { es, en, fr, pt } }.
  region_title: y.region_title ?? {},
  // Official mirrors by URL prefix (F37): { "<prefix>": ["<other prefix>", ...] }.
  mirrors: y.mirrors ?? {},
};
const HEX64 = /^[0-9a-f]{64}$/;
const SOURCES = new Set(["mapterhorn", "self", "github", "fdroid", "fdroid_api", "listing", "hf", "protomaps", "mozilla", "pinned"]);
const httpsUrl = (u) => typeof u === "string" && /^https:\/\/[^/\s]+\/\S*$/.test(u);
for (const [prefix, list] of Object.entries(catalog.mirrors)) {
  if (!httpsUrl(prefix) || !prefix.endsWith("/")) throw new Error(`mirror prefix must be an https URL ending in /: ${prefix}`);
  if (!Array.isArray(list) || !list.every((m) => httpsUrl(m) && m.endsWith("/"))) throw new Error(`mirrors of ${prefix} must be https URLs ending in /`);
}
const ids = new Set();
for (const it of catalog.items) {
  if (!it.id || !it.type) throw new Error(`catalog item without id/type: ${JSON.stringify(it)}`);
  if (ids.has(it.id)) throw new Error(`duplicated catalog id: ${it.id}`);
  ids.add(it.id);
  for (const k of ["match", "asset", "pattern"]) if (it[k] != null) new RegExp(String(it[k]), "i"); // must compile
  if (it.source != null && !SOURCES.has(it.source)) throw new Error(`${it.id}: unknown source ${it.source}`);
  if (it.url != null && !httpsUrl(it.url)) throw new Error(`${it.id}: url must be https`);
  for (const s of [it.sha256, ...(it.signer_sha256 ?? [])]) if (s != null && !HEX64.test(String(s))) throw new Error(`${it.id}: bad sha256 ${s}`);
  // Pinned file lists (translation models, `source: mozilla`): safe relative paths, https, size and SHA-256.
  if (it.files != null || it.source === "mozilla") {
    if (!Array.isArray(it.files) || it.files.length === 0) throw new Error(`${it.id}: files must be a non-empty list`);
    const seen = new Set();
    for (const f of it.files) {
      const p = String(f?.path ?? "");
      if (!p || p.startsWith("/") || p.includes("\\") || p.split("/").some((s) => s === "" || s === "." || s === ".."))
        throw new Error(`${it.id}: bad file path ${p}`);
      if (seen.has(p)) throw new Error(`${it.id}: duplicated file ${p}`);
      seen.add(p);
      if (!httpsUrl(f.url)) throw new Error(`${it.id}: ${p}: url must be https`);
      if (!Number.isInteger(f.bytes) || f.bytes <= 0) throw new Error(`${it.id}: ${p}: bytes missing`);
      if (!HEX64.test(String(f.sha256))) throw new Error(`${it.id}: ${p}: bad sha256 ${f.sha256}`);
    }
  }
  if (it.alt != null) {
    if (!Array.isArray(it.alt)) throw new Error(`${it.id}: alt must be a list`);
    for (const a of it.alt) {
      if (!a || !SOURCES.has(a.source) || a.source === "self") throw new Error(`${it.id}: bad alt source ${JSON.stringify(a)}`);
      for (const k of ["asset", "pattern"]) if (a[k] != null) new RegExp(String(a[k]), "i");
      if (a.url != null && !httpsUrl(a.url)) throw new Error(`${it.id}: alt url must be https`);
      for (const s of a.signer_sha256 ?? []) if (!HEX64.test(String(s))) throw new Error(`${it.id}: bad alt signer ${s}`);
      // No hash from these sources: without a pinned signer the file could not be checked at all.
      const signers = a.signer_sha256 ?? it.signer_sha256 ?? [];
      if ((a.source === "fdroid_api" || a.source === "listing") && it.type === "apk" && signers.length === 0)
        throw new Error(`${it.id}: alt ${a.source} needs signer_sha256`);
    }
  }
}
for (const key of ["item_text", "item_title", "license_text"]) {
  for (const [id, t] of Object.entries(catalog[key])) {
    if (!ids.has(id)) throw new Error(`${key} for unknown id: ${id}`);
    for (const l of APP_LANGS) if (typeof t?.[l] !== "string" || !t[l].trim()) throw new Error(`${key}.${id}: missing ${l}`);
  }
}
// Every map zone has its visible name in the four app languages, and only zones that exist have one.
const regionNames = new Set(catalog.map_regions.map((r) => r.name));
for (const [name, t] of Object.entries(catalog.region_title)) {
  if (!regionNames.has(name)) throw new Error(`region_title for unknown zone: ${name}`);
  for (const l of APP_LANGS) if (typeof t?.[l] !== "string" || !t[l].trim()) throw new Error(`region_title.${name}: missing ${l}`);
}
for (const r of catalog.map_regions) if (!catalog.region_title[r.name]) throw new Error(`region_title.${r.name}: missing (es, en, fr, pt)`);
// Every item the app can list has its plain description in the four app languages.
for (const it of catalog.items) if (!it.planned && !catalog.item_text[it.id]) throw new Error(`item_text.${it.id}: missing (es, en, fr, pt)`);
// Profiles, pseudo-profiles and the local AI pack.
const types = new Set(catalog.items.map((it) => it.type));
for (const [name, p] of Object.entries(catalog.profiles)) {
  if (PSEUDO_PROFILES.includes(name)) throw new Error(`profile ${name} is a pseudo-profile (separate pack), not a profile`);
  for (const t of p?.any_language ?? []) if (!types.has(t)) throw new Error(`profile ${name}: any_language has unknown type ${t}`);
}
const tiers = new Map();
for (const it of catalog.items) {
  for (const p of it.profiles ?? []) if (!(p in catalog.profiles) && !PSEUDO_PROFILES.includes(p)) throw new Error(`${it.id}: unknown profile ${p}`);
  const inAi = (it.profiles ?? []).includes("ia");
  if (it.tier != null && !inAi) throw new Error(`${it.id}: tier without profiles: [ia]`);
  if (inAi) {
    if (it.type !== "gguf" || (it.profiles ?? []).length !== 1) throw new Error(`${it.id}: the AI pack only holds GGUF models, in no other profile`);
    if (!AI_TIERS.includes(it.tier)) throw new Error(`${it.id}: tier must be one of ${AI_TIERS.join(", ")}`);
    if (tiers.has(it.tier)) throw new Error(`${it.id}: tier ${it.tier} already taken by ${tiers.get(it.tier)}`);
    tiers.set(it.tier, it.id);
    if (typeof it.ram_gb !== "number" || it.ram_gb <= 0) throw new Error(`${it.id}: ram_gb missing`);
  }
  // Our own libraries (Biblioteca del campo): one pinned file with https url, exact size, SHA-256 and a dated name.
  if (it.source === "pinned" && (it.type !== "zim" || !/^https:\/\//.test(String(it.url ?? "")) ||
      !/^[a-z0-9_.-]+_\d{4}-\d{2}\.zim$/.test(String(it.file ?? "")) || !Number.isInteger(it.bytes) || !HEX64.test(String(it.sha256 ?? ""))))
    throw new Error(`${it.id}: pinned library needs type zim, https url, file <name>_YYYY-MM.zim, bytes and sha256`);
  // Every model is pinned: commit, exact size and SHA-256 (Hugging Face files can be replaced).
  if (it.type === "gguf" && (it.source !== "hf" || !it.repo || !it.file || !/^[0-9a-f]{40}$/.test(String(it.revision ?? "")) ||
      !Number.isInteger(it.bytes) || !HEX64.test(String(it.sha256 ?? ""))))
    throw new Error(`${it.id}: GGUF must be pinned (source hf, repo, file, revision, bytes, sha256)`);
}
if (tiers.size > 0) {
  for (const t of AI_TIERS) if (!tiers.has(t)) throw new Error(`AI pack: no model for tier ${t}`);
  const ram = AI_TIERS.map((t) => catalog.items.find((it) => it.id === tiers.get(t)).ram_gb);
  if (ram.some((r, i) => i > 0 && r <= ram[i - 1])) throw new Error(`AI pack: ram_gb must grow with the tier (${ram.join(", ")})`);
}
return catalog;
}

/** CLI: YAML -> JSON next to the compose resources. */
function main() {
const here = path.dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const opt = (n, d) => { const i = args.indexOf(n); return i >= 0 && args[i + 1] ? args[i + 1] : d; };
const src = path.resolve(opt("--catalog", path.join(here, "..", "catalog", "manifest.yaml")));
const outDir = path.resolve(opt("--out", path.join(here, "..", "app", "composeApp", "src", "commonMain", "composeResources", "files", "kit")));
const catalog = buildCatalog(parseYaml(fs.readFileSync(src, "utf8")));
fs.mkdirSync(outDir, { recursive: true });
const out = path.join(outDir, "catalog.json");
const text = JSON.stringify(catalog, null, 1) + "\n";
if (!fs.existsSync(out) || fs.readFileSync(out, "utf8") !== text) fs.writeFileSync(out, text);
console.log(`[build-catalog] ${catalog.items.length} items, ${catalog.map_regions.length} map regions -> ${out}`);
}

// Run as a program (not imported by the tests). Case-insensitive: Windows drive letters vary.
const self = fileURLToPath(import.meta.url).toLowerCase();
if (process.argv[1] && [path.resolve(process.argv[1]), path.resolve(process.argv[1] + ".mjs")].some((a) => a.toLowerCase() === self)) main();
