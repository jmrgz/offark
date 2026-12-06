#!/usr/bin/env node
// Converts the app's line icons (24x24, stroke=currentColor) to Android vector XML,
// which Compose Multiplatform resources render on Android AND in the browser.
//
//   node tools/svg-to-vector.mjs --lucide <dir with lucide-static icons/*.svg> [--out <drawable dir>]
//
// Sources: brand/icons/*.svg (own icons) + Lucide (ISC, https://lucide.dev) for the rest,
// following the mapping in brand/README.md. Output is committed under
// app/composeApp/src/commonMain/composeResources/drawable/ (re-run only to change icons).
// Get Lucide with:  npm pack lucide-static  (or download icons from unpkg.com/lucide-static@<ver>/icons/)
// No external dependencies.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "..");
const args = process.argv.slice(2);
const arg = (n, d) => { const i = args.indexOf(n); return i >= 0 ? path.resolve(args[i + 1]) : d; };
const lucideDir = arg("--lucide", null);
const out = arg("--out", path.join(repo, "app/composeApp/src/commonMain/composeResources/drawable"));
const brandIcons = path.join(repo, "brand/icons");

// drawable name -> source ("brand:<file>" or "lucide:<name>")
const ICONS = {
  // categories (brand/README.md mapping)
  cat_emergencia: "brand:emergencia",
  cat_evacuacion: "lucide:footprints",
  cat_naturaleza: "lucide:trees",
  cat_primeros_auxilios: "brand:primeros_auxilios",
  cat_salud: "lucide:pill",
  cat_vulnerables: "lucide:baby",
  cat_salud_mental: "lucide:brain",
  cat_agua: "brand:agua",
  cat_comida: "lucide:soup",
  cat_fuego_energia: "brand:fuego_energia",
  cat_refugio: "lucide:tent",
  cat_higiene: "lucide:shower-head",
  cat_orientacion: "lucide:compass",
  cat_nudos: "brand:nudos",
  cat_senales: "brand:senales",
  cat_reparaciones: "lucide:wrench",
  cat_huerto_animales: "lucide:sprout",
  cat_mascotas: "lucide:paw-print",
  cat_seguridad: "lucide:shield",
  cat_comunidad: "lucide:handshake",
  cat_despues: "lucide:file-text",
  cat_preparacion: "lucide:backpack",
  cat_mi_plan: "lucide:clipboard-list",
  cat_usar_offark: "lucide:smartphone",
  cat_unknown: "lucide:circle-help",
  // UI
  ic_guide: "lucide:file-text",
  ic_checklist: "lucide:list-checks",
  ic_calculator: "lucide:calculator",
  ic_template: "lucide:notebook-pen",
  ic_clock: "lucide:clock",
  ic_alert: "lucide:triangle-alert",
  ic_tip: "lucide:lightbulb",
  ic_phone: "lucide:phone",
  ic_share: "lucide:share-2",
  ic_eye: "lucide:eye",
  ic_trash: "lucide:trash-2",
  ic_calendar: "lucide:calendar",
  ic_plus: "lucide:plus",
  ic_close: "lucide:x",
  ic_pin: "lucide:map-pin",
  ic_restart: "lucide:rotate-ccw",
  ic_undo: "lucide:undo-2",
  ic_globe: "lucide:globe",
  ic_lock: "lucide:lock",
  ic_decision: "lucide:git-fork",
  ic_chevron: "lucide:chevron-right",
  // Tools tab (F29-F31g)
  ic_tools: "lucide:pocket-knife",
  tool_compass: "lucide:compass",
  tool_flashlight: "lucide:flashlight",
  tool_sos: "lucide:radio-tower",
  tool_whistle: "lucide:megaphone",
  tool_cpr: "lucide:heart-pulse",
  tool_timer: "lucide:timer",
  tool_games: "lucide:dices",
  tool_tourniquet: "lucide:bandage",
  tool_meds: "lucide:pill",
  tool_gps: "lucide:locate-fixed",
  ic_copy: "lucide:copy",
  ic_flag: "lucide:flag",
  ic_sun: "lucide:sun",
  ic_play: "lucide:play",
  ic_stop: "lucide:square",
  ic_volume: "lucide:volume-2",
  ic_mic: "lucide:mic",
  ic_navigation: "lucide:navigation-2",
  ic_droplet: "lucide:droplet",
  ic_flame: "lucide:flame",
  // USB drive tab (phase 2, docs/DISENO_PENDRIVE.md)
  ic_drive: "lucide:hard-drive",
  ic_folder: "lucide:folder-open",
  ic_book: "lucide:book-open",
  ic_map: "lucide:map",
  ic_mountain: "lucide:mountain",
  ic_minus: "lucide:minus",
  ic_layers: "lucide:layers",
  ic_route: "lucide:route",
  ic_bot: "lucide:bot",
  ic_package: "lucide:package",
  ic_file: "lucide:file",
  ic_external: "lucide:external-link",
  ic_shield_check: "lucide:shield-check",
  ic_download: "lucide:download",
  ic_wifi: "lucide:wifi",
  ic_battery_charging: "lucide:battery-charging",
  ic_bell: "lucide:bell",
  ic_refresh: "lucide:refresh-cw",
  // Messages (F6-F7, docs/DISENO_COMUNICACION.md)
  tool_messages: "lucide:mail",
  ic_qr: "lucide:qr-code",
  ic_camera: "lucide:camera",
  ic_image: "lucide:image",
  ic_paste: "lucide:clipboard-paste",
  ic_user_plus: "lucide:user-plus",
  ic_users: "lucide:users",
  ic_send: "lucide:send",
  ic_check_circle: "lucide:circle-check",
  ic_inbox: "lucide:inbox",
  // Tools pack (F30-F34)
  tool_barometer: "lucide:gauge",
  tool_sunmoon: "lucide:sunrise",
  tool_stars: "lucide:sparkles",
  tool_level: "lucide:triangle-right",
  tool_steps: "lucide:footprints",
  tool_lightalarm: "lucide:siren",
  tool_pantry: "lucide:archive",
  tool_diary: "lucide:notebook-text",
  // Home v2 (H1)
  ic_moon: "lucide:moon",
  ic_settings: "lucide:settings",
  ic_search: "lucide:search",
  // Home v3 (H2): one larger illustration per guide block (48x48, brand/icons/block_*.svg)
  block_emergencias: "brand:block_emergencias",
  block_salud: "brand:block_salud",
  block_agua_comida: "brand:block_agua_comida",
  block_refugio: "brand:block_refugio",
  block_comunicar: "brand:block_comunicar",
  block_largo_plazo: "brand:block_largo_plazo",
  block_prepararse: "brand:block_prepararse",
};

