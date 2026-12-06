// node --test builder/make-manifest.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { typeOf, matchCatalog, prettyTitle, loadCatalog, buildManifest, validate, sha256File, canonicalProfile } from "./make-manifest.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const { items: catalog } = loadCatalog(path.join(here, "..", "catalog", "manifest.yaml"));

test("types by extension", () => {
  assert.equal(typeOf("zim/a_2026-10.zim"), "zim");
  assert.equal(typeOf("zim/a.zimaa"), "zim");
  assert.equal(typeOf("maps/x.obf"), "obf");
  assert.equal(typeOf("r.GPX"), "gpx");
  assert.equal(typeOf("ai/m.gguf"), "gguf");
  assert.equal(typeOf("docs/LEEME.txt"), "doc");
  assert.equal(typeOf("x.bin"), "other");
});

test("catalogue matching", () => {
  assert.equal(matchCatalog("zim/wikipedia_es_medicine_maxi_2026-10.zim", "zim", catalog)?.id, "wikipedia_es_med");
  assert.equal(matchCatalog("zim/wikipedia_es_all_nopic_2026-10.zim", "zim", catalog)?.id, "wikipedia_es_nopic");
  assert.equal(matchCatalog("zim/unknown_2026-10.zim", "zim", catalog), null);
  assert.equal(matchCatalog("apk/OffArk-1.0.apk", "apk", catalog)?.id, "offark_apk");
  // Other apps left the catalogue (21 nov 2026): OffArk opens everything itself.
  assert.equal(matchCatalog("apk/Kiwix.apk", "apk", catalog), null);
  assert.equal(matchCatalog("ai/google_gemma-3-1b-it-Q4_K_M.gguf", "gguf", catalog)?.id, "gemma3_1b");
  // The three tiers of the local AI pack and the optional Phi-4 mini (23 nov 2026)
  assert.equal(matchCatalog("ai/qwen2.5-0.5b-instruct-q4_k_m.gguf", "gguf", catalog)?.id, "qwen25_0_5b");
  assert.equal(matchCatalog("ai/qwen2.5-1.5b-instruct-q4_k_m.gguf", "gguf", catalog)?.id, "qwen25_1_5b");
  assert.equal(matchCatalog("ai/Qwen_Qwen3-4B-Instruct-2507-Q4_K_M.gguf", "gguf", catalog)?.id, "qwen3_4b_2507");
  assert.equal(matchCatalog("ai/Qwen3-4B-Instruct-2507-Q4_K_M.gguf", "gguf", catalog)?.id, "qwen3_4b_2507");
  assert.equal(matchCatalog("ai/microsoft_Phi-4-mini-instruct-Q4_K_M.gguf", "gguf", catalog)?.id, "phi4_mini");
  assert.equal(matchCatalog("ai/Llama-3.2-3B-Instruct-Q4_K_M.gguf", "gguf", catalog)?.id, "llama32_3b");
  assert.equal(prettyTitle("zim/wikipedia_es_medicine_maxi_2026-10.zim"), "wikipedia es medicine maxi");
});

test("builds a valid manifest from a fake drive", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "offark-"));
  const d = path.join(root, "OffArk");
  for (const [p, c] of [["zim/zimgit-water_en_2024-08.zim", "w"], ["maps/gpx/r.gpx", "<gpx/>"], ["apk/OffArk-1.0.apk", "x"], ["../outside.txt", "no"]]) {
    fs.mkdirSync(path.dirname(path.join(d, p)), { recursive: true });
    fs.writeFileSync(path.join(d, p), c);
  }
  const { manifest } = await buildManifest(d, { catalog, profile: "esencial" });
  assert.deepEqual(validate(manifest), []);
  assert.equal(manifest.items.length, 3);
  const water = manifest.items.find((i) => i.id === "water_en");
  assert.equal(water.name, "zimgit-water_en");
  assert.equal(water.critical, true);
  assert.equal(water.sha256, await sha256File(path.join(d, "zim/zimgit-water_en_2024-08.zim")));
  assert.equal(water.open_with, undefined); // read inside OffArk, no other app
  assert.equal(manifest.items.find((i) => i.type === "apk").package, "org.offark.app");
  fs.rmSync(root, { recursive: true, force: true });
});

test("old 'total' profile is written as 'completo'", async () => {
  assert.equal(canonicalProfile("total"), "completo");
  assert.equal(canonicalProfile("esencial"), "esencial");
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "offark-"));
  const d = path.join(root, "OffArk");
  fs.mkdirSync(d, { recursive: true });
  const { manifest } = await buildManifest(d, { catalog, profile: "total", hash: false });
  assert.equal(manifest.profile, "completo");
  fs.rmSync(root, { recursive: true, force: true });
});

test("validate rejects bad entries", () => {
  const errs = validate({ format: 1, items: [{ id: "a", type: "zim", path: "../x", size: 1 }, { id: "a", type: "nope", path: "y", size: -1 }] });
  assert.ok(errs.some((e) => e.includes("path")));
  assert.ok(errs.some((e) => e.includes("duplicated")));
  assert.ok(errs.some((e) => e.includes("type")));
  assert.ok(errs.some((e) => e.includes("size")));
});

test("pmtiles map zones: type, header, date, title", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "offark-"));
  const d = path.join(root, "OffArk");
  fs.mkdirSync(path.join(d, "maps"), { recursive: true });
  const h = Buffer.alloc(200);
  h.write("PMTiles", 0, "latin1"); h[7] = 3; h[99] = 1; h[100] = 0; h[101] = 14;
  [-38000000, 403600000, -36000000, 405000000].forEach((v, i) => h.writeInt32LE(v, 102 + 4 * i));
  fs.writeFileSync(path.join(d, "maps", "madrid-ciudad_2026-11-17.pmtiles"), h);
  fs.writeFileSync(path.join(d, "maps", "mundo-basico_2026-11-17.pmtiles"), h);
  const { items: cat, regions } = loadCatalog(path.join(here, "..", "catalog", "manifest.yaml"));
  const { manifest, warnings } = await buildManifest(d, { catalog: cat, regions, hash: false });
  assert.deepEqual(validate(manifest), []);
  assert.equal(typeOf("maps/x.pmtiles"), "pmtiles");
  const m = manifest.items.find((i) => i.path.includes("madrid"));
  assert.equal(m.type, "pmtiles");
  assert.equal(m.title, "Madrid (ciudad)");
  assert.deepEqual(m.bbox, [-3.8, 40.36, -3.6, 40.5]);
  assert.equal(m.maxzoom, 14);
  assert.equal(m.date, "2026-11-17");
  assert.equal(m.license, "ODbL-1.0");
  assert.equal(manifest.items.find((i) => i.path.includes("mundo")).id, "maps_world_basic");
  assert.ok(!warnings.some((w) => w.includes("not in catalog")));
  fs.rmSync(root, { recursive: true, force: true });
});
