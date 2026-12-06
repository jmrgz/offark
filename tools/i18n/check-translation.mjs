#!/usr/bin/env node
// Structure check of a translation against the Spanish source (content/es, authoritative).
//
//   node tools/i18n/check-translation.mjs <lang> [category | category/file.md ...]
//
// For each guide of content/es (or only the ones named) checks that content/<lang> has the same file and:
//   - the same front matter values that are never translated (id, category, type, priority, review,
//     review_due, usb) and a title;
//   - the same `<!-- picto: id -->` markers, in the same order;
//   - the same link and image targets (tool:…, other guides, diagrams), in the same order;
//   - the same headings (count per level, and the ⚠️ ones), list items, checkboxes and table rows;
//   - the same ```calculator / ```decision / ```form blocks: same keys, ids, formulas, links (only the
//     visible texts change).
// Also checks tips.yaml (same ids and categories) when no file is named.
// Exit code 1 if anything differs. No dependencies (Node >= 18).
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { parseYaml } from "../lib/mini-yaml.mjs";

const repo = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..", "..");
const [lang, ...only] = process.argv.slice(2);
if (!lang) { console.error("usage: check-translation.mjs <lang> [category | category/file.md ...]"); process.exit(2); }
const esDir = path.join(repo, "content", "es");
const trDir = path.join(repo, "content", lang);

const walk = (dir) => fs.existsSync(dir) ? fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
  if (e.name.startsWith(".") || e.name === "_archive") return [];
  const p = path.join(dir, e.name);
  return e.isDirectory() ? walk(p) : [p];
}) : [];
const rel = (f) => path.relative(esDir, f).split(path.sep).join("/");

function split(text) {
  const t = text.replace(/^﻿/, "").replace(/\r\n?/g, "\n");
  const m = t.match(/^---\n([\s\S]*?)\n---[ \t]*(\n|$)/);
  if (!m) return { meta: {}, body: t };
  let meta = {};
  try { meta = parseYaml(m[1]) || {}; } catch (e) { meta = { __error: e.message }; }
  return { meta, body: t.slice(m[0].length) };
}

// Values of these keys inside calculator/decision/form blocks must not change
const FIXED = new Set(["id", "key", "type", "start", "yes", "no", "guide", "formula", "unit", "round", "default",
  "min", "max", "step", "repeat", "constants"]);
function skeleton(v, key = "") {
  if (Array.isArray(v)) return v.map((x) => skeleton(x, key));
  if (v && typeof v === "object") {
    const o = {};
    for (const k of Object.keys(v).sort()) o[k] = key === "constants" || FIXED.has(k) && typeof v[k] !== "object" ? v[k] : skeleton(v[k], k);
    if (key === "nodes") return Object.fromEntries(Object.keys(v).sort().map((k) => [k, skeleton(v[k])]));
    return o;
  }
  return FIXED.has(key) ? v : typeof v;
}

function shape(body) {
  const s = {
    pictos: [...body.matchAll(/<!--\s*picto\s*:\s*([A-Za-z0-9_]+)\s*-->/g)].map((m) => m[1].toLowerCase()),
    links: [...body.replace(/<!--[\s\S]*?-->/g, "").matchAll(/\]\(([^)\s]+)\)/g)].map((m) => m[1].replace(/([?&]label=)[^&]*/, "$1…")), // tool labels are translated
    blocks: [],
  };
  const noCode = body.replace(/^```(\w*)[ \t]*\n([\s\S]*?)\n```[ \t]*$/gm, (_m, kind, inner) => {
    let sk = kind;
    if (/^(calculator|decision|form)$/.test(kind)) {
      try { sk = kind + " " + JSON.stringify(skeleton(parseYaml(inner))); } catch (e) { sk = kind + " (bad YAML: " + e.message + ")"; }
    }
    s.blocks.push(sk);
    return "";
  });
  const lines = noCode.replace(/<!--[\s\S]*?-->/g, "").split("\n");
  const h = {};
  let warnH = 0, items = 0, checks = 0, rows = 0;
  for (const l of lines) {
    const hm = l.match(/^(#{1,6})\s/);
    if (hm) { h[hm[1].length] = (h[hm[1].length] ?? 0) + 1; if (l.includes("⚠")) warnH++; continue; }
    if (/^\s*([-*+]|\d+[.)])\s+/.test(l)) { items++; if (/^\s*[-*+]\s+\[[ xX]\]/.test(l)) checks++; }
    if (/^\s*\|/.test(l) && !/^\s*\|?\s*:?-{2,}/.test(l)) rows++;
  }
  s.counts = { headings: h, warnHeadings: warnH, listItems: items, checkboxes: checks, tableRows: rows };
  return s;
}

