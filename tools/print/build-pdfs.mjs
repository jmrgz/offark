#!/usr/bin/env node
// OffArk printable packs (backlog F41).
//
// Reads   content/{lang}/**/*.md, content/_assets (SVG + *.i18n.yaml), i18n/categories.{lang}.yaml
// Writes  print-out/{lang}/offark-{lang}-{category}.pdf    one pack per category
//         print-out/{lang}/offark-{lang}-{cards}.pdf       pocket cards (P0 guides + any guide with front matter `card:`)
//         print-out/{lang}/offark-{lang}-{full}.pdf        complete guide
//
// Usage:  node tools/print/build-pdfs.mjs [--lang es|en] [--category <slug>] [--only categories|cards|full]
//                                         [--concurrency 6] [--out <dir>]
// HTML is printed with headless Edge/Chrome (set OFFARK_BROWSER to force one). No npm dependencies.

import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import { fileURLToPath, pathToFileURL } from "node:url";
import { parseYaml } from "../lib/mini-yaml.mjs";
import { renderMarkdown, inline, esc, firstOrderedList } from "./lib/markdown.mjs";
import { findBrowser, printPdf, dumpDom, pdfPageCount, pool, cleanupProfiles } from "./lib/browser.mjs";
import { STRINGS } from "./lib/strings.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "../..");
const args = process.argv.slice(2);
const argOf = (name, def) => { const i = args.indexOf(name); return i >= 0 && args[i + 1] ? args[i + 1] : def; };
const LANGS = argOf("--lang", null) ? [argOf("--lang")] : ["es", "en"];
const ONLY_CAT = argOf("--category", null);
const ONLY = argOf("--only", ONLY_CAT ? "categories" : "all");
const CONC = Math.max(1, +argOf("--concurrency", 6));
const OUT = path.resolve(repo, argOf("--out", "print-out"));
const WORK = path.join(OUT, ".work");
const CACHE_FILE = path.join(OUT, ".cache", "pages.json");
const TODAY = new Date().toISOString().slice(0, 10);

const browser = findBrowser();
if (!browser) { console.error("[print] No Edge/Chrome found. Set OFFARK_BROWSER=<path to msedge/chrome>."); process.exit(1); }

// ---------------------------------------------------------------------------
// Fonts (Atkinson Hyperlegible from the app resources) and CSS
const fontDirs = [
  "app/composeApp/src/commonMain/composeResources/font",
  "app/composeApp/build/dist/wasmJs/productionExecutable/composeResources/org.offark.app.generated.resources/font",
].map((d) => path.join(repo, d));
const fontDir = fontDirs.find((d) => fs.existsSync(path.join(d, "atkinson_regular.ttf")));
const oflFile = path.join(repo, "app/composeApp/src/commonMain/composeResources/files/licenses/AtkinsonHyperlegible-OFL.txt");
let fontCss = "";
if (fontDir) {
  const face = (file, weight, style) => fs.existsSync(path.join(fontDir, file))
    ? `@font-face{font-family:"Atkinson Hyperlegible";src:url("${pathToFileURL(path.join(fontDir, file)).href}") format("truetype");font-weight:${weight};font-style:${style};}\n` : "";
  fontCss = face("atkinson_regular.ttf", 400, "normal") + face("atkinson_bold.ttf", 700, "normal") +
    face("atkinson_italic.ttf", 400, "italic") + face("atkinson_bold_italic.ttf", 700, "italic");
} else console.warn("[print] warning: Atkinson Hyperlegible not found under app/: falling back to system fonts");
const CSS = fs.readFileSync(path.join(here, "print.css"), "utf8");

const logoSvg = (() => {
  const f = path.join(repo, "brand/logo-a-lockup.svg");
  if (!fs.existsSync(f)) return "";
  return fs.readFileSync(f, "utf8").replace(/<style>[^<]*@import[^<]*<\/style>/g, "").replace(/<title>[\s\S]*?<\/title>/, "");
})();

