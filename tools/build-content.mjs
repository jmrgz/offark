#!/usr/bin/env node
// OffArk content pipeline.
//
// Reads   content/{lang}/**/*.md          guides (Markdown + YAML front matter)
//         content/_assets/**/*.svg        diagrams (+ *.i18n.yaml text maps)
//         i18n/categories.{lang}.yaml     category names and icons
// Writes  <out>/index.json                per-language guide index + categories
//         <out>/{lang}/**/*.md            guide bodies (front matter stripped)
//         <out>/assets/**/*.svg           diagrams, unchanged ("_assets" renamed: AAPT ignores _dirs)
//         <out>/assets/**/*.i18n.json     diagram text maps as JSON
//         <out>/emergency-numbers.json    copy of data/emergency-numbers.json
//         <out>/frases-emergencia.json    copy of data/frases-emergencia.json (Tools > Frases)
//         <out>/pictogramas.json          copy of data/pictogramas.json (Tools > Pictogramas, F24)
//         <out>/qa-{lang}.json            "Pregunta a OffArk" passages (guide sections as plain text)
//                                         + data/ia-sinonimos.yaml (F18)
//
// Usage:  node tools/build-content.mjs [--out <dir>] [--repo <repoRoot>]
// Default out: app/composeApp/src/commonMain/composeResources/files/content
// No external dependencies (Node >= 18).

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { parseYaml } from "./lib/mini-yaml.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const argOf = (name, def) => {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? path.resolve(args[i + 1]) : def;
};
const repo = argOf("--repo", path.resolve(here, ".."));
const out = argOf("--out", path.join(repo, "app/composeApp/src/commonMain/composeResources/files/content"));
const contentDir = path.join(repo, "content");
const i18nDir = path.join(repo, "i18n");

const LANGS = ["es", "en", "fr", "pt"]; // en = fallback for anything missing (app: ContentRepository.library)
const warnings = [];
const warn = (m) => warnings.push(m);
const errors = []; // fail the build (exit 1): data the app must never ship
const fail = (m) => errors.push(m);
// Libraries a guide may name in `usb:` (catalog/manifest.yaml): only what a pack offers (non-empty
// `profiles`, not `third_party`), in the guide's language, English or `mul`. The same rule as
// KitCatalog.suggestion in the app, so removed or third-party libraries cannot creep back into guides.
const catalogItems = (() => {
  const f = path.join(repo, "catalog", "manifest.yaml");
  if (!fs.existsSync(f)) { warn("catalog/manifest.yaml not found: guide usb references not checked"); return null; }
  try { return [].concat(parseYaml(fs.readFileSync(f, "utf8"))?.items ?? []).filter((it) => it && typeof it === "object"); }
  catch (e) { fail(`catalog/manifest.yaml: ${e.message}`); return null; }
})();
function checkUsbRef(where, lang, { kind, ref }) {
  if (!catalogItems) return;
  // "campo_es#files/inta-gallinas.pdf": a document inside a library
  const r = ref.split("#")[0].trim().toLowerCase();
  const item = catalogItems.find((it) => (!kind || String(it.type) === kind.toLowerCase()) &&
    (String(it.name ?? "").toLowerCase() === r || String(it.id) === r));
  if (!item) return fail(`${where}: usb '${kind ? kind + ": " : ""}${ref}' is not in catalog/manifest.yaml`);
  const farming = item.category === "cultivar" && item.type === "zim"; // optional, in Packs → Agricultura y ganadería
  if ((!asList(item.profiles).length && !farming) || item.third_party === true)
    return fail(`${where}: usb '${ref}' (${item.id}) is in no pack${item.third_party === true ? " (third-party)" : ""}: use a library a pack offers, or remove it`);
  // A document inside one of our own libraries must be in its list (tools/campo/<lang>.json)
  const doc = ref.includes("#") ? ref.slice(ref.indexOf("#") + 1).trim() : "";
  if (doc && item.source === "pinned") {
    const lists = fs.readdirSync(path.join(repo, "tools", "campo")).filter((f) => f.endsWith(".json"))
      .map((f) => JSON.parse(fs.readFileSync(path.join(repo, "tools", "campo", f), "utf8")));
    const list = lists.find((l) => l.collection?.name === item.name);
    if (!list) return fail(`${where}: no tools/campo list builds '${item.name}'`);
    if (!list.documents.some((d) => `files/${d.id}.pdf` === doc)) return fail(`${where}: '${doc}' is not in the '${item.name}' list`);
  }
  const il = String(item.lang ?? "").toLowerCase();
  if (il && il !== "mul" && il !== lang && il !== "en")
    fail(`${where}: usb '${ref}' is in '${il}', not offered to '${lang}' readers: use one in ${lang}, English or mul`);
}
// Pictogram ids (F24 / F39), to check the <!-- picto: id --> markers in the guides
const pictoIds = (() => {
  try { return new Set(JSON.parse(fs.readFileSync(path.join(repo, "data", "pictogramas.json"), "utf8")).pictograms.map((p) => p.id)); }
  catch { return new Set(); }
})();
const overdue = []; // guides whose review_due has passed (printed as a reminder)
// YAML subset parser (front matter, categories, *.i18n.yaml): tools/lib/mini-yaml.mjs

