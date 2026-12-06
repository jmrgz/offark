#!/usr/bin/env node
// Pictogram board (F24): OpenMoji colour SVGs -> Android vector XML in composeResources/drawable/picto_<id>.xml.
//
//   node tools/pictos/build-pictos.mjs [--src <dir with openmoji color/svg/*.svg>] [--cache <dir>] [--out <drawable dir>]
//
// The list comes from data/pictogramas.json (id + OpenMoji hexcode). Without --src the SVGs are fetched once from
// the pinned npm package on jsDelivr (openmoji@15.1.0) into --cache (default: build/openmoji-cache, git-ignored).
// Output is committed (re-run only to add or change pictograms). Licence: OpenMoji, CC BY-SA 4.0 (see NOTICE).
//
// Handles exactly the SVG subset OpenMoji uses: <g id> groups, path / circle / ellipse / rect / line / polyline /
// polygon, presentation attributes (fill, fill-rule, stroke, stroke-width, -linecap, -linejoin, -miterlimit) and
// rotate()/translate()/rotation-only matrix() transforms (as <group>). Anything else makes the script fail.
// No external dependencies.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const OPENMOJI = "15.1.0";
const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "..", "..");
const args = process.argv.slice(2);
const arg = (n, d) => { const i = args.indexOf(n); return i >= 0 ? path.resolve(args[i + 1]) : d; };
const srcDir = arg("--src", null);
const cacheDir = arg("--cache", path.join(repo, "build", "openmoji-cache"));
const out = arg("--out", path.join(repo, "app/composeApp/src/commonMain/composeResources/drawable"));

const data = JSON.parse(fs.readFileSync(path.join(repo, "data", "pictogramas.json"), "utf8"));

async function svgFor(hex) {
  if (srcDir) return fs.readFileSync(path.join(srcDir, `${hex}.svg`), "utf8");
  const f = path.join(cacheDir, `${hex}.svg`);
  if (!fs.existsSync(f)) {
    const url = `https://cdn.jsdelivr.net/npm/openmoji@${OPENMOJI}/color/svg/${hex}.svg`;
    const r = await fetch(url);
    if (!r.ok) throw new Error(`${url}: HTTP ${r.status}`);
    fs.mkdirSync(cacheDir, { recursive: true });
    fs.writeFileSync(f, await r.text());
  }
  return fs.readFileSync(f, "utf8");
}

// ---- tiny XML reader (OpenMoji SVGs are flat and regular) -------------------------------
function parseAttrs(s) {
  const a = {};
  for (const m of s.matchAll(/([a-zA-Z_:][-\w:.]*)\s*=\s*"([^"]*)"/g)) a[m[1]] = m[2];
  return a;
}
function tokens(svg) {
  const out = [];
  const re = /<(\/?)([a-zA-Z]+)([^>]*?)(\/?)>/g;
  for (const m of svg.replace(/<\?[\s\S]*?\?>|<!--[\s\S]*?-->/g, "").matchAll(re)) {
    out.push({ close: m[1] === "/", name: m[2], attrs: parseAttrs(m[3]), self: m[4] === "/" });
  }
  return out;
}

const n = (v) => {
  const x = Math.round(Number(v) * 100) / 100;
  if (!Number.isFinite(x)) throw new Error(`bad number ${v}`);
  return String(x === 0 ? 0 : x);
};

