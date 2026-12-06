#!/usr/bin/env node
// Builds the star catalogue of the "Estrellas" tool (BACKLOG F31) from the Yale Bright Star
// Catalogue, 5th Revised Ed. (Hoffleit & Warren 1991; NASA ADC / CDS catalogue V/50), which is
// public domain (data published by NASA's Astronomical Data Center, no restrictions).
//
//   node tools/stars/build-stars.mjs [--bsc <bsc5.dat or bsc5.dat.gz>] [--mag 4.5]
//
// Without --bsc it downloads http://tdc-www.harvard.edu/catalogs/bsc5.dat.gz (same file as CDS
// V/50 catalog.gz) and checks its SHA-256. Output (committed, re-run only to change the data):
//   app/composeApp/src/commonMain/kotlin/org/offark/app/tools/algo/StarData.kt
//
// Kept: every star with V <= --mag, plus every star used by a constellation line. Positions are
// J2000 (the app precesses them to the date). Constellation lines are written here by hand from
// Bayer designations (facts: which bright stars form the usual figure); only the figures that help
// to find north or south. No third-party code or figure data was used.

import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";
import crypto from "node:crypto";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const repo = path.resolve(here, "../..");
const args = process.argv.slice(2);
const arg = (n, d) => { const i = args.indexOf(n); return i >= 0 ? args[i + 1] : d; };
const URL_GZ = "http://tdc-www.harvard.edu/catalogs/bsc5.dat.gz";
const SHA256_GZ = "0471ced07fc241e625613baa689b2fa5f4b59fd733f731003e57d2d436036cdb";
const MAG = Number(arg("--mag", "4.5"));
const OUT = path.join(repo, "app/composeApp/src/commonMain/kotlin/org/offark/app/tools/algo/StarData.kt");

// Constellation figures: polylines of Bayer designations as written in the BSC ("Alp UMa",
// "Alp1Cru" with the superscript digit). Each polyline is drawn as consecutive segments.
const FIGURES = {
  // Big Dipper (the "Carro"): Alkaid-Mizar-Alioth-Megrez-Phecda-Merak-Dubhe-Megrez
  UMA: [["Eta UMa", "Zet UMa", "Eps UMa", "Del UMa", "Gam UMa", "Bet UMa", "Alp UMa", "Del UMa"]],
  // Little Dipper, ending at Polaris
  UMI: [["Alp UMi", "Del UMi", "Eps UMi", "Zet UMi", "Eta UMi", "Gam UMi", "Bet UMi", "Zet UMi"]],
  // Cassiopeia "W"
  CAS: [["Eps Cas", "Del Cas", "Gam Cas", "Alp Cas", "Bet Cas"]],
  // Orion: shoulders, belt, knees, head
  ORI: [
    ["Alp Ori", "Gam Ori"],
    ["Del Ori", "Eps Ori", "Zet Ori"],
    ["Alp Ori", "Zet Ori", "Kap Ori"],
    ["Gam Ori", "Del Ori", "Bet Ori"],
    ["Alp Ori", "Lam Ori", "Gam Ori"],
  ],
  // Southern Cross: long bar (Gacrux-Acrux) and short bar (Mimosa-Delta)
  CRU: [["Gam Cru", "Alp1Cru"], ["Bet Cru", "Del Cru"]],
  // Pointers: Alpha and Beta Centauri
  CEN: [["Alp1Cen", "Bet Cen"]],
  // Scorpius: head and the curved tail
  SCO: [
    ["Bet1Sco", "Del Sco", "Pi  Sco"],
    ["Del Sco", "Sig Sco", "Alp Sco", "Tau Sco", "Eps Sco", "Mu 1Sco", "Zet2Sco", "Eta Sco", "The Sco", "Iot1Sco", "Kap Sco", "Lam Sco"],
  ],
};

