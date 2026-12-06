// node --test builder/*.test.mjs  (tools/build-catalog.mjs: catalog/manifest.yaml -> the app's catalog.json)
import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { parseYaml } from "../tools/lib/mini-yaml.mjs";
import { buildCatalog, AI_TIERS, APP_LANGS } from "../tools/build-catalog.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const yaml = () => parseYaml(fs.readFileSync(path.join(here, "..", "catalog", "manifest.yaml"), "utf8"));

test("the real catalogue builds", () => {
  const c = buildCatalog(yaml());
  assert.deepEqual(Object.keys(c.profiles), ["esencial", "completo"]);
});

test("local AI is its own pack with three tiers, in no profile", () => {
  const c = buildCatalog(yaml());
  const ai = c.items.filter((it) => (it.profiles ?? []).includes("ia"));
  assert.deepEqual(ai.map((it) => [it.tier, it.id]), [["basica", "qwen25_0_5b"], ["media", "qwen25_1_5b"], ["avanzada", "qwen3_4b_2507"]]);
  for (const it of c.items.filter((i) => i.type === "gguf")) {
    for (const p of ["esencial", "completo"]) assert.ok(!(it.profiles ?? []).includes(p), `${it.id} in ${p}`);
    for (const l of APP_LANGS) assert.ok(c.item_text[it.id]?.[l], `${it.id}: text in ${l}`);
  }
  // Optional ones: by hand only ("Avanzado"), with their licence note
  for (const id of ["gemma3_1b", "llama32_3b", "phi4_mini"]) {
    const it = c.items.find((i) => i.id === id);
    assert.ok(it.optional && it.profiles.length === 0 && it.license_note, id);
  }
  assert.deepEqual(AI_TIERS, ["basica", "media", "avanzada"]);
});

test("completo carries every translator, whatever the language", () => {
  const c = buildCatalog(yaml());
  assert.deepEqual(c.profiles.completo.any_language, ["mt"]);
  assert.equal(c.profiles.esencial.any_language, undefined);
  for (const it of c.items.filter((i) => i.type === "mt")) assert.ok(it.profiles.includes("completo"), it.id);
});

test("broken AI entries are refused", () => {
  const bad = (edit, msg) => { const y = yaml(); edit(y); assert.throws(() => buildCatalog(y), msg); };
  const q = (y, id) => y.items.find((i) => i.id === id);
  bad((y) => { q(y, "qwen3_4b_2507").tier = "media"; }, /already taken/);
  bad((y) => { q(y, "qwen3_4b_2507").tier = "maxima"; }, /tier must be one of/);
  bad((y) => { delete q(y, "qwen3_4b_2507").tier; }, /tier must be one of/);
  bad((y) => { q(y, "qwen25_1_5b").profiles = ["ia", "completo"]; }, /no other profile/);
  bad((y) => { q(y, "gemma3_1b").tier = "basica"; }, /tier without profiles/);
  bad((y) => { delete q(y, "qwen3_4b_2507").sha256; }, /pinned/);
  bad((y) => { q(y, "qwen3_4b_2507").revision = "main"; }, /pinned/);
  bad((y) => { q(y, "qwen25_0_5b").ram_gb = 9; }, /ram_gb must grow/);
  bad((y) => { q(y, "qwen25_0_5b").profiles = ["iA"]; }, /unknown profile/);
  bad((y) => { delete y.item_text.qwen3_4b_2507; }, /item_text.qwen3_4b_2507: missing/);
  bad((y) => { delete y.item_text.qwen3_4b_2507.pt; }, /missing pt/);
  bad((y) => { y.profiles.ia = { max_gb: 4 }; }, /pseudo-profile/);
  bad((y) => { y.profiles.completo.any_language = ["mtx"]; }, /unknown type/);
});

test("total was merged into completo (29 nov 2026): the technical books are optional", () => {
  const c = buildCatalog(yaml());
  const tech = c.items.find((i) => i.id === "gutenberg_en_tech");
  assert.deepEqual(tech.profiles, []);
  assert.ok(tech.optional && !tech.third_party && !tech.license_check && tech.license === "PD-US");
  assert.deepEqual(c.items.find((i) => i.id === "gutenberg_en_fiction").profiles, ["ocio"]);
  const y = yaml();
  y.items.find((i) => i.id === "gutenberg_en_tech").profiles = ["total"];
  assert.throws(() => buildCatalog(y), /unknown profile total/);
});