function color(c) {
  if (c == null) return null;
  c = c.trim().toLowerCase();
  if (c === "none" || c === "transparent") return "none";
  if (c === "black") c = "#000000";
  if (c === "white") c = "#ffffff";
  let m = c.match(/^#([0-9a-f]{3})$/);
  if (m) c = "#" + m[1].split("").map((x) => x + x).join("");
  m = c.match(/^#([0-9a-f]{6})$/);
  if (!m) throw new Error(`unsupported colour ${c}`);
  return "#FF" + m[1].toUpperCase();
}

function shapeToPath(name, a) {
  switch (name) {
    case "path": return a.d.replace(/\s+/g, " ").trim();
    case "circle": case "ellipse": {
      const cx = +a.cx || 0, cy = +a.cy || 0;
      const rx = name === "circle" ? +a.r : +a.rx, ry = name === "circle" ? +a.r : +a.ry;
      return `M${n(cx - rx)},${n(cy)}a${n(rx)},${n(ry)} 0 1,0 ${n(2 * rx)},0a${n(rx)},${n(ry)} 0 1,0 ${n(-2 * rx)},0Z`;
    }
    case "rect": {
      const x = +a.x || 0, y = +a.y || 0, w = +a.width, h = +a.height;
      let rx = a.rx != null ? +a.rx : a.ry != null ? +a.ry : 0, ry = a.ry != null ? +a.ry : rx;
      rx = Math.min(rx, w / 2); ry = Math.min(ry, h / 2);
      if (!rx || !ry) return `M${n(x)},${n(y)}h${n(w)}v${n(h)}h${n(-w)}Z`;
      return `M${n(x + rx)},${n(y)}h${n(w - 2 * rx)}a${n(rx)},${n(ry)} 0 0,1 ${n(rx)},${n(ry)}v${n(h - 2 * ry)}` +
        `a${n(rx)},${n(ry)} 0 0,1 ${n(-rx)},${n(ry)}h${n(-(w - 2 * rx))}a${n(rx)},${n(ry)} 0 0,1 ${n(-rx)},${n(-ry)}` +
        `v${n(-(h - 2 * ry))}a${n(rx)},${n(ry)} 0 0,1 ${n(rx)},${n(-ry)}Z`;
    }
    case "line": return `M${n(a.x1 || 0)},${n(a.y1 || 0)}L${n(a.x2 || 0)},${n(a.y2 || 0)}`;
    case "polyline": case "polygon": {
      const p = a.points.trim().split(/[\s,]+/).map(Number);
      let d = `M${n(p[0])},${n(p[1])}`;
      for (let i = 2; i + 1 < p.length; i += 2) d += `L${n(p[i])},${n(p[i + 1])}`;
      return name === "polygon" ? d + "Z" : d;
    }
  }
  throw new Error(`unsupported element <${name}>`);
}

/** transform attribute -> <group> attributes (rotation only; OpenMoji never scales). */
function groupFor(t) {
  if (!t) return null;
  t = t.trim();
  let m = t.match(/^translate\(\s*([-\d.e]+)[\s,]+([-\d.e]+)\s*\)$/);
  if (m) return +m[1] === 0 && +m[2] === 0 ? null : `android:translateX="${n(m[1])}" android:translateY="${n(m[2])}"`;
  // translate(x y) rotate(a): SVG rotates about the origin, then translates; an Android <group> does the same
  m = t.match(/^translate\(\s*([-\d.e]+)[\s,]+([-\d.e]+)\s*\)\s*rotate\(\s*([-\d.e]+)\s*\)$/);
  if (m) return `android:rotation="${n(m[3])}" android:translateX="${n(m[1])}" android:translateY="${n(m[2])}"`;
  m = t.match(/^rotate\(\s*([-\d.e]+)(?:[\s,]+([-\d.e]+)[\s,]+([-\d.e]+))?\s*\)$/);
  if (m) return `android:rotation="${n(m[1])}" android:pivotX="${n(m[2] || 0)}" android:pivotY="${n(m[3] || 0)}"`;
  m = t.match(/^matrix\(([^)]*)\)$/);
  if (m) {
    const [a, b, c, d, e, f] = m[1].trim().split(/[\s,]+/).map(Number);
    if (Math.abs(a - d) > 1e-3 || Math.abs(b + c) > 1e-3 || Math.abs(a * a + b * b - 1) > 2e-3) throw new Error(`matrix with scale/skew: ${t}`);
    const deg = (Math.atan2(b, a) * 180) / Math.PI;
    return `android:rotation="${n(deg)}" android:translateX="${n(e)}" android:translateY="${n(f)}"`;
  }
  throw new Error(`unsupported transform ${t}`);
}

const SHAPES = new Set(["path", "circle", "ellipse", "rect", "line", "polyline", "polygon"]);
const ALLOWED = new Set(["id", "fill", "fill-rule", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "stroke-miterlimit",
  "d", "cx", "cy", "r", "rx", "ry", "x", "y", "width", "height", "x1", "y1", "x2", "y2", "points", "transform"]);

function convert(svg, label) {
  const toks = tokens(svg);
  const root = toks.find((t) => t.name === "svg");
  const vb = (root?.attrs.viewBox || "0 0 72 72").split(/[\s,]+/).map(Number);
  if (vb[0] !== 0 || vb[1] !== 0) throw new Error(`${label}: viewBox ${vb}`);
  const body = [];
  const stack = []; // inherited presentation attrs from <g>
  for (const t of toks) {
    if (t.name === "svg") continue;
    if (t.name === "g") {
      if (t.close) { stack.pop(); continue; }
      if (t.attrs.transform) throw new Error(`${label}: transform on <g>`);
      if (!t.self) stack.push(t.attrs);
      continue;
    }
    if (t.close) continue;
    if (!SHAPES.has(t.name)) throw new Error(`${label}: unsupported <${t.name}>`);
    for (const k of Object.keys(t.attrs)) if (!ALLOWED.has(k)) throw new Error(`${label}: unsupported attribute ${k}`);
    const inh = (k) => { if (t.attrs[k] != null) return t.attrs[k]; for (let i = stack.length - 1; i >= 0; i--) if (stack[i][k] != null) return stack[i][k]; return null; };
    const fill = color(inh("fill") ?? "#000000");
    const stroke = color(inh("stroke") ?? "none");
    if (fill === "none" && stroke === "none") continue;
    let p = `<path android:pathData="${shapeToPath(t.name, t.attrs)}"`;
    if (fill !== "none") p += ` android:fillColor="${fill}"`;
    if (fill !== "none" && inh("fill-rule") === "evenodd") p += ` android:fillType="evenOdd"`;
    if (stroke !== "none") {
      p += ` android:strokeColor="${stroke}" android:strokeWidth="${n(inh("stroke-width") ?? 1)}"`;
      const cap = inh("stroke-linecap"), join = inh("stroke-linejoin"), ml = inh("stroke-miterlimit");
      if (cap && cap !== "butt") p += ` android:strokeLineCap="${cap}"`;
      if (join && join !== "miter") p += ` android:strokeLineJoin="${join}"`;
      if (ml && (!join || join === "miter") && +ml !== 4) p += ` android:strokeMiterLimit="${n(ml)}"`;
    }
    p += "/>";
    const g = groupFor(t.attrs.transform);
    body.push(g ? `<group ${g}>${p}</group>` : p);
  }
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- OpenMoji ${label} (openmoji.org, CC BY-SA 4.0). Generated by tools/pictos/build-pictos.mjs -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="72dp" android:height="72dp" android:viewportWidth="${vb[2]}" android:viewportHeight="${vb[3]}">
${body.join("\n")}
</vector>
`;
}

let total = 0;
const wanted = new Set();
for (const p of data.pictograms) {
  const name = `picto_${p.id}.xml`;
  wanted.add(name);
  const xml = convert(await svgFor(p.openmoji), p.openmoji);
  const f = path.join(out, name);
  if (!fs.existsSync(f) || fs.readFileSync(f, "utf8") !== xml) fs.writeFileSync(f, xml);
  total += Buffer.byteLength(xml);
}
for (const f of fs.readdirSync(out)) if (f.startsWith("picto_") && !wanted.has(f)) fs.unlinkSync(path.join(out, f));
console.log(`[build-pictos] ${wanted.size} pictograms, ${(total / 1024).toFixed(0)} KB of vector XML -> ${out}`);