async function loadCatalogue() {
  const local = arg("--bsc", null);
  let buf;
  if (local) buf = fs.readFileSync(local);
  else {
    const res = await fetch(URL_GZ);
    if (!res.ok) throw new Error("download failed: " + res.status);
    buf = Buffer.from(await res.arrayBuffer());
    const sha = crypto.createHash("sha256").update(buf).digest("hex");
    if (sha !== SHA256_GZ) throw new Error("unexpected SHA-256 " + sha);
  }
  if (buf[0] === 0x1f && buf[1] === 0x8b) buf = zlib.gunzipSync(buf);
  return buf.toString("latin1").split(/\r?\n/).filter((l) => l.length > 100);
}

// Byte columns from the V/50 ReadMe (1-based, inclusive).
const col = (l, a, b) => l.substring(a - 1, b);

function parse(line) {
  const hr = Number(col(line, 1, 4));
  const bayer = col(line, 8, 14); // Bayer letter (3) + superscript (1) + constellation (3)
  const raH = col(line, 76, 77), raM = col(line, 78, 79), raS = col(line, 80, 83);
  const deSign = col(line, 84, 84), deD = col(line, 85, 86), deM = col(line, 87, 88), deS = col(line, 89, 90);
  const v = col(line, 103, 107).trim();
  if (!raH.trim() || !v) return null; // a few novae / non-stellar entries have no position or V
  const ra = (Number(raH) + Number(raM) / 60 + Number(raS) / 3600) * 15;
  const dec = (deSign === "-" ? -1 : 1) * (Number(deD) + Number(deM) / 60 + Number(deS) / 3600);
  return { hr, bayer, ra, dec, mag: Number(v) };
}

const stars = (await loadCatalogue()).map(parse).filter(Boolean);
const byBayer = new Map();
for (const s of stars) {
  if (s.bayer.trim().length < 6) continue;
  const prev = byBayer.get(s.bayer); // a few designations repeat (close companions): keep the brightest
  if (!prev || s.mag < prev.mag) byBayer.set(s.bayer, s);
}
const find = (name) => {
  const key = name.length === 7 ? name : name.padEnd(7);
  const s = byBayer.get(key);
  if (!s) throw new Error("star not found: " + name);
  return s;
};

const figures = {};
const needed = new Set();
for (const [id, lines] of Object.entries(FIGURES)) {
  figures[id] = lines.map((l) => l.map((n) => { const s = find(n); needed.add(s.hr); return s.hr; }));
}
const kept = stars.filter((s) => s.mag <= MAG || needed.has(s.hr)).sort((a, b) => a.hr - b.hr);

// "hr ra dec mag" with ra/dec in millidegrees and mag in hundredths, records split by ';'.
const recs = kept.map((s) => [s.hr, Math.round(s.ra * 1000), Math.round(s.dec * 1000), Math.round(s.mag * 100)].join(" "));
const chunks = [];
let cur = [];
for (const r of recs) { cur.push(r); if (cur.join(";").length > 12000) { chunks.push(cur.join(";")); cur = []; } }
if (cur.length) chunks.push(cur.join(";"));

const kt = `package org.offark.app.tools.algo

// GENERATED by tools/stars/build-stars.mjs from the Yale Bright Star Catalogue, 5th Revised Ed.
// (Hoffleit & Warren 1991, NASA ADC / CDS V/50; public domain). Do not edit by hand.
// ${kept.length} stars (V <= ${MAG} plus the constellation figures), J2000 positions.

internal object StarData {
    const val MAG_LIMIT = ${MAG}

    /** "hr raMilliDeg decMilliDeg magHundredths" records separated by ';'. */
    val RECORDS: List<String> = listOf(
${chunks.map((c) => `        "${c}",`).join("\n")}
    )

    /** Constellation figures: polylines of HR numbers. */
    val FIGURES: Map<String, List<IntArray>> = mapOf(
${Object.entries(figures).map(([id, ls]) => `        "${id}" to listOf(${ls.map((l) => `intArrayOf(${l.join(", ")})`).join(", ")}),`).join("\n")}
    )
}
`;
fs.writeFileSync(OUT, kt);
console.log(`${kept.length} stars, ${Object.keys(figures).length} figures, ${Buffer.byteLength(kt)} bytes -> ${path.relative(repo, OUT)}`);