// ---------------------------------------------------------------------------
const walk = (dir) => {
  if (!fs.existsSync(dir)) return [];
  const res = [];
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (e.name.startsWith(".") || e.name === "_archive") continue;
    const p = path.join(dir, e.name);
    if (e.isDirectory()) res.push(...walk(p));
    else res.push(p);
  }
  return res;
};
const posix = (p) => p.split(path.sep).join("/");
const writeFile = (rel, data) => {
  const p = path.join(out, rel);
  fs.mkdirSync(path.dirname(p), { recursive: true });
  fs.writeFileSync(p, data);
};

function splitFrontMatter(text) {
  const t = text.replace(/^﻿/, "").replace(/\r\n?/g, "\n");
  const m = t.match(/^---\n([\s\S]*?)\n---[ \t]*(\n|$)/);
  if (!m) return { meta: {}, body: t };
  let meta = {};
  try { meta = parseYaml(m[1]) || {}; } catch (e) { warn(`bad front matter: ${e.message}`); }
  return { meta, body: t.slice(m[0].length) };
}

const asList = (v) => (v == null ? [] : Array.isArray(v) ? v : [v]);

function reviewStatus(v) {
  if (v == null) return "pending";
  if (typeof v === "object") return String(v.status ?? v.state ?? "pending");
  return String(v);
}

function usbEntries(v) {
  return asList(v).map((e) => {
    if (e && typeof e === "object") {
      const [k, val] = Object.entries(e)[0] ?? ["", ""];
      return { kind: String(k), ref: String(val ?? "") };
    }
    return { kind: "", ref: String(e) };
  });
}

// ---------------------------------------------------------------------------
fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(out, { recursive: true });

const index = { generated: new Date().toISOString(), languages: LANGS, fallback: "en", lang: {} };

