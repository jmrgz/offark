# OffArk builder (PC)

Prepares an OffArk USB drive ("Mi kit") on a computer. Design: [`docs/DISENO_PENDRIVE.md`](../docs/DISENO_PENDRIVE.md).

There are two ways to fill a kit, and they make **the same kit**: the phone ("Preparar Mi kit",
docs/BACKLOG.md F4b) and the PC program below (F4/F37). A kit can be started on one and finished on
the other: both read and write the same `offark-manifest.json`, `.offark-hashcache.json` and
`.offark-sources.json`.

## Preparar el pendrive desde el PC (para cualquiera)

**Descargar → descomprimir → doble clic.** No hay que instalar nada: cada zip lleva su propio Java.

1. Descarga el zip de tu sistema de la página de *Releases* del proyecto en GitHub:
   - Windows: `OffArk-preparar-kit-windows-x64.zip` (unos 36 MB)
   - Mac con chip Apple: `OffArk-preparar-kit-macos-arm64.zip` · Mac Intel: `OffArk-preparar-kit-macos-x64.zip`
   - Linux: `OffArk-preparar-kit-linux-x64.zip`
2. Descomprímelo (clic derecho → *Extraer todo* en Windows) en cualquier carpeta del PC.
3. Conecta el pendrive (mejor formateado en **exFAT**: los archivos de más de 4 GB no caben en FAT32).
4. Doble clic en **`Preparar kit.cmd`** (Windows), **`Preparar kit.command`** (Mac; la primera vez:
   clic derecho → *Abrir* → *Abrir*, porque no está firmado por Apple) o `preparar-kit.sh` (Linux,
   desde una terminal: `./preparar-kit.sh`).
5. Responde a las preguntas: pendrive, pack (esencial / completo / solo mapas), idiomas,
   mapas (cualquier país, región, ciudad o continente, o "lat,lon,km"), extras, los packs aparte de Ocio y de IA local
   (ninguna, básica, media, avanzada o las tres) y si preparar la
   búsqueda en el texto. Antes de descargar enseña cada archivo, su tamaño, el total y el espacio libre
   del pendrive, y pregunta si empezar. Hace falta internet.

Se puede **parar en cualquier momento** (cerrar la ventana o Ctrl+C): al abrirlo otra vez sigue donde
iba (lo a medias se reanuda, lo terminado no se vuelve a bajar). Para **poner al día** un kit ya
hecho (en el PC o en el móvil), ábrelo y elige *Actualizar*: solo baja lo que cambió o falta.

Al terminar, además, **prepara la búsqueda dentro del texto** de cada biblioteca (`<archivo>.zim.offark-idx`
junto al ZIM, F44 fase C), para que los móviles no tengan que hacerlo: unos 0,2–0,4 s por MB de ZIM en un
PC normal (Wikipedia en español sin imágenes, 13 GB: alrededor de una hora).

Windows SmartScreen puede avisar la primera vez ("Windows protegió su PC"): *Más información* →
*Ejecutar de todas formas* (el programa no está firmado).

## Same thing with options (scripts, a console)

The launcher takes options (`--ayuda` / `--help` lists them all; Spanish names with English aliases):

```bat
"Preparar kit.cmd" E:\ --perfil esencial --idiomas es,en --zona comunidad-madrid --si
"Preparar kit.cmd" E:\ --perfil ninguno --zona Francia --zona "pueblo=-4.10,40.60,-3.90,40.75" --alrededor 40.42,-3.70,50
"Preparar kit.cmd" E:\ --actualizar --si           :: the last choices again: only what changed
"Preparar kit.cmd" E:\ --perfil completo --simular :: sizes and free space; downloads and writes nothing
"Preparar kit.cmd" E:\ --solo-indices              :: only the text search of the ZIMs already there (offline)
"Preparar kit.cmd" --lista                         :: packs, languages, catalogue items for --anadir/--quitar
"Preparar kit.cmd" --buscar-zona soria             :: places for --zona
```