const num = (v, d = 0) => (v == null ? d : parseFloat(v));
const attrs = (tag) => Object.fromEntries([...tag.matchAll(/([\w:-]+)\s*=\s*"([^"]*)"/g)].map((m) => [m[1], m[2]]));

function shapeToPath(name, a) {
  switch (name) {
    case "path": return a.d;
    case "circle": case "ellipse": {
      const cx = num(a.cx), cy = num(a.cy), rx = num(a.rx ?? a.r), ry = num(a.ry ?? a.r);
      return `M${cx - rx},${cy}a${rx},${ry} 0 1,0 ${rx * 2},0a${rx},${ry} 0 1,0 ${-rx * 2},0z`;
    }
    case "rect": {
      const x = num(a.x), y = num(a.y), w = num(a.width), h = num(a.height);
      let rx = Math.min(num(a.rx ?? a.ry), w / 2), ry = Math.min(num(a.ry ?? a.rx), h / 2);
      if (!rx) return `M${x},${y}h${w}v${h}h${-w}z`;
      return `M${x + rx},${y}h${w - 2 * rx}a${rx},${ry} 0 0 1 ${rx},${ry}v${h - 2 * ry}a${rx},${ry} 0 0 1 ${-rx},${ry}` +
        `h${-(w - 2 * rx)}a${rx},${ry} 0 0 1 ${-rx},${-ry}v${-(h - 2 * ry)}a${rx},${ry} 0 0 1 ${rx},${-ry}z`;
    }
    case "line": return `M${num(a.x1)},${num(a.y1)}L${num(a.x2)},${num(a.y2)}`;
    case "polyline": case "polygon": {
      const p = (a.points || "").trim().split(/[\s,]+/).map(Number);
      let d = "";
      for (let i = 0; i + 1 < p.length; i += 2) d += (i ? "L" : "M") + p[i] + "," + p[i + 1];
      return name === "polygon" ? d + "z" : d;
    }
  }
  return null;
}

function convert(svg, title) {
  const root = attrs(svg.match(/<svg\b[^>]*>/)[0]);
  const [, , vw, vh] = (root.viewBox || "0 0 24 24").split(/[\s,]+/).map(Number);
  const strokeW = root["stroke-width"] || "2";
  const paths = [];
  for (const m of svg.matchAll(/<(path|circle|ellipse|rect|line|polyline|polygon)\b([^>]*)\/?>/g)) {
    const a = attrs(m[0]);
    const d = shapeToPath(m[1], a);
    if (!d) continue;
    const filled = a.fill && a.fill !== "none";
    paths.push(
      `    <path\n        android:pathData="${d}"\n` +
      `        android:fillColor="${filled ? "#FF000000" : "#00000000"}"\n` +
      `        android:strokeColor="#FF000000"\n        android:strokeWidth="${a["stroke-width"] || strokeW}"\n` +
      `        android:strokeLineCap="round"\n        android:strokeLineJoin="round" />`
    );
  }
  return `<?xml version="1.0" encoding="utf-8"?>\n<!-- ${title}. Generated by tools/svg-to-vector.mjs -->\n` +
    `<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="24dp"\n    android:height="24dp"\n` +
    `    android:viewportWidth="${vw}"\n    android:viewportHeight="${vh}">\n${paths.join("\n")}\n</vector>\n`;
}

fs.mkdirSync(out, { recursive: true });
let n = 0;
for (const [name, src] of Object.entries(ICONS)) {
  const [kind, id] = src.split(":");
  const file = kind === "brand" ? path.join(brandIcons, id + ".svg") : lucideDir && path.join(lucideDir, id + ".svg");
  if (!file || !fs.existsSync(file)) { console.warn(`[svg-to-vector] skip ${name}: ${src} not found`); continue; }
  const title = kind === "brand" ? `OffArk brand icon '${id}'` : `Lucide '${id}' (ISC License, lucide.dev)`;
  fs.writeFileSync(path.join(out, name + ".xml"), convert(fs.readFileSync(file, "utf8"), title));
  n++;
}
console.log(`[svg-to-vector] ${n} icons -> ${path.relative(repo, out)}`);