for (const lang of LANGS) {
  const catFile = path.join(i18nDir, `categories.${lang}.yaml`);
  let cats = {};
  if (fs.existsSync(catFile)) cats = parseYaml(fs.readFileSync(catFile, "utf8"));
  else warn(`missing ${posix(path.relative(repo, catFile))}`);
  const categories = Object.entries(cats).map(([id, v]) => ({
    id,
    icon: String(v?.icon ?? ""),
    name: String(v?.name ?? id),
  }));

  const guides = [];
  const langDir = path.join(contentDir, lang);
  for (const file of walk(langDir).filter((f) => f.endsWith(".md"))) {
    const rel = posix(path.relative(langDir, file));
    const { meta, body } = splitFrontMatter(fs.readFileSync(file, "utf8"));
    const category = String(meta.category ?? rel.split("/")[0]);
    const id = String(meta.id ?? rel.replace(/\.md$/, "").replace(/\//g, "-"));
    if (!meta.id) warn(`${lang}/${rel}: no id`);
    if (!meta.title) warn(`${lang}/${rel}: no title`);
    const outRel = `${lang}/${rel}`;
    // ```calculator / ```decision / ```form blocks hold YAML: convert to JSON so the app
    // needs no YAML parser. Unknown block types are left as they are.
    const bodyOut = body.replace(/^```(calculator|decision|form)[ \t]*\n([\s\S]*?)\n```[ \t]*$/gm, (_m, kind, yaml) => {
      try { return "```" + kind + "\n" + JSON.stringify(parseYaml(yaml)) + "\n```"; }
      catch (e) { warn(`${lang}/${rel}: bad ${kind} block: ${e.message}`); return "```" + kind + "\n{}\n```"; }
    });
    writeFile(outRel, bodyOut.replace(/^\n+/, ""));
    // F39 "Lectura fácil": <!-- picto: id --> must name a pictogram of data/pictogramas.json (or "none")
    for (const m of body.matchAll(/<!--\s*picto\s*:\s*([A-Za-z0-9_]+)\s*-->/g)) {
      const pid = m[1].toLowerCase();
      if (pid !== "none" && !pictoIds.has(pid)) warn(`${lang}/${rel}: unknown pictogram '${pid}' in <!-- picto -->`);
    }
    // review_due (docs/CONTENIDO.md "Revisión periódica"): YYYY-MM; past dates are listed, not warned
    if (meta.review_due != null) {
      const due = String(meta.review_due);
      if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(due)) warn(`${lang}/${rel}: review_due '${due}' is not YYYY-MM`);
      else if (due < new Date().toISOString().slice(0, 7)) overdue.push(`${lang}/${rel} (${due})`);
    }
    for (const u of usbEntries(meta.usb)) checkUsbRef(`${lang}/${rel}`, lang, u);
    guides.push({
      id,
      category,
      priority: String(meta.priority ?? "P2"),
      title: String(meta.title ?? id),
      tags: asList(meta.tags).map(String),
      type: String(meta.type ?? "guide"),
      read_time: Number(meta.read_time ?? 0) || 0,
      review: reviewStatus(meta.review),
      review_required: meta.review_required != null && meta.review_required !== false && meta.review_required !== "no",
      sources: asList(meta.sources).map((s) => (typeof s === "object" ? JSON.stringify(s) : String(s))),
      usb: usbEntries(meta.usb),
      path: outRel,
      slug: rel.split("/").pop().replace(/\.md$/, ""),
    });
  }
  guides.sort((a, b) => a.category.localeCompare(b.category) || a.priority.localeCompare(b.priority) || a.title.localeCompare(b.title, lang));
  for (const g of guides) {
    if (!categories.some((c) => c.id === g.category)) {
      warn(`${g.path}: unknown category '${g.category}'`);
      categories.push({ id: g.category, icon: "", name: g.category });
    }
  }
  // Tips: content/<lang>/tips.yaml -> { tips: [{ id, category, text }] }
  let tips = [];
  const tipsFile = path.join(langDir, "tips.yaml");
  if (fs.existsSync(tipsFile)) {
    try {
      const t = parseYaml(fs.readFileSync(tipsFile, "utf8"));
      tips = asList(t?.tips)
        .filter((x) => x && typeof x === "object" && x.text)
        .map((x) => ({ id: String(x.id ?? ""), category: String(x.category ?? ""), text: String(x.text) }));
    } catch (e) { warn(`${lang}/tips.yaml: ${e.message}`); }
  }
  index.lang[lang] = { categories, guides, tips };
}

// Assets: copy svg/webp/png; convert *.i18n.yaml to JSON
let assetCount = 0;
const assetsDir = path.join(contentDir, "_assets");
for (const file of walk(assetsDir)) {
  // content/_assets/x -> <out>/assets/x : Android's AAPT silently drops directories
  // whose name starts with "_", so the app maps "_assets/" to "assets/" when loading.
  const rel = posix(path.relative(contentDir, file)).replace(/^_assets\//, "assets/");
  if (file.endsWith(".i18n.yaml") || file.endsWith(".i18n.yml")) {
    try {
      const map = parseYaml(fs.readFileSync(file, "utf8"));
      writeFile(rel.replace(/\.i18n\.ya?ml$/, ".i18n.json"), JSON.stringify(map));
    } catch (e) { warn(`${rel}: ${e.message}`); }
  } else if (/\.(svg|webp|png|jpe?g)$/i.test(file)) {
    writeFile(rel, fs.readFileSync(file));
    assetCount++;
  }
}

writeFile("index.json", JSON.stringify(index));

// Emergency numbers per country (repo-root data/), bundled as-is
const emergencyFile = path.join(repo, "data", "emergency-numbers.json");
if (fs.existsSync(emergencyFile)) {
  try {
    const data = JSON.parse(fs.readFileSync(emergencyFile, "utf8"));
    writeFile("emergency-numbers.json", JSON.stringify(data));
  } catch (e) { warn(`data/emergency-numbers.json: ${e.message}`); }
} else warn("data/emergency-numbers.json not found");

// Emergency phrases in 12 languages (repo-root data/), bundled as-is (minified) for Tools > Frases
const phrasesFile = path.join(repo, "data", "frases-emergencia.json");
if (fs.existsSync(phrasesFile)) {
  try {
    const data = JSON.parse(fs.readFileSync(phrasesFile, "utf8"));
    writeFile("frases-emergencia.json", JSON.stringify(data));
  } catch (e) { warn(`data/frases-emergencia.json: ${e.message}`); }
} else warn("data/frases-emergencia.json not found");

// Pictogram board words in the same 12 languages (F24); the pictures are drawable/picto_<id>.xml
const pictosFile = path.join(repo, "data", "pictogramas.json");
if (fs.existsSync(pictosFile)) {
  try {
    const data = JSON.parse(fs.readFileSync(pictosFile, "utf8"));
    writeFile("pictogramas.json", JSON.stringify(data));
  } catch (e) { warn(`data/pictogramas.json: ${e.message}`); }
} else warn("data/pictogramas.json not found");

// Public/emergency radio broadcasters per country (repo-root data/), bundled as-is (F42)
const radioFile = path.join(repo, "data", "emergency-radio.json");
if (fs.existsSync(radioFile)) {
  try {
    const data = JSON.parse(fs.readFileSync(radioFile, "utf8"));
    writeFile("emergency-radio.json", JSON.stringify(data));
  } catch (e) { warn(`data/emergency-radio.json: ${e.message}`); }
} else warn("data/emergency-radio.json not found");

// "Pregunta a OffArk" (F18): retrieval index, one small file per language -> qa-<lang>.json
//   { lang, syn: [[term, …], …], chunks: [{ g: guideId, h: heading, t: plain text, k?: [[label, tool:href], …] }],
//     warn: { guideId: text of its "⚠️" sections } }
// Chunks are the guides' "## " sections as plain text (one paragraph / list item / table row per
// line). The app tokenises them at load time (accent folding, stopwords, light stemming, synonyms)
// and ranks them with BM25 (data/Qa.kt), so query and passages always go through the same code.
const synFile = path.join(repo, "data", "ia-sinonimos.yaml");
let synonyms = {};
if (fs.existsSync(synFile)) {
  try { synonyms = parseYaml(fs.readFileSync(synFile, "utf8")) || {}; } catch (e) { warn(`data/ia-sinonimos.yaml: ${e.message}`); }
} else warn("data/ia-sinonimos.yaml not found");

function qaInline(s, tools) {
  return s
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " ")
    .replace(/\[([^\]]*)\]\(([^)]*)\)/g, (_m, label, href) => {
      if (/^tool:/i.test(href.trim())) tools.push([label.replace(/[*_`]/g, "").trim(), href.trim()]);
      return label;
    })
    .replace(/<[^>]+>/g, " ")
    .replace(/(\*\*|__|\*|`)/g, "")
    .replace(/[ \t]+/g, " ")
    .trim();
}

function qaChunks(body) {
  const clean = body
    .replace(/<!--[\s\S]*?-->/g, "")
    .replace(/^```[\s\S]*?^```[ \t]*$/gm, "");
  const sections = [];
  let cur = { h: "", lines: [], tools: [] };
  let block = null; // the paragraph / list item being joined from wrapped lines
  const endBlock = () => { if (block != null && block.trim()) cur.lines.push(block.trim()); block = null; };
  for (const raw of clean.split("\n")) {
    const line = raw.replace(/\s+$/, "");
    const hm = line.match(/^(#{1,6})\s+(.*)$/);
    if (hm) {
      endBlock();
      const level = hm[1].length;
      if (level === 1) continue; // the guide title
      const text = qaInline(hm[2], []);
      if (level === 2) { sections.push(cur); cur = { h: text, lines: [], tools: [] }; }
      else cur.lines.push(text.replace(/[:.]?$/, ":"));
      continue;
    }
    if (!line.trim()) { endBlock(); continue; }
    if (/\|/.test(line) && /^\s*\|?\s*:?-{2,}/.test(line)) continue; // table separator
    if (/^\s*\|/.test(line)) {
      endBlock();
      const cells = line.trim().replace(/^\||\|$/g, "").split("|").map((c) => qaInline(c, cur.tools)).filter(Boolean);
      if (cells.length) cur.lines.push(cells.length > 1 ? cells[0] + ": " + cells.slice(1).join("; ") : cells[0]);
      continue;
    }
    let text = line.replace(/^\s*>\s?/, "");
    const item = text.match(/^\s*([-*+]|\d+[.)])\s+(\[[ xX]\]\s+)?(.*)$/);
    if (item) { endBlock(); text = item[3]; }
    const inl = qaInline(text, cur.tools);
    // Tool-link lines ("🧰 [...](tool:…)") and "➕ more in Mi kit" lines become buttons, not text
    if (/^\s*(🧰|➕)/u.test(text)) { endBlock(); continue; }
    if (!inl) continue;
    block = block == null ? inl : block + " " + inl;
  }
  endBlock();
  sections.push(cur);
  return sections.filter((s) => s.lines.length);
}

let qaSize = 0, qaCount = 0;
for (const lang of LANGS) {
  const chunks = [];
  const warnText = {};
  for (const g of index.lang[lang].guides) {
    if (g.type === "template") continue; // Mi plan forms hold no answers
    const body = fs.readFileSync(path.join(out, g.path), "utf8");
    for (const s of qaChunks(body)) {
      const t = s.lines.join("\n");
      if (s.h.includes("⚠")) warnText[g.id] = (warnText[g.id] ? warnText[g.id] + "\n" : "") + t;
      const c = { g: g.id, h: s.h.replace(/^\d+[.)]\s+/, "") || g.title, t };
      if (s.tools.length) c.k = s.tools;
      chunks.push(c);
    }
  }
  const syn = asList(synonyms[lang]).map((grp) => asList(grp).map(String)).filter((grp) => grp.length > 1);
  const data = JSON.stringify({ lang, syn, chunks, warn: warnText });
  qaSize += Buffer.byteLength(data);
  qaCount += chunks.length;
  writeFile(`qa-${lang}.json`, data);
}

const counts = LANGS.map((l) => `${l}=${index.lang[l].guides.length}/${index.lang[l].tips.length} tips`).join(" ");
console.log(`[build-content] guides ${counts}, assets ${assetCount}, qa ${qaCount} passages ${Math.round(qaSize / 1024)} KB -> ${posix(path.relative(repo, out))}`);
if (overdue.length) console.log(`[build-content] review due (check newer guidelines): ${overdue.join(", ")}`);
for (const w of warnings) console.warn(`[build-content] warning: ${w}`);
for (const e of errors) console.error(`[build-content] ERROR: ${e}`);
if (errors.length) {
  console.error(`[build-content] FAILED: ${errors.length} error(s)`);
  process.exitCode = 1;
}