// ---------------------------------------------------------------------------
// Content loading (same rules as tools/build-content.mjs)
const posix = (p) => p.split(path.sep).join("/");
const walk = (dir) => {
  if (!fs.existsSync(dir)) return [];
  const res = [];
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (e.name.startsWith(".") || e.name === "_archive") continue;
    const p = path.join(dir, e.name);
    if (e.isDirectory()) res.push(...walk(p)); else res.push(p);
  }
  return res;
};
function splitFrontMatter(text) {
  const t = text.replace(/^\uFEFF/, "").replace(/\r\n?/g, "\n");
  const m = t.match(/^---\n([\s\S]*?)\n---[ \t]*(\n|$)/);
  if (!m) return { meta: {}, body: t };
  let meta = {};
  try { meta = parseYaml(m[1]) || {}; } catch (e) { console.warn(`[print] bad front matter: ${e.message}`); }
  return { meta, body: t.slice(m[0].length) };
}
const asList = (v) => (v == null ? [] : Array.isArray(v) ? v : [v]);
const reviewStatus = (v) => (v == null ? "pending" : typeof v === "object" ? String(v.status ?? v.state ?? "pending") : String(v));

function loadLang(lang) {
  const catFile = path.join(repo, "i18n", `categories.${lang}.yaml`);
  const cats = fs.existsSync(catFile) ? parseYaml(fs.readFileSync(catFile, "utf8")) : {};
  const categories = Object.entries(cats).map(([id, v]) => ({ id, icon: String(v?.icon ?? ""), name: String(v?.name ?? id) }));
  const guides = [];
  const langDir = path.join(repo, "content", lang);
  for (const file of walk(langDir).filter((f) => f.endsWith(".md"))) {
    const rel = posix(path.relative(langDir, file));
    const { meta, body } = splitFrontMatter(fs.readFileSync(file, "utf8"));
    const slug = rel.split("/").pop().replace(/\.md$/, "");
    guides.push({
      file, rel, slug, body,
      id: String(meta.id ?? rel.replace(/\.md$/, "").replace(/\//g, "-")),
      category: String(meta.category ?? rel.split("/")[0]),
      priority: String(meta.priority ?? "P2"),
      title: String(meta.title ?? slug),
      type: String(meta.type ?? "guide"),
      read_time: Number(meta.read_time ?? 0) || 0,
      review: reviewStatus(meta.review),
      sources: asList(meta.sources).map((s) => (typeof s === "object" ? Object.values(s).join(" — ") : String(s))),
      card: asList(meta.card).map((s) => String(s ?? "").trim()).filter(Boolean),
    });
  }
  for (const g of guides) if (!categories.some((c) => c.id === g.category)) categories.push({ id: g.category, icon: "", name: g.category });
  const order = (c) => categories.findIndex((x) => x.id === c);
  guides.sort((a, b) => order(a.category) - order(b.category) || a.priority.localeCompare(b.priority) || a.title.localeCompare(b.title, lang));
  return { lang, categories, guides };
}

// ---------------------------------------------------------------------------
// Diagrams: translate data-i18n texts (as the app does) and embed as data: URI images
const svgCache = new Map();
function svgImage(absPath, lang) {
  const key = absPath + "|" + lang;
  if (svgCache.has(key)) return svgCache.get(key);
  let svg = fs.readFileSync(absPath, "utf8").replace(/^\uFEFF/, "").replace(/<\?xml[^>]*\?>\s*/, "");
  const mapFile = absPath.replace(/\.svg$/, ".i18n.yaml");
  if (fs.existsSync(mapFile)) {
    const map = parseYaml(fs.readFileSync(mapFile, "utf8")) || {};
    const look = (k) => map?.[lang]?.[k] ?? map?.en?.[k];
    svg = svg.replace(/(<(\w+)\b[^>]*\bdata-i18n="([^"]+)"[^>]*>)([^<]*)(<\/\2>)/g, (m, open, _t, k, _old, close) => {
      const v = look(k);
      return v == null ? m : open + String(v).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;") + close;
    });
  }
  const vb = svg.match(/viewBox="\s*[-\d.]+[\s,]+[-\d.]+[\s,]+([\d.]+)[\s,]+([\d.]+)/);
  const w = vb ? +vb[1] : +(svg.match(/\bwidth="([\d.]+)/)?.[1] ?? 300);
  const h = vb ? +vb[2] : +(svg.match(/\bheight="([\d.]+)/)?.[1] ?? 200);
  const res = { uri: "data:image/svg+xml;base64," + Buffer.from(svg, "utf8").toString("base64"), w, h };
  svgCache.set(key, res);
  return res;
}

// ---------------------------------------------------------------------------
// Guide -> HTML
function makeCtx(g, lib, refs) {
  const T = STRINGS[lib.lang];
  const bySlug = (s) => lib.guides.find((x) => x.slug === s || x.id === s || x.id.endsWith("-" + s));
  const pageRef = (target) => {
    if (!target || !refs) return "";
    const p = refs.pages?.[target.id];
    if (refs.placeholder && refs.ids?.has(target.id)) return ` <span class="pg">(${T.page} 000)</span>`;
    return p ? ` <span class="pg">(${T.page} ${p})</span>` : "";
  };
  const ctx = {
    lang: lib.lang,
    image(src, alt, { inline: inl } = {}) {
      const abs = path.resolve(path.dirname(g.file), src.split("#")[0]);
      if (!fs.existsSync(abs)) return `<em>[${esc(alt)}]</em>`;
      const inList = inl || this?.inList;
      if (/\.svg$/i.test(abs)) {
        const im = svgImage(abs, lib.lang);
        const maxW = inList ? 90 : 160, maxH = inList ? 40 : 80;
        const wmm = Math.min(maxW, im.w * 0.29, maxH * (im.w / im.h));
        return `<figure class="${inList ? "inlist" : ""}"><img src="${im.uri}" alt="${esc(alt)}" style="width:${wmm.toFixed(1)}mm"></figure>`;
      }
      return `<figure class="${inList ? "inlist" : ""}"><img src="${pathToFileURL(abs).href}" alt="${esc(alt)}" style="max-height:${inList ? 48 : 92}mm"></figure>`;
    },
    link(text, href) {
      if (href.startsWith("tool:")) return `<span class="tool">(${T.tool}: ${text})</span>`;
      if (/^https?:/.test(href)) return `${text} <span class="url">(${esc(href)})</span>`;
      if (/\.md(#.*)?$/.test(href)) {
        const slug = href.replace(/#.*$/, "").split("/").pop().replace(/\.md$/, "");
        return `<span class="xref">${text}${pageRef(bySlug(slug))}</span>`;
      }
      return text;
    },
    heading(level, text) {
      const warn = /⚠️|⚠/.test(text) ? ' class="warn"' : "";
      return `<h${level}${warn}>${inline(text, ctx)}</h${level}>`;
    },
    fence(kind, src) {
      let data;
      try { data = parseYaml(src); } catch (e) { return `<pre>${esc(src)}</pre>`; }
      if (kind === "calculator") return renderCalculator(data, T, ctx);
      if (kind === "decision") return renderDecision(data, T, ctx, (s) => { const t = bySlug(s); return t ? `${esc(t.title)}${pageRef(t)}` : esc(s); });
      if (kind === "form") return renderForm(data, T, ctx);
      return `<pre>${esc(src)}</pre>`;
    },
  };
  // the renderer spreads ctx for list items ({...ctx, inList: true}); bind image so `this` works
  const img = ctx.image;
  ctx.image = function (src, alt, o) { return img.call(this, src, alt, o); };
  return ctx;
}

function renderCalculator(c, T, ctx) {
  const inputs = asList(c?.inputs);
  const consts = c?.constants && typeof c.constants === "object" ? c.constants : {};
  const label = Object.fromEntries(inputs.map((x) => [String(x.key), String(x.label ?? x.key)]));
  let f = String(c?.formula ?? "");
  f = f.replace(/\b(ceil|floor|round)\s*\(/g, (_m, fn) => `\u0002${fn}(`);
  f = f.replace(/[A-Za-z_][A-Za-z0-9_]*/g, (k) => (label[k] ? `[${label[k]}]` : consts[k] != null ? String(consts[k]) : k));
  f = esc(f).replace(/\*/g, "×").replace(/\//g, "÷").replace(/\u0002ceil\(/g, `${T.roundUp}(`).replace(/\u0002floor\(/g, `${T.roundDown}(`).replace(/\u0002round\(/g, "(");
  const out = c?.output || {};
  const round = out.round === "up" ? ` · ${T.roundUp}` : out.round === "down" ? ` · ${T.roundDown}` : "";
  const rows = inputs.map((x) => `<tr><th>${inline(String(x.label ?? x.key), ctx)}${x.hint ? `<span class="hint">${inline(String(x.hint), ctx)}</span>` : ""}</th><td></td></tr>`).join("");
  return `<div class="calc"><div class="ch">${esc(T.calcTitle)}</div>
<div class="cf">${esc(T.calcHow)}: <strong>${esc(String(out.label ?? ""))}</strong> = ${f}${round}</div>
<table>${rows}<tr class="out"><th>= ${esc(String(out.label ?? ""))}${out.unit ? ` (${esc(String(out.unit))})` : ""}</th><td></td></tr></table></div>`;
}

function renderDecision(d, T, ctx, guideRef) {
  const nodes = d?.nodes || {};
  const node = (id, seen, depth) => {
    const n = nodes[id];
    if (!n) return esc(String(id));
    if (n.result != null) return `<span class="res">→ ${inline(String(n.result), ctx)}</span>${n.guide ? ` <span class="see">(${T.seeGuide}: ${guideRef(String(n.guide))})</span>` : ""}`;
    if (seen.has(id) || depth > 10) return `<span class="see">(${T.seeAbove}: ${inline(String(n.ask), ctx)})</span>`;
    const s2 = new Set(seen).add(id);
    return `<span class="ask">${inline(String(n.ask ?? ""), ctx)}</span><ul>` +
      `<li><span class="yn">${T.yes}</span> ${node(n.yes, s2, depth + 1)}</li>` +
      `<li><span class="yn">${T.no}</span> ${node(n.no, s2, depth + 1)}</li></ul>`;
  };
  return `<div class="dtree"><ul><li>${node(String(d?.start ?? Object.keys(nodes)[0]), new Set(), 0)}</li></ul></div>`;
}

function renderForm(f, T, ctx) {
  return asList(f?.sections).map((sec) => {
    const fields = asList(sec.fields);
    const copies = sec.repeat ? (fields.length <= 4 ? 3 : 2) : 1;
    const field = (x) => {
      const type = String(x.type ?? "text");
      const lbl = inline(String(x.label ?? x.key ?? ""), ctx);
      const hint = x.hint ? ` <span class="hint">(${inline(String(x.hint), ctx)})</span>` : type === "location" ? ` <span class="hint">(${T.locHint})</span>` : "";
      if (type === "checkbox") return `<div class="f check wide"><div class="lbl"><span class="box"></span>${lbl}</div></div>`;
      const lines = type === "textarea" ? 2 : 1;
      const wide = type === "textarea" || type === "location" || String(x.label ?? "").length > 38 ? " wide" : "";
      return `<div class="f${wide}"><div class="lbl">${lbl}${hint}</div>${'<div class="ln"></div>'.repeat(lines)}</div>`;
    };
    const one = (k) => `<div class="form-copy">${copies > 1 ? `<span class="n">${k + 1}</span>` : ""}<div class="fgrid">${fields.map(field).join("")}</div></div>`;
    const rest = Array.from({ length: copies - 1 }, (_v, k) => one(k + 1)).join("");
    return `<div class="form-sec"><div class="keep"><h4>${inline(String(sec.title ?? ""), ctx)}</h4>${sec.repeat ? `<p class="form-note">${T.formNote}</p>` : ""}${one(0)}</div>${rest}</div>`;
  }).join("\n");
}

function guideHtml(g, lib, refs) {
  const T = STRINGS[lib.lang];
  const cat = lib.categories.find((c) => c.id === g.category);
  const ctx = makeCtx(g, lib, refs);
  let body = g.body.replace(/^\s+/, "");
  let h1 = esc(g.title);
  const m = body.match(/^#\s+(.+)\n/);
  if (m) { h1 = inline(m[1].trim(), ctx); body = body.slice(m[0].length); }
  const meta = `<div class="gmeta"><span>${esc(cat?.icon ?? "")} ${esc(cat?.name ?? g.category)}</span><span><span class="pr">${esc(g.priority)}</span> · ${esc(T.types[g.type] ?? g.type)}${g.read_time ? ` · ${T.minutes(g.read_time)}` : ""}</span></div>`;
  const sources = g.sources.length || g.review ? `<div class="sources"><h3>${T.sources}</h3>${g.sources.length ? `<ul>${g.sources.map((s) => `<li>${inline(s, ctx)}</li>`).join("")}</ul>` : ""}<p class="rev">${esc(T.review[g.review] ?? g.review)}</p></div>` : "";
  return `<section class="guide" id="g-${esc(g.id)}">${meta}<h1>${h1}</h1>\n${renderMarkdown(body, ctx)}\n${sources}</section>`;
}

// ---------------------------------------------------------------------------
// Documents
function page(title, footer, inner, lang, extraCss = "") {
  return `<!doctype html><html lang="${lang}"><head><meta charset="utf-8"><title>${esc(title)}</title>
<style>${fontCss}${CSS}
@page { @bottom-left { content: "${footer.replace(/["\\]/g, "")}"; } }
${extraCss}</style></head><body>${inner}</body></html>`;
}

function coverHtml(lib, kicker, title, sub) {
  const T = STRINGS[lib.lang];
  return `<section class="cover"><div class="logo">${logoSvg}</div><div class="band"></div>
<div class="kicker">${esc(kicker)}</div><h1 class="ctitle">${esc(title)}</h1><div class="csub">${esc(sub)}</div>
<div class="spacer"></div>
<div class="disclaimer"><h2>${T.disclaimerTitle}</h2><ul>
<li>${esc(T.disclaimer[0])}</li><li>${esc(T.disclaimer[1])}</li><li>${esc(T.disclaimer[2])} <span class="num"></span></li></ul></div>
<div class="cfoot">${esc(T.generated(TODAY))} ${esc(T.fontCredit)}</div></section>`;
}

function tocHtml(lib, groups, pages, full) {
  const T = STRINGS[lib.lang];
  const li = (g) => `<li><span class="t">${esc(g.title)}</span><span class="pr">${esc(g.priority)}</span><span class="dots"></span><span class="p">${pages ? pages[g.id] : "000"}</span></li>`;
  const inner = groups.map(({ cat, guides }) => `<div class="cat">${full ? `<h3>${esc(cat.icon)} ${esc(cat.name)}</h3>` : ""}<ol>${guides.map(li).join("")}</ol></div>`).join("");
  return `<section class="toc${full ? " full" : ""}"><h2>${T.toc}</h2>${inner}</section>`;
}

const cache = (() => { try { return JSON.parse(fs.readFileSync(CACHE_FILE, "utf8")); } catch { return {}; } })();
const saveCache = () => { fs.mkdirSync(path.dirname(CACHE_FILE), { recursive: true }); fs.writeFileSync(CACHE_FILE, JSON.stringify(cache)); };
const hash = (s) => crypto.createHash("sha1").update(s).digest("hex");

// Page count of a standalone HTML fragment (same CSS, same page box); cached by content hash.
async function measure(items, lang) {
  const dir = path.join(WORK, lang, "measure");
  fs.mkdirSync(dir, { recursive: true });
  const todo = [];
  const keys = items.map((it) => {
    const html = page("m", "", it.html, lang);
    const k = hash(html);
    if (!cache[k]) todo.push({ k, html });
    return k;
  });
  const uniq = [...new Map(todo.map((t) => [t.k, t])).values()];
  if (uniq.length) process.stdout.write(`[print] ${lang}: measuring ${uniq.length} fragments `);
  await pool(uniq, CONC, async (t) => {
    const hf = path.join(dir, t.k + ".html"), pf = path.join(dir, t.k + ".pdf");
    fs.writeFileSync(hf, t.html);
    await printPdf(browser, hf, pf);
    cache[t.k] = pdfPageCount(pf);
    fs.rmSync(hf, { force: true }); fs.rmSync(pf, { force: true });
    process.stdout.write(".");
  });
  if (uniq.length) { process.stdout.write("\n"); saveCache(); }
  return keys.map((k) => cache[k]);
}

const results = [];
async function emit(html, file, expectedPages) {
  const hf = path.join(WORK, path.basename(file).replace(/\.pdf$/, ".html"));
  fs.mkdirSync(path.dirname(hf), { recursive: true });
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(hf, html);
  await printPdf(browser, hf, file);
  const pages = pdfPageCount(file);
  const size = fs.statSync(file).size;
  if (expectedPages && pages !== expectedPages) console.warn(`[print] warning: ${path.basename(file)} has ${pages} pages, TOC assumed ${expectedPages}`);
  results.push({ file: posix(path.relative(repo, file)), pages, size });
  console.log(`[print] ${posix(path.relative(repo, file))}  ${pages} pages  ${(size / 1024).toFixed(0)} KB`);
}

// Book = cover + TOC + guides, with TOC page numbers from a measuring pass.
async function buildBook(lib, guides, { kicker, title, footer, file, full }) {
  const T = STRINGS[lib.lang];
  const groups = lib.categories.map((cat) => ({ cat, guides: guides.filter((g) => g.category === cat.id) })).filter((x) => x.guides.length);
  const ids = new Set(guides.map((g) => g.id));
  const draft = guides.map((g) => ({ html: guideHtml(g, lib, { placeholder: true, ids }) }));
  const [tocPages, ...counts] = await measure([{ html: tocHtml(lib, groups, null, full) }, ...draft], lib.lang);
  let pages = {};
  let p;
  const paginate = () => {
    const res = {};
    p = 1 + tocPages + 1;
    guides.forEach((g, k) => { res[g.id] = p; p += counts[k]; });
    return res;
  };
  pages = paginate();
  // Real page numbers in cross-references are shorter than the placeholder and can save a
  // line (and a page): re-measure with the real numbers until the layout is stable.
  for (let iter = 0; iter < 3; iter++) {
    const again = await measure(guides.map((g) => ({ html: guideHtml(g, lib, { pages }) })), lib.lang);
    if (again.every((c, k) => c === counts[k])) break;
    again.forEach((c, k) => { counts[k] = c; });
    pages = paginate();
  }
  const body = coverHtml(lib, kicker, title, `${T.guides(guides.length)} · ${lib.lang.toUpperCase()} · ${TODAY}`) +
    tocHtml(lib, groups, pages, full) + guides.map((g) => guideHtml(g, lib, { pages })).join("\n");
  await emit(page(title, footer, body, lib.lang), file, p - 1);
}

// ---------------------------------------------------------------------------
// Pocket cards
const plainLen = (md) => md.replace(/\*\*|__|[*_`]/g, "").replace(/\[([^\]]+)\]\([^)]*\)/g, "$1").length;
function shorten(md, max = 105) {
  let s = md.replace(/\[([^\]]+)\]\((tool:)[^)]*\)/g, "").replace(/\[([^\]]+)\]\([^)]*\)/g, "$1").replace(/\s+/g, " ").trim();
  if (plainLen(s) > max) {
    const cut = s.search(/[.;](\s|$)/);
    if (cut > 20 && plainLen(s.slice(0, cut)) <= max) s = s.slice(0, cut + 1);
    else {
      let t = "";
      for (const w of s.split(" ")) { if (plainLen(t + " " + w) > max - 1) break; t = t ? t + " " + w : w; }
      s = t.replace(/[,:;]$/, "") + "…";
    }
  }
  if ((s.match(/\*\*/g) || []).length % 2) s += "**";
  return s;
}

function cardFor(g, lib) {
  // Curated steps (front matter `card:`) win over the automatic extraction, for any priority/type.
  const curated = g.card.length > 0 && g.type !== "template";
  if (g.priority !== "P0" && !curated) return null;
  if (g.type !== "guide" && !curated) return { skip: `type ${g.type}` };
  let steps = curated ? g.card : firstOrderedList(g.body);
  let source = curated ? "card" : "list";
  if (!curated && steps.length < 3) {
    // fallback: numbered section headings "## 1. Title"
    const hs = [...g.body.matchAll(/^##\s+\d+[.)]\s+(.+)$/gm)].map((m) => m[1]);
    if (hs.length >= 3) { steps = hs; source = "headings"; }
  }
  if (steps.length < 3) return { skip: "no numbered steps (≥3)" };
  if (curated && steps.length > 6) console.warn(`[print] ${g.id}: card has ${steps.length} steps (max 6)`);
  for (const st of curated ? steps : []) if (plainLen(st) > 90) console.warn(`[print] ${g.id}: card step > 90 chars: ${st}`);
  const more = curated ? 0 : Math.max(0, steps.length - 6);
  steps = steps.slice(0, 6).map((s) => shorten(s, 130));
  const after = g.body.replace(/^\s*#\s+.+\n/, "").replace(/<!--[\s\S]*?-->/g, "").replace(/^>\s?/gm, "").trimStart();
  const firstPara = after.startsWith("#") || after.startsWith("!") || after.startsWith("```") ? "" : after.split(/\n\s*\n/)[0].replace(/\n/g, " ");
  let lead = firstPara && /\*\*/.test(firstPara) && plainLen(firstPara) <= 150 ? shorten(firstPara, 150) : "";
  const total = () => steps.reduce((a, s) => a + plainLen(s), 0) + plainLen(lead);
  if (total() > 620) lead = "";
  if (total() > 620) return { skip: "steps too long for a card" };
  return { g, steps, lead, more, source };
}

function cardsHtml(cards, lib) {
  const T = STRINGS[lib.lang];
  const W = 85, H = 54, COLS = 2, ROWS = 5, X0 = (210 - COLS * W) / 2, Y0 = (297 - ROWS * H) / 2;
  const ctx = { link: (t) => t, image: () => "" };
  const sheets = [];
  for (let s = 0; s < cards.length; s += COLS * ROWS) {
    const chunk = cards.slice(s, s + COLS * ROWS);
    let marks = "";
    for (let c = 0; c <= COLS; c++) {
      const x = X0 + c * W;
      marks += `<div class="mk v" style="left:${x}mm;top:${Y0 - 6}mm"></div><div class="mk v" style="left:${x}mm;top:${Y0 + ROWS * H + 1}mm"></div>`;
    }
    for (let r = 0; r <= ROWS; r++) {
      const y = Y0 + r * H;
      marks += `<div class="mk h" style="top:${y}mm;left:${X0 - 6}mm"></div><div class="mk h" style="top:${y}mm;left:${X0 + COLS * W + 1}mm"></div>`;
    }
    const cells = chunk.map((cd, k) => {
      const cat = lib.categories.find((c) => c.id === cd.g.category);
      const x = X0 + (k % COLS) * W, y = Y0 + Math.floor(k / COLS) * H;
      return `<div class="card" data-id="${esc(cd.g.id)}" style="left:${x}mm;top:${y}mm"><div class="in">
<div class="chd"><span>${esc(cat?.icon ?? "")} ${esc(cat?.name ?? "")}</span><span>OffArk</span></div>
<div class="ct">${esc(cd.g.title)}</div>${cd.lead ? `<div class="cl">${inline(cd.lead, ctx)}</div>` : ""}
<ol>${cd.steps.map((st) => `<li>${inline(st, ctx)}</li>`).join("")}</ol>${cd.more ? `<div class="cm">${esc(T.more(cd.more))}</div>` : ""}</div></div>`;
    }).join("");
    sheets.push(`<div class="sheet"><div class="hdr">OffArk · ${esc(T.cards)} · ${esc(T.cutHint)}</div>${marks}${cells}<div class="ftr">${esc(T.cardsDisclaimer)} ${esc(T.disclaimer[2])} ____</div></div>`);
  }
  const css = `
@page { size: A4; margin: 0; @bottom-left { content: none; } @bottom-right { content: none; } }
.sheet { position: relative; width: 210mm; height: 297mm; overflow: hidden; break-after: page; }
.sheet:last-child { break-after: auto; }
.hdr, .ftr { position: absolute; left: ${X0}mm; right: ${X0}mm; font-size: 7pt; color: #4A5A63; text-align: center; }
.hdr { top: 2.5mm; } .ftr { bottom: 2.5mm; }
.mk { position: absolute; background: #000; }
.mk.v { width: .2mm; height: 5mm; margin-left: -.1mm; }
.mk.h { height: .2mm; width: 5mm; margin-top: -.1mm; }
.card { position: absolute; width: ${W}mm; height: ${H}mm; outline: .15mm dotted #b9b9b9; outline-offset: -.075mm; }
.card .in { position: absolute; inset: 2.6mm 3mm 2.4mm; overflow: hidden; font-size: 7pt; line-height: 1.2; }
.chd { display: flex; justify-content: space-between; font-size: 5.6pt; text-transform: uppercase; letter-spacing: .05em; color: #4A5A63; border-top: 1.4pt solid #0E5A66; padding-top: .6mm; }
.ct { font-weight: bold; font-size: 1.32em; color: #0E5A66; margin: .5mm 0 .6mm; line-height: 1.1; }
.cl { margin-bottom: .7mm; }
.card ol { margin: 0; padding-left: 3.6mm; }
.card li { margin: 0 0 .35mm; }
.card li::marker { font-weight: bold; color: #0E5A66; }
.cm { font-size: .82em; color: #4A5A63; font-style: italic; }
`;
  // Shrink text until every card fits; flag the ones that never do.
  const fit = `<script>
for (const c of document.querySelectorAll('.card .in')) {
  let fs = 8.6;
  c.style.fontSize = fs + 'pt';
  while (c.scrollHeight > c.clientHeight + 0.5 && fs > 5.4) { fs = Math.round((fs - 0.2) * 10) / 10; c.style.fontSize = fs + 'pt'; }
  c.parentElement.dataset.fs = fs;
  if (c.scrollHeight > c.clientHeight + 0.5) c.parentElement.dataset.overflow = '1';
}
</script>`;
  return page(T.cards, "", sheets.join("") + fit, lib.lang, css);
}

async function buildCards(lib, file) {
  const T = STRINGS[lib.lang];
  const skipped = [];
  let cards = [];
  for (const g of lib.guides) {
    const c = cardFor(g, lib);
    if (!c) continue;
    if (c.skip) skipped.push({ id: g.id, title: g.title, reason: c.skip }); else cards.push(c);
  }
  // measure pass: drop cards whose text cannot fit even at the minimum size
  const hf = path.join(WORK, lib.lang, "cards-measure.html");
  fs.mkdirSync(path.dirname(hf), { recursive: true });
  fs.writeFileSync(hf, cardsHtml(cards, lib));
  const dom = await dumpDom(browser, hf);
  const over = new Set([...dom.matchAll(/<div class="card" data-id="([^"]+)"[^>]*data-overflow="1"/g)].map((m) => m[1]));
  for (const id of over) { const c = cards.find((x) => x.g.id === id); skipped.push({ id, title: c.g.title, reason: "does not fit at minimum font size" }); }
  cards = cards.filter((c) => !over.has(c.g.id));
  const sizes = [...dom.matchAll(/data-fs="([\d.]+)"/g)].map((m) => +m[1]);
  await emit(cardsHtml(cards, lib), file);
  console.log(`[print] ${lib.lang}: ${cards.length} cards (font ${Math.min(...sizes)}–${Math.max(...sizes)} pt), ${skipped.length} skipped`);
  for (const s of skipped) console.log(`[print]   skipped ${s.id}: ${s.reason}`);
  return { lang: lib.lang, cards: cards.length, skipped };
}

// ---------------------------------------------------------------------------
const t0 = Date.now();
console.log(`[print] browser: ${browser}`);
const cardReports = [];
try {
  for (const lang of LANGS) {
    const lib = loadLang(lang);
    const T = STRINGS[lang];
    const outDir = path.join(OUT, lang);
    if (ONLY === "all" || ONLY === "categories") {
      const cats = lib.categories.filter((c) => (!ONLY_CAT || c.id === ONLY_CAT) && lib.guides.some((g) => g.category === c.id));
      if (ONLY_CAT && !cats.length) console.warn(`[print] ${lang}: no guides in category '${ONLY_CAT}'`);
      // measure all guides of these categories in one parallel batch, then print each pack
      await measure(lib.guides.filter((g) => cats.some((c) => c.id === g.category)).map((g) => ({ html: guideHtml(g, lib, { placeholder: true, ids: new Set(lib.guides.filter((x) => x.category === g.category).map((x) => x.id)) }) })), lang);
      for (const cat of cats) {
        const guides = lib.guides.filter((g) => g.category === cat.id);
        await buildBook(lib, guides, { kicker: `OffArk · ${T.pack}`, title: `${cat.icon} ${cat.name}`.trim(), footer: `OffArk · ${cat.name}`, file: path.join(outDir, `offark-${lang}-${cat.id}.pdf`), full: false });
      }
    }
    if (ONLY === "all" || ONLY === "cards") cardReports.push(await buildCards(lib, path.join(outDir, `offark-${lang}-${T.cardsFile}.pdf`)));
    if (ONLY === "all" || ONLY === "full") await buildBook(lib, lib.guides, { kicker: "OffArk", title: T.full, footer: `OffArk · ${T.full}`, file: path.join(outDir, `offark-${lang}-${T.fullFile}.pdf`), full: true });
  }
  if (fs.existsSync(oflFile)) fs.copyFileSync(oflFile, path.join(OUT, "AtkinsonHyperlegible-OFL.txt"));
  fs.writeFileSync(path.join(OUT, "report.json"), JSON.stringify({ generated: new Date().toISOString(), outputs: results, cards: cardReports }, null, 2));
} finally {
  cleanupProfiles();
}
console.log(`[print] done: ${results.length} PDFs in ${((Date.now() - t0) / 1000).toFixed(0)} s -> ${posix(path.relative(repo, OUT))}`);
