// node --test builder/make-maps.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import { parseZone, buildDate, reliefZoom } from "./make-maps.mjs";
import { matchCatalog, loadCatalog } from "./make-manifest.mjs";
import path from "node:path";
import { fileURLToPath } from "node:url";

test("zone specs", () => {
  assert.deepEqual(parseZone("madrid-ciudad=-3.8,40.36,-3.6,40.5", 14), { name: "madrid-ciudad", bbox: [-3.8, 40.36, -3.6, 40.5], maxzoom: 14 });
  assert.equal(parseZone("x=0,0,1,1:12", 14).maxzoom, 12);
  assert.throws(() => parseZone("x=1,0,0,1", 14));
  assert.throws(() => parseZone("bad name=0,0,1,1", 14));
  assert.equal(buildDate("20261117.pmtiles"), "2026-11-17");
});

test("relief (F5): zoom by area, as the app, and its catalogue item", () => {
  assert.equal(reliefZoom([-3.8, 40.36, -3.6, 40.5]), 12); // Madrid ciudad
  assert.equal(reliefZoom([-4.58, 39.88, -3.05, 41.17]), 12); // Comunidad de Madrid
  assert.equal(reliefZoom([-9.6, 36.9, -6.1, 42.2]), 11); // Portugal
  assert.equal(reliefZoom([-9.4, 35.9, 4.4, 43.9]), 10); // España peninsular
  const here = path.dirname(fileURLToPath(import.meta.url));
  const { items } = loadCatalog(path.join(here, "..", "catalog", "manifest.yaml"));
  assert.equal(matchCatalog("maps/madrid-ciudad-relieve_2026-11-19.pmtiles", "pmtiles", items)?.id, "maps_relief");
  assert.equal(matchCatalog("maps/madrid-ciudad_2026-11-17.pmtiles", "pmtiles", items)?.id, "maps_zone");
});
