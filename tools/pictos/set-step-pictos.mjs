#!/usr/bin/env node
// F39 "Lectura fácil": writes `<!-- picto: id -->` markers into the guides, in ES, EN, FR and PT at once (or only --langs).
//
//   node tools/pictos/set-step-pictos.mjs <decisions.json> [--dump <dir>] [--langs es,en,fr,pt]
//
// decisions.json: [{"g": "agua/almacenar-agua.md", "n": 10, "p": "water" | "none"}, ...] where n is the step
// number of the dump that GuideStepPictosTest writes (default --dump: app/composeApp/build/reports/step-pictos,
// files all-es.tsv / all-en.tsv: every paragraph and list item of every guide, in reading order). The same
// marker goes to step n of content/es/<g> and content/en/<g> (the two languages have the same steps), at the
// end of the step's first line; an existing marker on that line is replaced. Steps are found by their text,
// walking the file in order, so re-run the test (to refresh the dump) before using this again.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const repo = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..", "..");
const args = process.argv.slice(2);
const di = args.indexOf("--dump");
const dump = di >= 0 ? path.resolve(args[di + 1]) : path.join(repo, "app/composeApp/build/reports/step-pictos");
const li = args.indexOf("--langs");
const langs = li >= 0 ? args[li + 1].split(",") : ["es", "en", "fr", "pt"]; // a language without its dump is skipped
const decisions = JSON.parse(fs.readFileSync(args[0], "utf8"));

const norm = (s) => s.toLowerCase()
  .replace(/<!--[\s\S]*?-->/g, " ")
  .replace(/!\[[^\]]*\]\([^)]*\)/g, " ")
  .replace(/\[([^\]]*)\]\([^)]*\)/g, "$1")
  .replace(/[^\p{L}\p{N}]+/gu, "");
const markerRe = /\s*<!--\s*picto\s*:\s*[A-Za-z0-9_]+\s*-->/;

function steps(lang) {
  const out = new Map();
  for (const row of fs.readFileSync(path.join(dump, `all-${lang}.tsv`), "utf8").split("\n").slice(1)) {
    if (!row) continue;
    const [g, n, , , text] = row.split("\t");
    if (!out.has(g)) out.set(g, []);
    out.get(g)[+n - 1] = text ?? "";
  }
  return out;
}

let changed = 0;
const problems = [];
for (const lang of langs) {
  if (!fs.existsSync(path.join(dump, `all-${lang}.tsv`))) { console.warn(`no dump for ${lang}: skipped`); continue; }
  const all = steps(lang);
  const byGuide = new Map();
  for (const d of decisions) {
    if (!byGuide.has(d.g)) byGuide.set(d.g, new Map());
    byGuide.get(d.g).set(d.n, d.p);
  }
  for (const [g, want] of byGuide) {
    const file = path.join(repo, "content", lang, g);
    const texts = all.get(g);
    if (!texts || !fs.existsSync(file)) { problems.push(`${lang}/${g}: not found`); continue; }
    const lines = fs.readFileSync(file, "utf8").split("\n");
    // skip the front matter
    let cur = 0;
    if (lines[0].trim() === "---") { cur = 1; while (cur < lines.length && lines[cur].trim() !== "---") cur++; cur++; }
    for (let i = 0; i < texts.length; i++) {
      const t = norm(texts[i]);
      if (!t) continue;
      const k = Math.min(24, t.length);
      let at = -1;
      for (let j = cur; j < lines.length; j++) {
        const raw = lines[j];
        if (/^\s*(#|\|)/.test(raw)) continue;
        const l = norm(raw.replace(/^\s*(>\s*)*([-*+]|\d+[.)])\s+/, "").replace(/^\s*(>\s*)+/, ""));
        if (!l) continue;
        if (l.startsWith(t.slice(0, k)) || (l.length < k && l.length >= Math.min(5, t.length) && t.startsWith(l))) { at = j; break; }
      }
      if (at < 0) { if (want.has(i + 1)) problems.push(`${lang}/${g} step ${i + 1}: line not found`); continue; }
      cur = at + 1;
      if (!want.has(i + 1)) continue;
      const id = want.get(i + 1);
      const line = lines[at].replace(/\r$/, "");
      const cr = lines[at].endsWith("\r") ? "\r" : "";
      const tail = line.match(/ {2,}$/)?.[0] ?? "";
      const body = line.slice(0, line.length - tail.length).replace(markerRe, "");
      const next = `${body} <!-- picto: ${id} -->${tail}${cr}`;
      if (next !== lines[at]) { lines[at] = next; changed++; }
    }
    fs.writeFileSync(file, lines.join("\n"));
  }
}
console.log(`${changed} markers written`);
if (problems.length) { console.error(problems.join("\n")); process.exit(1); }