| Option | Meaning |
|---|---|
| `DESTINO` | The drive (`E:\`, `/media/usb`) or its `OffArk` folder; `OffArk/` is created inside a drive |
| `--perfil esencial/completo/ninguno` | Libraries and apps of `catalog/manifest.yaml` (`ninguno` = maps only). The old `total` still works and means `completo` (merged 29 nov 2026); the English Gutenberg technical books go with `--anadir gutenberg_en_tech` |
| `--idiomas es,en` | Library languages (default `es,en`) |
| `--zona X` | A place of the app's world list (id or Spanish/English name: country, region, city, continent, `todo-el-mundo`), a catalogue region, or `name=W,S,E,N[:zoom]`. Repeatable. Same zone, zoom and file name the phone would cut |
| `--alrededor LAT,LON[,KM]` | "Mi zona actual" of the phone: a square around a point (50 km by default) |
| `--mapa-mundo` / `--sin-mapa-mundo` | Basic world map (z0–6, in every pack; off by default with `ninguno`) |
| `--ocio` | Plus the separate Leisure pack (free books and novels in the chosen languages), like the phone's switch |
| `--ia basica/media/avanzada/todas` | Plus the separate local AI pack (no pack carries an AI): basic Qwen2.5 0.5B (0.49 GB, phones with 3 GB of RAM), medium Qwen2.5 1.5B (1.12 GB, 4 GB), advanced Qwen3 4B Instruct 2507 (2.50 GB, 8 GB), or all three for a drive that goes to phones of every size. English aliases `--ai basic/medium/advanced/all`. The guided mode asks it too |
| `--anadir ID,…` / `--quitar ID,…` | Catalogue items on top of the pack / left out ("Avanzado" on the phone) |
| `--apk-offark RUTA` | The OffArk APK copied into `apk/` (the phone copies its own installed APK). If not given: an `offark*.apk` already in the kit or next to the launcher; otherwise that item is skipped (and any copy already there is kept) |
| `--actualizar` | Reuse the choices saved in `OffArk/.offark-kitpc.json`; for a kit made on the phone they are read from its manifest (pack, extra items, languages, map zones from each PMTiles header) |
| `--simular` · `--sin-indices` · `--solo-indices` · `--si` · `--lang es/en` · `--etiqueta` · `--catalogo` | Dry run · no full-text index · only indexes + manifest · do not ask · message language · `volume_label` · another `catalog.json` |

Exit code: 0 done, 3 something is missing (failed or did not fit: run it again), 4 no network
(run it again), 2 bad options, 1 error, 130 stopped.

### What it does (the phone's code, not a copy)

The PC program **is the phone's kit engine** (`org.offark.app.kit`: `KitPlanner`, `KitRunner`, `KitHttp`,
`KitSourceParsers`, `PmtilesExtractPlan`, `KitManifest`) and the phone's full-text index builder
(`ZimTextBuilder`), run on the JVM, plus a small console front end in `app/composeApp/src/pcBuilder`
(`org.offark.app.kit.pc`). So, exactly as on the phone:

1. Plan from the catalogue: pack + languages + zones + extras, critical items first.
2. Resolve each file (Kiwix listings + `.meta4`/`.sha256`, GitHub releases with digest, F-Droid, listings,
   Hugging Face, Protomaps daily build), with the official mirrors and the `alt` sources (F37). What is
   already in the kit (same name and size, same hash) is "ya está"; an older version is "actualizar".
3. Show every file with its size, the total to download, the free space and the file system; what does not
   fit is left out in plan order; files over 4 GB are left out on FAT32 with the reason.
4. Download into `<file>.part` with `Range` resume (also across mirrors when there is a SHA-256), check the
   SHA-256 the source publishes and the pinned APK signer (`signer_sha256`, verified with apksig, the library
   behind `apksigner`), then rename. A copy that fails a check is deleted and the next source is tried. The
   older version (and its full-text index) is deleted only when the new one is complete and verified. Map
   zones are cut from the Protomaps planet build with HTTP range requests (identical tile by tile to
   `pmtiles extract`); a zone less than 30 days old is kept.
5. Build the full-text index of every ZIM that lacks a current one (resumable: its work folder is the hidden
   `OffArk/.offark-work/`).
6. Write `offark-manifest.json` (`builder: "offark-builder-pc <version>"`), `.offark-hashcache.json` and
   `.offark-sources.json`, the same files the phone writes (`PcKitEndToEndTest` checks the manifest is
   identical to the phone's for the same folder).

### Building it (developers)

From the repository (needs JDK 17+, the Android SDK and Node, like the app):

```bash
builder/preparar-kit.sh [options]            # Linux, macOS, Git Bash: builds the jar if needed and runs it
builder\preparar-kit.cmd [options]           # Windows, same
cd app && ./gradlew :composeApp:kitPcJar     # -> composeApp/build/kitpc/offark-kit-pc.jar  (java -jar, Java 17+)
cd app && ./gradlew :composeApp:kitPcDist    # -> composeApp/build/kitpc/OffArk-preparar-kit-<os>-<arch>.zip
```

`kitPcDist` makes the zip for the OS it runs on: jlink trims a Java runtime (java.base, jdk.unsupported,
jdk.crypto.ec, jdk.charsets, jdk.localedata en/es: ~28 MB) from a full JDK 17+ with `jmods/`
(`-Poffark.jdk=<path>`, `JAVA_HOME` or the JDK running Gradle). The launchers and `LEEME.txt` of the zip are
in `builder/zip/`. The workflow `.github/workflows/kit-pc.yml` builds the four zips on a version tag (`v*`
or `kit-pc-v*`) and attaches them to the GitHub Release.

Why on the JVM and not in JavaScript: one implementation of the downloads, checks and manifest for phone
and PC, no drift. The program is compiled with the app's unit tests (the project's JVM compilation of the
Android code, like `:composeApp:zimTextIndex`) and never goes into the APK; a separate JVM target would need
JVM versions of the ~55 `expect` declarations of the app and a desktop Compose setup.

## make-manifest.mjs and make-maps.mjs (older, still work)

The first PC steps, kept for scripts: `make-manifest.mjs` writes the manifest of a drive filled by hand,
`make-maps.mjs` cuts map zones with the `pmtiles` CLI. The program above does both. If you change the
manifest logic in `make-manifest.mjs`, change `app/.../kit/KitManifest.kt` too: `KitManifestEqualityTest`
runs this script and the app on the same fake kit and compares the output.

## make-manifest.mjs

```bash
node builder/make-manifest.mjs <driveFolder> [--profile esencial|completo] [--no-hash]
                                             [--catalog catalog/manifest.yaml] [--label OFFARK] [--dry-run]
```

| Option | Meaning |
|---|---|
| `<driveFolder>` | The `OffArk/` folder, or the drive root that contains it (`E:\`) |
| `--profile` | Profile from `catalog/manifest.yaml`. It also lists the catalogue items of that profile that are missing |
| `--no-hash` | Skip SHA-256 (fast trial run). The app then cannot verify those files |
| `--dry-run` | Print the manifest instead of writing it |

What it does:

1. Walks every file in `OffArk/` (hidden files, `*.part` and `*.tmp` are skipped).
2. Type by extension: `.zim` `.pmtiles` `.obf` `.gpx` `.kml/.kmz` `.gguf` `.apk` `.pdf` docs (`.txt .md .html .epub`…); files in `lang/` are `lang`, files in `translate/` are `mt` (translation models, Tools → Traducir); the rest `other`.
3. Matches each file to `catalog/manifest.yaml`:
   - ZIM: the longest catalogue `name` that is a prefix of the file name (`wikipedia_es_medicine_maxi` → `wikipedia_es_medicine_maxi_2026-10.zim`). The app uses `name` to resolve the `usb: - zim: <name>` links of guides.
   - APK and GGUF: the catalogue `match` regular expression (case-insensitive).
   - Unknown files are still listed, with id `file:<path>`.
4. SHA-256, streamed (any size; about 1 GB/s from an SSD, much slower from USB 2.0). Results are cached in `OffArk/.offark-hashcache.json` by path + size + mtime, so the next run only hashes what changed.
5. APKs: if the Android SDK build-tools are found (`ANDROID_HOME`, `ANDROID_SDK_ROOT` or `%LOCALAPPDATA%\Android\Sdk`), `aapt2 dump badging` gives `package`/`version_code`/`version_name` and `apksigner verify --print-certs` gives `signer_sha256`. Without them the package comes from the catalogue.
6. Warns about files over 4 GB (they need exFAT) and about files the catalogue does not know.
7. Checks the result and writes it atomically (`.tmp` then rename).

It only writes `offark-manifest.json` and the hash cache. It never changes the content.

## Drive layout

```
OffArk/                    ← the folder the user picks on the phone
├── offark-manifest.json   written by this script
├── zim/        *.zim                 (alias: zims/)
├── maps/       *.pmtiles (OffArk map zones, make-maps.mjs; <zone>-relieve_<date>.pmtiles = relief, --relief) · osmand/*.obf · gpx/*.gpx
├── ai/         *.gguf
├── apk/        *.apk                 (alias: apks/)
├── docs/       pdf, txt, html…
├── lang/       language packs
├── translate/  translation models (es-en/, en-es/…: Tools → Traducir)
└── critical/   small copies of the essentials
```

Folder names are not required: the type comes from the extension. Format the drive exFAT
(files over 4 GB). Some phones cannot read exFAT: for them, make an "essential" FAT32 drive.

## make-maps.mjs (map zones)

The app's own map (docs/BACKLOG.md F1) reads OpenStreetMap vector tiles in **PMTiles** files, one
per zone. The PC only prepares them; on the phone the user copies zones from the drive inside the
app (Map → Zones), with no internet and no PC.

```bash
# needs the pmtiles CLI (go-pmtiles, BSD-3-Clause): https://github.com/protomaps/go-pmtiles/releases
node builder/make-maps.mjs E:\ --world --region comunidad-madrid --pmtiles C:\tools\pmtiles.exe
node builder/make-maps.mjs E:\ --zone pueblo=-4.10,40.60,-3.90,40.75        # any bbox: W,S,E,N[:maxzoom]
node builder/make-maps.mjs E:\ --region espana --dry-run                     # size only, downloads nothing
```

| Option | Meaning |
|---|---|
| `--world` | Basic world map, z0–6 (`mundo-basico`). Optional: the app already bundles a z0–5 world overview |
| `--region <name>` | A zone from `map_regions` in `catalog/manifest.yaml` (España, Canarias, Portugal, Comunidad de Madrid, Madrid ciudad…) |
| `--zone name=W,S,E,N[:z]` | Any bounding box (degrees); default maxzoom `--maxzoom` (15) |
| `--maxzoom <z>` | Highest zoom of `--zone` zones (default 15), and of `--region` zones when given (otherwise the region's own, 15) |
| `--source` | `latest` (default: newest Protomaps daily build, read from build-metadata.protomaps.dev), `YYYYMMDD`, or a URL / local planet file |
| `--dry-run` | Print the size of each zone without downloading |
| `--keep-old` | Keep older dated copies of the same zone |
| `--no-manifest` | Do not run make-manifest.mjs afterwards |
| `--relief` | Also the **relief** of each zone (F5: hill shading and contour lines in the app), see below |

What it does: `pmtiles extract <planet> OffArk/maps/<name>_<YYYY-MM-DD>.pmtiles.part --bbox … --maxzoom …`
(HTTP range requests: only the zone is downloaded), renames the `.part`, deletes older copies of the
same zone, then runs `make-manifest.mjs`, which writes a `pmtiles` item per file with `bbox`,
`minzoom`, `maxzoom` (read from the PMTiles header), `date` (from the file name), `size`, `sha256` and
`license: ODbL-1.0`. The app verifies the SHA-256 while copying. Data © OpenStreetMap contributors (ODbL).

### Sizes (Protomaps build 20261117, measured 17 nov 2026)

| Zone | maxzoom | Size | How |
|---|---|---|---|
| World (`--world`) | 6 | 45 MB | downloaded |
| World | 5 / 4 / 3 | 15 / 6.0 / 2.4 MB | downloaded |
| World overview bundled in the app (no landcover, buildings, landuse, POIs, minor roads; `tools/maps/make-world-lite.py`) | 5 | 5.2 MB | built (z4: 4.5 MB with landcover; z5 with landcover 9.8 MB; z6 without landcover 20 MB) |
| Planet | 15 | 130 GB (139.5 × 10⁹ bytes) | build listing |

Catalogue regions (`map_regions`; `pmtiles extract --dry-run`, z15 checked to 0.1 MB with the app's own planner, `KitLiveIntegrationTest.mapRegionSizes`; the catalogue keeps the z15 size):

| Region | z14 | **z15** | × |
|---|---|---|---|
| España (`espana`, with Canarias) | 2.0 GB | **3.95 GB** | 2.0 |
| España peninsular + Baleares (bbox, includes Portugal and coast) | 1.7 GB | **3.36 GB** | 2.0 |
| Canarias | 29 MB | **63 MB** | 2.2 |
| Portugal | 345 MB | **653 MB** | 1.9 |
| Comunidad de Madrid | 58 MB | **121 MB** | 2.1 |
| Madrid ciudad (−3.80,40.36,−3.60,40.50) | 8.3 MB | **19.4 MB** | 2.3 |
| Provincia de Barcelona | 86 MB | **173 MB** | 2.0 |
| Provincia de Valencia | 57 MB | **115 MB** | 2.0 |

"Mi zona" in the app (a square of ±radius around a point, cut on the phone at z15; the app shows
the exact size only after preparing):

| Radius | Madrid centre z14 → z15 | Soria (rural; 200 km reaches Madrid, Zaragoza, Bilbao) z14 → z15 |
|---|---|---|
| 25 km | 20 → 50 MB | 4.7 → 7.7 MB |
| 50 km | 40 → 90 MB | 18 → 30 MB |
| 100 km | 89 → 179 MB | 81 → 144 MB |
| 200 km | 256 → 490 MB | 427 → 801 MB |

Why z15 (since 17 nov 2026): in the Protomaps basemap, `pharmacy`, `drinking_water`, `water_point`,
`shelter`, `convenience` and `toilets` only exist in z15 tiles, so a z14 zone has no pharmacies or
drinking water in "Lugares útiles" / "Lo más cercano". z15 costs about 2× z14. For streets alone
z14 is enough (`--maxzoom 14`, or `--zone name=bbox:14`); the app then says the map lacks detail
for those places.

### Relief (`--relief`, F5)

`pmtiles extract https://download.mapterhorn.com/planet.pmtiles OffArk/maps/<name>-relieve_<YYYY-MM-DD>.pmtiles
--bbox … --maxzoom 12|11|10`: elevation tiles (terrarium-encoded lossless WebP, 512 px) of
[Mapterhorn](https://mapterhorn.com) (code BSD-3; data from open sources with attribution: Copernicus GLO-30
worldwide, IGN/CNIG MDT02/MDT05 CC BY 4.0 in Spain, others; see docs/LICENCIAS_CATALOGO.md "Relieve").
z12 up to 60 000 km², z11 up to 400 000 km², z10 above; no relief for the world map. An existing relief of
the zone is kept (elevation does not change): delete it to cut it again. The manifest lists it as catalogue
item `maps_relief`; the phone copies it like a map zone and draws the shading and the contour lines itself.
Sizes measured with `node tools/maps/measure-relief.mjs` (Mapterhorn v0.0.13, 19 nov 2026):

| Zone | z10 | z11 | z12 |
|---|---|---|---|
| Madrid (ciudad), 264 km² | 1.7 MB | 2.0 MB | **3.1 MB** |
| "Mi zona" 25 km, La Mancha (flat) | 3.5 MB | 4.4 MB | **7.8 MB** |
| "Mi zona" 25 km, Sierra de Guadarrama | 3.7 MB | 5.4 MB | **10.9 MB** |
| "Mi zona" 25 km, Picos de Europa | 3.1 MB | 5.7 MB | **14.6 MB** |
| Comunidad de Madrid | 8.1 MB | 16.8 MB | **51.8 MB** |
| Provincia de Valencia | 9.7 MB | 19.7 MB | **60.9 MB** |
| Portugal | 31.0 MB | **87.5 MB** | – |
| España peninsular | **146.9 MB** | 423.0 MB | – |

(In bold, the zoom the app and `--relief` pick.) That is 5–45 % of the z15 map of the same zone.

## Manifest format (v1)

JSON Schema: [`catalog/offark-manifest.schema.json`](../catalog/offark-manifest.schema.json).

```json
{
  "format": 1,
  "generated": "2026-11-17T10:00:00Z",
  "builder": "offark-builder 0.1.0",
  "profile": "esencial",
  "min_app_version": 1,
  "volume_label": "OFFARK",
  "items": [
    { "id": "wikipedia_es_med", "type": "zim", "path": "zim/wikipedia_es_medicine_maxi_2026-10.zim",
      "size": 504365056, "sha256": "…", "name": "wikipedia_es_medicine_maxi",
      "title": "Wikipedia: medicina (ES)", "lang": "es", "category": "primeros_auxilios",
      "license": "CC-BY-SA-4.0", "open_with": ["org.kiwix.kiwixmobile.standalone", "org.kiwix.kiwixmobile"] },
    { "id": "kiwix_apk", "type": "apk", "path": "apk/kiwix-3.14.apk", "size": 251000000, "sha256": "…",
      "title": "Kiwix", "category": "apps", "package": "org.kiwix.kiwixmobile.standalone",
      "version_code": 3140000, "version_name": "3.14.0", "signer_sha256": ["…"] }
  ]
}
```

| Field | Required | Meaning |
|---|---|---|
| `format` | yes | `1`. The app refuses newer formats and says "update OffArk (it is in `apk/`)" |
| `min_app_version` | no | Lowest app manifest level that understands the drive (now 1) |
| `items[].id` | yes | Catalogue id, or `file:<path>` |
| `items[].type` | yes | `zim` `pmtiles` `obf` `gpx` `kml` `gguf` `apk` `pdf` `doc` `lang` `other` |
| `items[].path` | yes | Relative to `OffArk/`, `/`-separated. The app ignores entries with `..`, `\`, a leading `/` or empty segments |
| `items[].size` | yes | Bytes: shown in the app, and used for the free-space check before copying |
| `items[].sha256` | no | Checked only on demand ("Verificar") and while copying to the phone |
| `bbox`, `minzoom`, `maxzoom`, `date` | pmtiles | Zone bounds [W, S, E, N], zoom range, date of the OSM data |
| `name` | ZIM | Catalogue name, for the `usb:` links of guides |
| `open_with` | no | Android packages in order of preference. Empty = system chooser |
| `needs_copy` | no | The target app copies the file to its own storage (OsmAnd maps, PocketPal models): the app warns about space |
| `critical` | no | The app offers "Copiar al móvil" |
| `package`, `version_code`, `version_name`, `signer_sha256` | APK | `signer_sha256` is a **list** (an APK can have several signers) |

Unknown fields are ignored, so new optional fields do not need a new `format`.

Differences from the first draft in `docs/DISENO_PENDRIVE.md` §3: `signer_sha256` is a list;
the top-level `critical` list became a `critical` flag on each item; new `name`, `title`,
`version_name` fields.

## Test

```bash
node --test builder/make-manifest.test.mjs builder/make-maps.test.mjs   # unit tests (fake drive in a temp folder)
node builder/make-manifest.mjs path/to/fake/OffArk --profile esencial --dry-run
```

A fake drive with tiny dummy files is enough: the script does not check that a `.zim` is a real ZIM.

The PC program (`org.offark.app.kit.pc`) is tested with the app's unit tests (`cd app && ./gradlew
:composeApp:testDebugUnitTest --tests 'org.offark.app.kit.pc.*'`): options and questions, zones and
requests (`PcChoicesTest`), APK signer and package reading (`PcApkTest`, a key made with `keytool` and an
APK signed with apksig), and `PcKitEndToEndTest`: a fake catalogue and a local HTTP server standing for
Kiwix, GitHub and Protomaps; it writes a small kit to a temp folder through the command line, checks
downloads, SHA-256, the pinned signer (an APK signed by another key is never kept), provenance, the
full-text index, that the manifest equals the phone's for the same folder, and "Actualizar kit" (nothing
new = nothing downloaded; a newer ZIM replaces the old one and its index).