const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
const problems = [];
let checked = 0;
const esFiles = walk(esDir).filter((f) => f.endsWith(".md")).filter((f) =>
  !only.length || only.some((o) => rel(f) === o || rel(f).startsWith(o.replace(/\/?$/, "/"))));
for (const f of esFiles) {
  const r = rel(f);
  const tf = path.join(trDir, r);
  if (!fs.existsSync(tf)) { problems.push(`${r}: missing in ${lang}`); continue; }
  checked++;
  const a = split(fs.readFileSync(f, "utf8"));
  const b = split(fs.readFileSync(tf, "utf8"));
  if (b.meta.__error) problems.push(`${r}: bad front matter: ${b.meta.__error}`);
  for (const k of ["id", "category", "type", "priority", "review", "review_due", "usb", "read_time"]) {
    if (!same(a.meta[k], b.meta[k])) problems.push(`${r}: front matter '${k}' differs (${JSON.stringify(a.meta[k])} vs ${JSON.stringify(b.meta[k])})`);
  }
  if (!b.meta.title) problems.push(`${r}: no title`);
  if (!same((a.meta.card ?? []).length, (b.meta.card ?? []).length)) problems.push(`${r}: card has ${(a.meta.card ?? []).length} lines in es, ${(b.meta.card ?? []).length} in ${lang}`);
  const sa = shape(a.body), sb = shape(b.body);
  if (!same(sa.pictos, sb.pictos)) problems.push(`${r}: picto markers differ\n    es: ${sa.pictos.join(" ")}\n    ${lang}: ${sb.pictos.join(" ")}`);
  if (!same(sa.links, sb.links)) problems.push(`${r}: links differ\n    es: ${sa.links.join(" ")}\n    ${lang}: ${sb.links.join(" ")}`);
  if (!same(sa.counts, sb.counts)) problems.push(`${r}: structure differs es ${JSON.stringify(sa.counts)} ${lang} ${JSON.stringify(sb.counts)}`);
  if (!same(sa.blocks, sb.blocks)) {
    for (let i = 0; i < Math.max(sa.blocks.length, sb.blocks.length); i++) {
      if (sa.blocks[i] !== sb.blocks[i]) problems.push(`${r}: code block ${i + 1} differs\n    es: ${sa.blocks[i]}\n    ${lang}: ${sb.blocks[i]}`);
    }
  }
}
if (!only.length) {
  for (const f of walk(trDir).filter((f) => f.endsWith(".md"))) {
    if (!fs.existsSync(path.join(esDir, path.relative(trDir, f)))) problems.push(`${path.relative(trDir, f)}: in ${lang} but not in es`);
  }
  const tips = (d) => { try { return (parseYaml(fs.readFileSync(path.join(d, "tips.yaml"), "utf8")).tips ?? []).map((t) => `${t.id}:${t.category}:${t.text ? "" : "EMPTY"}`); } catch (e) { return [`error ${e.message}`]; } };
  if (!same(tips(esDir), tips(trDir))) problems.push(`tips.yaml: ids/categories differ from es`);
}
for (const p of problems) console.log("✗ " + p);
console.log(`[check-translation] ${lang}: ${checked} guides checked, ${problems.length} problems`);
process.exit(problems.length ? 1 : 0);
