#!/usr/bin/env node
// Translation models for "Traducir" (F22, docs/DISENO_TRADUCCION.md): prints the `files:` list of the
// `type: mt` items of catalog/manifest.yaml from Mozilla's own model list (Firefox Remote Settings,
// collection translations-models, the one Firefox itself downloads from). Each file is pinned by URL,
// size and SHA-256, exactly as Mozilla publishes it (MPL-2.0, used unmodified).
//
//   node tools/mt/mt-models.mjs                 -> YAML for every pair below
//   node tools/mt/mt-models.mjs es fr           -> only those languages (paired with English)
//
// Rule per direction: only records released to everyone (empty filter_expression); the small "tiny"
// model (~17 MB) when there is one, else the newest version (bigger "base" model). Paste the output
// under the matching item and update its size_gb. No dependencies (Node >= 18).

const RECORDS = "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records";
const ATTACHMENTS = "https://firefox-settings-attachments.cdn.mozilla.net/";
const LANGS = ["es", "fr", "pt", "uk", "ar"];
const TINY_MAX = 20_000_000; // tiny models are ~17.1 MB; base ones ~31.5 MB and up

const want = process.argv.slice(2).length ? process.argv.slice(2) : LANGS;
const res = await fetch(RECORDS);
if (!res.ok) throw new Error(`${RECORDS}: HTTP ${res.status}`);
const records = (await res.json()).data;

function versionKey(v) {
  // "1.0" < "1.0a2"? pre-releases (a/b) sort below the release of the same number
  const m = /^(\d+)\.(\d+)(?:([ab])(\d+))?$/.exec(v) ?? [];
  return [Number(m[1] ?? 0), Number(m[2] ?? 0), m[3] ? -1 : 0, Number(m[4] ?? 0)];
}
const cmp = (a, b) => { const x = versionKey(a), y = versionKey(b); for (let i = 0; i < 4; i++) if (x[i] !== y[i]) return x[i] - y[i]; return 0; };

function direction(from, to) {
  const rs = records.filter((r) => r.fromLang === from && r.toLang === to && !r.filter_expression);
  const byVersion = new Map();
  for (const r of rs) (byVersion.get(r.version) ?? byVersion.set(r.version, []).get(r.version)).push(r);
  const complete = [...byVersion.entries()].filter(([, l]) => ["model", "lex", "vocab"].every((t) => l.some((r) => r.fileType === t)));
  if (!complete.length) return null;
  const tiny = complete.filter(([, l]) => l.find((r) => r.fileType === "model").attachment.size < TINY_MAX).sort((a, b) => cmp(b[0], a[0]));
  const pick = tiny[0] ?? complete.sort((a, b) => cmp(b[0], a[0]))[0];
  const order = { model: 0, lex: 1, vocab: 2 };
  return { version: pick[0], files: pick[1].filter((r) => r.fileType in order).sort((a, b) => order[a.fileType] - order[b.fileType]) };
}

for (const lang of want) {
  let total = 0;
  const lines = [];
  for (const [from, to] of [[lang, "en"], ["en", lang]]) {
    const d = direction(from, to);
    if (!d) { lines.push(`      # ${from}->${to}: no released model`); continue; }
    lines.push(`      # ${from}->${to}: version ${d.version}`);
    for (const r of d.files) {
      const a = r.attachment;
      total += a.size;
      lines.push(`      - { path: "${from}-${to}/${r.name}", url: "${ATTACHMENTS}${a.location}", bytes: ${a.size}, sha256: "${a.hash}" }`);
    }
  }
  console.log(`  # mt ${lang} <-> en: ${(total / 1e9).toFixed(3)} GB`);
  console.log("    files:");
  console.log(lines.join("\n"));
}
