# OffArk app (v1.1)

Kotlin + **Compose Multiplatform**. One codebase, two targets:

| Target | What for |
|---|---|
| `androidTarget` | The real product. Offline by design: `INTERNET` is declared **only** for "Preparar Mi kit" (org.offark.app.kit, used when the user prepares a kit; nothing else connects; see "Preparar Mi kit"). Permissions: `VIBRATE` (install-time, no dialog) and `ACCESS_FINE/COARSE_LOCATION` (runtime, asked only when the user opens Tools → GPS, adds a position to an SOS message or taps "My position" on the map). See "Tools tab" below. Text-to-speech and the medical-card shortcut need **no** permission (see "Phrases, read-aloud and medical card"). The USB drive needs **no** permission (system folder picker); see "Mi kit tab". The offline map (MapLibre) adds **no** permission: its network permissions are removed; see "Map". "Compartir OffArk" (F36): `CHANGE_WIFI_STATE` (install-time) + `NEARBY_WIFI_DEVICES` (runtime, 13+, `neverForLocation`; location on 8–12), asked only when the user taps "Crear una red wifi"; its local page only *listens* (org.offark.app.kit.share). "Proteger mis datos" (F38): `USE_BIOMETRIC` (install-time). See "Share OffArk and protect my data" Tools pack: `ACTIVITY_RECOGNITION` only when the user enables the step sensor (Tools > Podómetro); barometer/light/accelerometer need no permission. "Preguntar hablando" (F21): `RECORD_AUDIO` (runtime) only the first time the user taps the microphone in Pregunta a OffArk or Buscar, after a note explaining why; the phone's own speech recognizer (asked to work offline) turns speech into text, OffArk never records, keeps or sends audio (`org.offark.app.voice`). |
| `wasmJs` (browser) | Preview on a PC without an emulator |

Versions: Kotlin 2.4.21 · Compose Multiplatform 1.11.1 (Material 3 1.9.0) · AGP 8.13.1 · Gradle 8.14.4 (wrapper) · minSdk 26 · compile/target SDK 36.
Compose Multiplatform 1.12 needs compileSdk 37 and AGP 9.1, so it was left out for now.

## What v1 does

- **Home** (Home v3, H2 in `docs/BACKLOG.md`; `ui/HomeScreen.kt` + palette in `ui/HomeColors.kt`), top to bottom. Static (no animations), Atkinson, targets ≥ 48 dp:
  - **Brand header**: a teal band (`#0E5A66`; deep teal `#0B3A42` in dark; near-black `#140404` with red text in *Noche roja*) drawn edge to edge under the status bar (Home skips the Scaffold's top inset in `App.kt`; `SystemBarsAppearance(darkStatusBar = …)` keeps the status-bar icons light there; a strip of the header colour stays under the status bar while the list scrolls). Logo A in a round badge, wordmark, **moon** (quick toggle to *Noche roja* and back to the theme you had, remembered in `theme.beforeNight`) and **gear** (Settings), the slogan **"Tu kit de supervivencia offline"** / "Your offline survival kit" (`tagline`), and the big **search field** (a launcher: a tap opens Search with the keyboard up).
  - **Tu preparación** (`Readiness` in `data/HomeState.kt`, unit-tested): `n/5` dots and one chip per step; a pending chip opens the place to complete it, a done one opens the thing itself. Steps, from real state only and without decrypting anything (Mi plan forms keep a plain "last updated" timestamp, `planupd.<id>`): **Mi kit** (`Kit.state == READY`; pending → Preparar Mi kit), **Ficha médica** (`mi_plan-salud-familia` has data; pending → that form), **Mi plan** (the family plan form has data), **Contactos** (`mi_plan-contactos-emergencia` has data), **Mapa de tu zona** (at least one zone installed, the bundled world does not count; pending → zone manager, done → Map tab). 5/5 shows a calm "¡Preparado! Lo tienes todo. Revísalo cada 6 meses." The Mi kit status lives in one line inside this card: "Preparando Mi kit · 45 %" / "Mi kit en pausa · 4 %" (with a determinate bar) while a preparation exists, "Kit listo · <size> · revisado hace <n> meses" once prepared, "**Revisa tu kit** · …" from 6 months on. While the kit is not prepared there is no line (the pending chip says it) and the Mi kit tab keeps its dot.
  - **Tools**: coloured rounded tiles in one horizontally scrollable row (Linterna, SOS, RCP, Brújula, GPS, Silbato, Pizarra, Cuenta atrás, Frases, Pictos, **Más** → Tools tab). Each tool has an accent from a small brand-derived palette (`Hues`); red only for SOS and RCP. Light: filled tile, white icon; dark: tinted tile, light icon; night: dark red tiles.
  - **Seguir leyendo**: the last guide opened (`ReadingHistory`, key `home.lastGuide`, set by `GuideScreen`; Mi plan forms are not recorded), with its category; hidden if none, and forgotten if that guide no longer exists. Not sensitive, so "Borrar mis datos" keeps it.
  - **Mini map + Mi plan / Ficha médica**: a small still image of your area (`maps/MapPreview.kt`): on Android a MapLibre `MapSnapshotter` render of the same offline style as the Map tab (bundled world + visible zones), centred on the last map position (zoomed out a little, never deeper than the data there, with a dot) or else on the smallest installed zone; cached as `files/maps/home-preview.png` + `.key`, re-rendered only when the zones, the position, the theme, the language or the card size change. No GPS, no network. "Borrar mis datos" deletes it with the last map position. With no position and no zone (and in the browser preview) a drawn card ("Añade el mapa de tu zona"). Tap → Map tab. Next to it, *Mi plan* and *Ficha médica* compact tiles ("Sin rellenar" or the last-updated date).
  - No messages card for now: QR messaging stays in Tools → Mensajes. A marked slot in `HomeScreen` is where the "Mensajes · red mesh" card goes once the mesh is automatic (F8).
  - **Guides in 7 blocks**, each with its own colour (`blockHue`, contrast ≥ 5:1 for its text in light and dark) and a larger line illustration (`brand/icons/block_*.svg` → `drawable/block_*.xml` via `tools/svg-to-vector.mjs`); monochrome red and dimmed in *Noche roja*. The grouping is data: `data/GuideBlocks.kt` (ids, categories in order); names are `block_<id>` in `values*/home.xml`. Each tile shows its guide count and the names of its categories. A tap opens the block screen (its categories, tinted with the block colour, with guide counts; empty ones greyed out with *Próximamente*), then the usual category screen. A category added to the yaml but not to the table still shows up at the end of the last block; `GuideBlocksTest` checks that the table covers `i18n/categories.{es,en}.yaml` exactly once.
  - Emergency has no special prominence: it is block 1 (*Emergencias y moverse*). There is no red button.
  - **Consejo del día**: a small card at the bottom (tap → all tips).
- **Navigation**: bottom bar **Inicio · Mapa · Herramientas · Mi kit**. Search and Settings are pushed screens (Home's field and gear), so Back returns to where you were. Category, block, guide and tips screens have a search icon in the top bar. Deep links (`tool:…`, guide links, the "Más en tu kit" footer of guides) work as before.
- **Category**: guides sorted by priority (P0 first), with type icon and read time.
- **Guide**: its own Markdown renderer (headings, lists, tables, bold/italic, quotes, links, images).
  - SVG diagrams with `data-i18n` texts translated.
  - Links between guides (`[RCP](rcp-adulto.md)`, `../agua/x.md`) open in the app.
  - `- [ ]` checklists you can tick. Progress is saved on the device.
  - ` ```calculator ` blocks are working calculators. They only do arithmetic; no code is run.
  - ` ```decision `, ` ```form ` and any other new block show a neutral *coming soon* card.
  - Footer "Más en tu kit": each `usb:` link is resolved against the kit catalogue and opens in Kiwix (or says "No está en tu kit"). Then the `sources:` list.
- First-aid guides (and any with `review_required`) show a fixed warning banner.
- **Search**: titles, tags and body text. Ignores case and accents.
- **Pregunta a OffArk** (F18, "Ask OffArk"): ask in plain words, get the best passages of your guides. No model, no network, works in the browser preview too. In the separate **"OffArk + IA"** build (F19) a local model (llama.cpp) can also write a short answer from those passages, never on health topics. See "Ask OffArk" below.
- **Settings**:
  - Language: System / Español / English. The system language is used if it is es or en; otherwise English. A guide missing in the chosen language falls back to English.
  - Theme: System / Light / Dark / **Night (red)**.
  - **Text size in guides** (F39 "Texto grande"): Normal / Large (1.25×) / Extra large (1.5×), on top of the system font size; see "Pictograms, phrase search and text size".
  - **Privacy** (F38): "Proteger mis datos" (PIN, panic PIN, auto-lock, fingerprint) and the **emergency wipe** (hold 5 s + confirm). See "Share OffArk and protect my data".
  - About, licences, the disclaimer again, and **"Compartir OffArk con otro móvil"** (F36).
- **v1.1:**
  - ` ```form ` blocks (`type: template`, e.g. *Mi plan*) are editable forms: sections, repeatable sections (add/remove), fields text, textarea, phone, date (with picker), number, location (text only for now) and checkbox. Changes save automatically.
    - **Android:** AES-256-GCM with a non-exportable key in the Android Keystore; the ciphertext is in the app's private `files/plans/`. The app opts out of all backups (`allowBackup=false` + exclusion rules).
    - **Browser:** stored in localStorage, with a banner: "Vista previa web: no guardes datos reales aquí".
    - Read-only summary screen, and "Compartir como texto" (Android share sheet; the browser copies to the clipboard).
    - Settings → "Borrar mis datos" (confirmed in an in-app dialog) deletes the plans, the Keystore key and the checklist ticks.
  - ` ```decision ` blocks are a yes/no stepper with back and restart. The result card opens the referenced guide (by id or file slug).
  - Tips (`content/<lang>/tips.yaml`): "Consejo del día" on Home (the same for everyone on a given date), a Tips screen with category filter, and each category's tips at the bottom of its list.
  - Emergency numbers per country (`data/emergency-numbers.json`, 120 countries, bundled). Settings has a country selector (default: device region if listed) and a "Números de emergencia" screen. The number only appears there and in the disclaimer / About line, never inside guides.
  - Home has a "Mi plan" tile (next to the mini map) and a "Mi plan" step in "Tu preparación", the tile showing "Sin rellenar" or the last-updated date. Only the timestamp is stored unencrypted, never the content.
- First-launch disclaimer. All UI text is in ES/EN string resources. Layouts use start/end, so RTL is supported.
- Brand A "Arca-farol":
  - colours from `brand/tokens.json`
  - the Atkinson Hyperlegible font
  - line icons (`brand/icons` + Lucide)
  - adaptive launcher icon and Android 12+ splash screen

## Build and run

Requirements:
- JDK 17+. On this PC: `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`.
- Android SDK, configured in `local.properties` (`sdk.dir=...`, not committed).
- Node 18+ for the content pipeline.

```bash
cd app
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"   # Git Bash

# Android
./gradlew :composeApp:assembleDebug        # -> composeApp/build/outputs/apk/debug/composeApp-debug.apk
./gradlew :composeApp:installDebug         # to a running emulator / device
./gradlew :composeApp:assembleRelease      # R8-minified, unsigned (~2 MB)
./gradlew :composeApp:assembleIa           # "OffArk + IA" (F19): -> composeApp/build/outputs/apk/ia/composeApp-ia.apk
./gradlew :composeApp:assembleIaRelease    # -> composeApp/build/outputs/apk/iaRelease/composeApp-iaRelease-unsigned.apk

# Emulator (this PC)
"$LOCALAPPDATA/Android/Sdk/emulator/emulator" -avd Medium_Phone_API_36.1 -no-snapshot-save &
"$LOCALAPPDATA/Android/Sdk/platform-tools/adb" shell am start -n org.offark.app/.MainActivity

# Browser preview
./gradlew :composeApp:wasmJsBrowserDistribution
npx http-server composeApp/build/dist/wasmJs/productionExecutable -p 8791 -c-1
# open http://localhost:8791
# (or, with hot reload: ./gradlew :composeApp:wasmJsBrowserDevelopmentRun)
```

Start the static server from `app/`, **not from inside** `productionExecutable`. Windows locks the folder you are in, and then the next build cannot replace it.

## How content gets in

```
../content/<lang>/**/*.md      ─┐
../content/_assets/**          ─┼─ node ../tools/build-content.mjs ─► composeApp/src/commonMain/composeResources/files/content/
../i18n/categories.<lang>.yaml ─┤                                      ├── emergency-numbers.json (copy of ../data/)
../content/<lang>/tips.yaml     ─┤
../data/emergency-numbers.json ─┤                                      ├── index.json         (per language: categories + guides metadata)
../data/frases-emergencia.json ─┤                                      ├── frases-emergencia.json (copy of ../data/)
../data/pictogramas.json       ─┘                                      ├── pictogramas.json       (copy of ../data/, F24)
                                                                       ├── es/**.md, en/**.md (front matter removed; calculator/decision/form YAML → JSON)
                                                                       └── assets/**.svg + *.i18n.json
```

- Gradle runs the script automatically before resources are processed (task `buildContent`). You can also run it by hand: `node tools/build-content.mjs` from the repo root.
- The output is generated and git-ignored. The source of truth is always `content/` and `i18n/`.
- `content/_assets` is published as `assets/` because Android's packaging silently drops folders whose names start with `_`. The app maps the path back.
- New categories only need an entry in `i18n/categories.*.yaml`. Other files such as `tips.yaml` are ignored for now.
- The app's SVG renderer depends on the platform: AndroidSVG on Android, the browser's own renderer on web. Both handle CSS `<style>` inside the SVGs.

## Icons, font and licences

- Line icons are vector XML files in `composeResources/drawable/` (`cat_*`, `ic_*`). They are generated from `brand/icons/*.svg` and Lucide by `tools/svg-to-vector.mjs`. To change an icon, edit the mapping in that script and run it again with `--lucide <dir of lucide-static icons>`.
- Font: Atkinson Hyperlegible (`composeResources/font/`), SIL OFL 1.1.
- Licence texts are in `composeResources/files/licenses/`: Atkinson Hyperlegible (OFL), Lucide (ISC) and OpenMoji (CC BY-SA 4.0, the pictograms).
- The browser preview only: Compose/wasm cannot use system emoji fonts, so the web build adds Noto Color Emoji (OFL). The task `webEmojiFont` downloads it once and cuts it down to the characters the app actually uses (about 100 KB). This needs Python with `fontTools` (`pip install fonttools`). Without it, the web build still works and emoji show as boxes. The font never goes into the Android app.

## Adding a bottom-nav tab

Tabs today: Inicio, Mapa, Herramientas, Mi kit (Home v2; `Tab.USB` kept as the code id). Keep it at four or five.

1. Add an entry to `enum class Tab` in `App.kt` (label string + Material icon or a `composeResources/drawable`).
2. Add its screen to the `when (nav.tab)` branch in `AppRoot`.
3. If it needs sub-screens, add them to `sealed interface Screen`, and add a method to `AppNav` (`ui/Screens2.kt`) implemented in `Nav`.

## Project structure

```
app/
├── build.gradle.kts, settings.gradle.kts, gradle/libs.versions.toml, gradlew
└── composeApp/
    ├── build.gradle.kts                  targets, content + emoji-font tasks
    └── src/
        ├── commonMain/kotlin/org/offark/app/
        │   ├── App.kt                    navigation (tabs + back stack), theme/locale, disclaimer
        │   ├── data/Content.kt           index.json, guide bodies, SVG translation, links, search
        │   ├── data/Settings.kt          language, theme (+ moon toggle), checklist state
        │   ├── data/GuideBlocks.kt       Home: the 24 categories grouped in 7 blocks (HomeState.kt: "Tu preparación", "Seguir leyendo")
        │   ├── data/Plans.kt             form spec + stored plans (via SecurePlanStore), text export
        │   ├── data/Emergency.kt         emergency numbers + selected country
        │   ├── data/Phrases.kt           phrase book (data/frases-emergencia.json) + language choices
        │   ├── data/MedicalCard.kt       ICE card built from the health + contacts plans; lock-screen option
        │   ├── markdown/SpeechText.kt    guide Markdown -> plain sentences for TTS
        │   ├── markdown/                 Markdown block parser + inline parser
        │   ├── platform/Platform.kt      expect: storage, SVG rasteriser, back, locale, system bars
        │   ├── platform/PlatformServices.kt  expect: time, region, share, SecurePlanStore
        │   ├── platform/Speech.kt        expect: offline text-to-speech
        │   ├── messages/                 LXMF paper messages by QR (see "Messages")
        │   ├── maps/                     offline map: MapLibre + PMTiles zones (see "Map")
        │   ├── kit/                      "Preparar Mi kit" engine: plan, sources, manifest (see "Preparar Mi kit"); the only network code
        │   └── ui/                       screens (HomeScreen.kt = Home + block screen, Screens.kt, Screens2.kt), Markdown views, Forms, Decision, Calculator, theme, icons
        ├── commonMain/composeResources/  values(-es)/strings.xml (+ home.xml, mapas.xml…), drawable/, font/, files/
        ├── androidMain/                  MainActivity, MedicalCardActivity, actuals (SharedPreferences, AndroidSVG, TextToSpeech), manifest, launcher icon + shortcut, splash
        └── wasmJsMain/                   main.kt, actuals (localStorage, browser SVG), index.html
```

## Known limitations (v1)

- In the browser preview, changing the language reloads the page. Otherwise the emoji fallback goes stale.
- In Night mode, diagrams are recoloured to red on black with a colour filter. The Android status bar stays white/grey: the system does not allow red.
- `location` fields are plain text. A "use current position" button (from the GPS tool) is not wired into forms yet.
- Emergency-number notes are in English only (the dataset's `notes` field). Angola, Cameroon and Iraq disagree between sources and need review: see the research notes.
- Unknown fenced blocks show a neutral "coming soon" card.

## Tools tab ("Herramientas", phase 1)

Design: `docs/DISENO_HERRAMIENTAS.md` (F29–F31i). Code in `commonMain/.../tools/`:

```
tools/algo/      pure Kotlin, unit-tested in commonTest (runs in the browser too)
  Wmm2025.kt       World Magnetic Model 2025 (NCEI coefficients, public domain) -> declination, field
  Coords.kt        decimal / DMS / DM / UTM (Krüger series, WGS84, Norway+Svalbard zones), distance, bearing
  Morse.kt         text -> timed pulses (ITU timing; "SOS" as one prosign)
  Cpr.kt           CPR schedule (110/min, optional 30:2 with a 5 s pause) shared by audio and UI
  Angles.kt        angle smoothing on sin/cos, decimal year
  SunMoon.kt       sunrise/sunset, civil twilight, solar noon (NOAA/Meeus); moon position, rise/set, phase
  Pressure.kt      ISA altitude <-> pressure, QNH, 3-hour pressure tendency + weather hint, reading log
  Measure.kt       level, slope, sighting angle, tree height (Level); step length and distance (Steps)
  TimerInput.kt    timer minutes + seconds fields and deep-link prefill
  Calcs.kt         bleach dose, rations, battery autonomy, unit conversions (constants shared with the guides)
tools/ToolsPlatform.kt   expect: Device (sensors, torch, vibration, GPS), Sound, KeepScreenOn, MaxBrightness, permission request
tools/ToolsData.kt       persisted state (KeyValueStore): timers, logs, compass preference; the last fix, the marked point and the manual place live in SecureLocation (encrypted)
tools/Whiteboard.kt      whiteboard strokes (dp vector data), undo/redo, text codec, encrypted storage (SecurePlanStore)
tools/WhiteboardPlatform.kt  expect: PNG encoding + "save as" (Android ACTION_CREATE_DOCUMENT, browser download)
tools/Countries.kt       approximate country centres for the declination without GPS
tools/Records.kt         encrypted record lists (SecurePlanStore): pantry (F33, doc `tools.pantry`) and diary (F34, doc `tools.diary`); epoch-day calendar helpers
tools/ui/                screens (grid in sections, compass, GPS, flashlight, SOS/Morse, whistle, CPR, timers, tourniquet, medication,
                         barometer, sun and moon, level, pedometer, light and alarm, calculators, pantry, diary)
androidMain/.../tools/   actuals: SensorManager, CameraManager.setTorchMode, AudioTrack (USAGE_ALARM), Vibrator, LocationManager
wasmJsMain/.../tools/    actuals: Web Audio only; sensors/torch/GPS report "not available"
```

| Tool | Android | Browser preview |
|---|---|---|
| Compass | `TYPE_ROTATION_VECTOR` (fallback accelerometer + magnetometer), sin/cos low-pass, figure-8 card when the magnetometer accuracy is LOW/UNRELIABLE, metal warning when \|B\| differs >35 % from the WMM total field, magnetic/true toggle (true north by default once the place is known; "?" explains both norths, the declination here and which to use) | "Android only" card + declination for the chosen place |
| Declination place | newest of: last GPS fix, typed coordinates, country (approx. centre; large countries flagged). No location permission needed | same |
| GPS | `GPS_PROVIDER` only (no Play Services), satellites via `GnssStatus`, decimal/DMS/DM/UTM, copy, share as text (+ `geo:` URI), mark point + distance/bearing + yellow arrow to the marked point using the compass (with a legend); "What are these numbers?" explains each format; converter under "Avanzado" accepts any format (`maps/mine/CoordParse`) | "Android only" + coordinate converter |
| Flashlight | `setTorchMode` (no `CAMERA`), on-time, `TorchCallback`; screen light white/red at full window brightness | screen light only |
| SOS / Morse | torch, screen (full-screen overlay; tap to stop) and/or keyed tone; dot 200–400 ms (≤ 2.5 flashes/s); photosensitivity warning once per session | screen + Web Audio |
| Whistle / siren | `AudioTrack`, 3.15 kHz square, 3 blasts + pause; 1–2.8 kHz siren | Web Audio |
| CPR metronome | For beginners: one-line purpose, 6 picture steps copied from `rcp-adulto.md`, plain question "¿Sabes dar ventilaciones?" (hands-only / 30:2). 110/min sample-accurate clicks, 40 ms vibration per compression, pulsing circle, counter "x de 30", elapsed time; at each 30 a "ding-dong" (`CprPlan.pauseCueAt`) + 600 ms vibration; foldable flow diagram and a button to the guide (`guide:<id>` link); screen kept on | Web Audio beeps + ding-dong |
| Timers | boil 1/3 min, bleach 30/60 min, generic with minutes **and seconds** (`algo/TimerInput.kt`); end times stored (survive app kill); alarm + vibration only while the app is open; screen kept on | yes |
| Tourniquet / medication | timestamp logs (not alarms), "T 14:32", elapsed time, next dose, share as text | yes (localStorage) |
| Emergency phrases | 12 languages, big full-screen card, offline TTS if a voice is installed, search, "Mis frases" (see below) | yes; Web Speech (local voices) |
| Pictograms | 70 OpenMoji pictograms in 7 categories, word in 12 languages, full screen, short sentences, TTS (see below) | yes |
| Barometer and altimeter | `TYPE_PRESSURE` (1 Hz while open), altitude with settable QNH (or calibrate with a known altitude / the GPS altitude), 3-hour trend + hint, chart of the last 48 h; "your phone has no barometer" if missing | "Android only" |
| Sun and moon | pure local astronomy for the newest of the last GPS fix / the compass's manual place; any day (◀ ▶); daylight left | yes |
| Level and inclinometer | accelerometer (low-pass, screen axes): bubble level / edge level, slope in ° and %, tree height by sighting along the top edge (two angles or one + eye height). No camera | height calculator with typed angles |
| Pedometer | manual counter (+10/+1/−10) with calibrated step length; optional `TYPE_STEP_COUNTER` (asks ACTIVITY_RECOGNITION only when the user turns it on; the hardware counts while the app is closed) | manual counter |
| Light and alarm | lux from `TYPE_LIGHT` with a plain-language scale; "Alarma fuerte": alarm volume to max (`AudioManager`, restored on stop) + siren. No sound meter (RECORD_AUDIO is only for asking by voice, F21) | siren only |
| Calculators | bleach drops (2/4 or 1.5/3 drops per litre, as `agua/potabilizar.md`) + 30-min timer link, rations (4 L, 2,100 kcal), power bank autonomy (65 % efficiency), °C/°F, km/mi, L/gal, kg/lb, m/ft | yes |
| Pantry | items with quantity, type and expiry date, sorted by expiry; "Rota esto pronto" (expired or ≤ 30 days); badge on the Tools tile (no notifications); share as text; encrypted | yes (localStorage, unencrypted) |
| Diary | timestamped entries (incident, symptom, medication, note), search (accent-insensitive) and filter, share as text; encrypted. Linked from Tourniquet and Medication | yes (localStorage, unencrypted) |
| Whiteboard ("Pizarra") | finger drawing, sign mode, PNG via the system "save as" picker, encrypted copies (see below) | yes; PNG is a browser download, copies in localStorage (unencrypted) |

Jargon gets a one-tap plain explanation: `HelpExpander` (a "?" row that folds open, `ToolsUi.kt`) in the compass (which north), GPS (formats, converter) and CPR (diagram); short one-liners in the barometer (hPa, QNH), slope (° vs %) and sun/moon (solar noon, gibbous). Strings in `values*/uxtools.xml` (owner feedback, 18 Nov 2026).

The grid is split into sections (Emergencia, Orientación y tiempo, Medir y calcular, Organización, Comunicar; `ToolGroup` in `ToolsUi.kt`, a test checks every tool is in exactly one).

**Background work: none.** The barometer stores a reading every 10 min only while its screen is open (optionally with the screen kept on), so a 3-hour trend needs the tool open for a while or opened now and then; the pressure log (`tools.baro`, 48 h) is plain preferences because air pressure says nothing about the user. The step counter is a hardware counter: reading it when the user comes back gives the steps walked meanwhile, at no cost. Pantry reminders are an in-app badge, not notifications.

"Borrar mis datos" (Settings) also wipes everything under `tools.*` (pressure log, QNH, step length and count), the encrypted pantry and diary, and the encrypted last GPS fix, last map position, "return point" and manual place (`SecureLocation`, document `loc.last`, maps M2b/M3). Installed map zones are kept (not personal data).

### Linking to tools from guides

The Markdown renderer treats links whose target starts with `tool:` as tool deep links (they open on top of the guide; Back returns to it):

```markdown
[Abrir el metrónomo de RCP](tool:metronomo)
[Metrónomo con 30:2](tool:metronomo?mode=30:2)
[Temporizador de 30 min](tool:temporizador?min=30&label=Lej%C3%ADa)
[Brújula](tool:brujula)   [Linterna](tool:linterna)   [GPS](tool:gps)
[Emitir AYUDA en Morse](tool:sos?text=AYUDA)
[Pizarra](tool:pizarra)   [Cartel «AGUA POTABLE»](tool:pizarra?cartel=AGUA%20POTABLE)
```

Ids: `metronomo`, `sos`, `linterna`, `silbato`, `brujula`, `gps`, `temporizador`, `torniquete`, `medicacion`, `frases`, `traducir`, `pictogramas`, `pizarra`, `mensajes`, `barometro`, `sol-luna`, `estrellas`, `nivel`, `podometro`, `luz-alarma`, `calculadoras`, `despensa`, `diario` (English aliases also work: `cpr`, `morse`, `flashlight`, `whistle`, `compass`, `timer`, `tourniquet`, `medication`, `phrases`, `whiteboard`, `messages`, `barometer`, `altimeter`, `sun`, `moon`, `stars`, `level`, `pedometer`, `calculators`, `pantry`, `diary`). Parameters: `min` (may be decimal), `seg`/`sec`/`s` and `label` (timer: pre-filled, not auto-started), `mode=30:2` (CPR), `text` (Morse), `cartel` (whiteboard: opens sign mode with that text), `v=nivel|pendiente|altura` (level), `v=lejia|raciones|bateria|unidades` (calculators), `cat=incidencia|sintoma|medicacion|nota` and `texto` (diary: pre-filled, not saved). Values are URL-encoded. Unknown tools are ignored.

```markdown
[Calcular la lejía](tool:calculadoras?v=lejia)   [Altura de un árbol](tool:nivel?v=altura)
[Anotar un síntoma](tool:diario?cat=sintoma)     [Sol y luna](tool:sol-luna)   [Barómetro](tool:barometro)
```

Mi kit links (A2, `ui/AppLinks.kt` `KitLink`, checked before the tools): `tool:kit` opens the Mi kit tab,
`tool:kit?v=preparar` the "Preparar Mi kit" wizard and `tool:kit?v=compartir` "Compartir OffArk" (aliases `mikit`,
`usb`; `prepare`, `share`). Used by the help guide *Prepara Mi kit* (`content/*/usar_offark/prepara-tu-kit.md`).

### Tests and emulator checks

```bash
./gradlew :composeApp:testDebugUnitTest   # WMM2025 vs. all 100 NCEI test values, UTM vs. PROJ, DMS, Morse, CPR, deep links,
                                          # guide text for speech, phrase book parsing, medical card mapping
adb emu geo fix -3.7038 40.4168 650        # GPS fix (lon lat alt)
adb emu sensor set acceleration 0:0:9.8    # phone flat
adb emu sensor set magnetic-field -20:11.5:-40   # heading ~60°
adb emu sensor set pressure 1009.5         # barometer (hPa)
adb emu sensor set light 320               # light meter (lux)
adb emu sensor set acceleration 0:4.9:8.5  # phone tilted 30° (level / slope)
```

Sun and moon are checked against PyEphem 4.2.1 (XEphem engine) for Madrid, Oslo, Sydney, Quito and Tromsø (midnight sun and polar night): sun events within 1 min, moonrise/moonset within 2 min, illumination within 2 %, next full/new moon within 30 min (`SunMoonTest`).

### Limitations (phase 1)

- Timers, metronome and SOS only run with the app in the foreground (screen kept on). No foreground service, notifications or exact alarms yet (phase 2 in the design).
- The torch turns off if the app is killed. Torch without `CAMERA` still needs checking on Samsung/Xiaomi.
- WMM2025 is valid until 2030.0; after that the compass warns that the model expired.
- The metal-interference threshold (35 %) is a first guess; tune on real devices.
- Morse/Whistle sound uses the alarm volume stream; behaviour in silent / Do Not Disturb is unverified.
- Tools pack: the pressure trend only grows while the barometer screen is open (no background sampling, by design); sun/moon times trust the phone clock; near the polar circles grazing sunrises/sunsets can be a few minutes off; the pantry has no notifications (badge only); the tree-height sighting along the phone edge is approximate (±5 % at 45°); the loud alarm may be blocked by Do Not Disturb; GPS altitude is shown as the phone gives it (often ellipsoidal). Not verified on real hardware yet: barometer, step counter and light sensor on several brands.

### Whiteboard ("Pizarra", F31j, `tool:pizarra`)

- Draw with one finger; a second finger cancels the stroke in progress (no stray lines from a palm). Points are
  smoothed with quadratic curves through the midpoints. Strokes and labels are stored as dp coordinates (half-dp precision,
  delta-encoded text, `WbCodec`), so they do not depend on screen density.
- Tools, each with its name under the icon: **Lápiz** (pen), **Línea** (drag from start to end, live preview, snapped
  to 0/45/90° within 7°), **Texto** (tap a spot, type a short label, small or medium; the label just placed can be
  dragged to another spot; undo removes it) and **Goma** (eraser: clears ink and labels, not the background).
  5 inks (ink = the theme's text colour; red, blue, green, amber), 3 pen sizes, undo/redo, "Borrar todo" (in-app confirm; it is an undoable action). In Night mode every ink is a shade
  of red. Backgrounds: plain, grid, "Croquis" (light grid + north arrow + empty scale bar to fill in by hand).
- Full-screen drawing (dialog with a small floating bar: the four tools, undo, redo, close).
- **Sign mode ("Modo cartel")**: type a text, it is shown as big as fits (auto-size up to 400 sp) in black on white,
  white/yellow/red on black (Night mode starts with red on black); screen kept on, max brightness except red; "Girar"
  turns it 180° for the person opposite. Deep link `tool:pizarra?cartel=TEXTO` opens it directly.
- **Save as image**: rendered on white with the light palette at the on-screen size, PNG; Android opens the system
  "save as" picker (`ACTION_CREATE_DOCUMENT`, no storage permission); the browser downloads it.
- **Saved whiteboards**: named copies in `SecurePlanStore` (same AES-GCM store as "Mi plan", ids `pizarra.*`, index in
  `pizarra.index`), list to open/delete. The current drawing is autosaved there too (`pizarra.current`, 0.6 s after a
  change and when leaving), so it survives process death; rotation does not recreate the activity. "Borrar mis datos"
  wipes all of it. Deleting a copy overwrites it with an encrypted empty value (the store has no per-item delete).
- Coordinates are relative to the canvas top-left, so strokes drawn near the bottom/right in full screen can fall
  outside the smaller in-page canvas (they are kept, and reappear in full screen).
- Not done yet: sharing the PNG through the share sheet (needs a FileProvider path), linking saved whiteboards from
  the "Mi plan" screens, moving older labels (only the last one placed can be dragged), QR/mesh sharing.

## Share OffArk and protect my data (F36, F38)

### Compartir OffArk (F36)

Opened from the Mi kit tab ("Compartir OffArk con otro móvil"), Settings → About, and `tool:kit?v=compartir`.
Two tabs: **Enviar** (send) and **Recibir** (receive from another phone).
Code: `share/AppShare.kt` (expect + page builder), `share/ShareContent.kt` (share manifest, `SharePolicy` whitelist,
receive state), `share/ShareScreen.kt`, `share/ReceiveScreen.kt`, `androidMain/.../share/AppShare.android.kt`,
`androidMain/.../kit/share/` (local server, `ShareCatalog`, hotspot), `androidMain/.../kit/receive/` (LAN-only client,
resumable downloader, `ShareReceiver`).

| Way | How | Needs |
|---|---|---|
| **Send the file** | The installed base APK (`applicationInfo.sourceDir`) is copied to `cache/share/offark-<version>.apk` and shared through the system share sheet (`ACTION_SEND`, `application/vnd.android.package-archive`, FileProvider path `share`). Quick Share / Nearby Share, Bluetooth, etc. come from the phone; our code has no Play Services | nothing |
| **Copy to Mi kit** | System "save as" (`ACTION_CREATE_DOCUMENT`) with that name, e.g. into the OffArk folder of the USB drive / microSD | nothing |
| **Wi-Fi page** | "Crear una red wifi": `WifiManager.startLocalOnlyHotspot` (the system picks name + password; shown with a `WIFI:` QR). Or "Ya estamos en la misma wifi" (also the system hotspot turned on by hand). A tiny HTTP/1.1 server (`kit/share/LocalShareServer.kt`, port 8080 or any free one, `Connection: close`, at most 6 clients, byte ranges) serves a bilingual page, the share manifest and the files ticked in **"Qué compartir"**: the app (ticked by default) and, unticked, the map zones of this phone (MapStore, phone memory or card) and the apps/maps/libraries/AI models of the Mi kit folder. The address is shown big + as a QR; download counter. Runs only while the screen is open (screen kept on); leaving stops server and hotspot and forgets the choice | `NEARBY_WIFI_DEVICES` (13+) or location (8–12), runtime, only for "Crear una red wifi" |
| **Receive** | "Recibir": type the address or read the sender's QR from a photo (same reader as Messages), see what it offers (nothing ticked), download. Maps go straight into the map (`MapStore.installLocal`, on the storage chosen for maps: phone or card); libraries, apps and models go into Mi kit (same folders as "Preparar Mi kit": `zim/`, `apk/`, `ai/`, `maps/`; manifest rewritten) when it has write access, else `Downloads/OffArk` (MediaStore pending entry, Android 10+; app folder on 8–9). Progress per file; partial files kept (`*.part`), so "Descargar" again resumes with a Range request; SHA-256 checked when the sender knows it (kit manifest, map index), a damaged file is deleted. Leaving the tab pauses | nothing |
| **Receiver steps** | 4 illustrated steps ("Instalar apps desconocidas"…) and an optional QR with the same steps as plain text | — |

- Split installs (Play / bundle: `splitSourceDirs` not empty) cannot be shared as one file: the screen explains it.
  Debug/release APKs installed from a file are single APKs.
- **Network isolation**: the server is in `org.offark.app.kit.share` because a listening socket needs `INTERNET`.
  It never connects out (no client sockets, URLs, DNS) and drops clients that are not loopback, link-local or
  private (10/8, 172.16/12, 192.168/16, fc00::/7). `KitNetworkIsolationTest.shareServerOnlyListensOnTheLocalNetwork`
  checks the source; `LocalShareServerTest` checks the page, the manifest, the APK bytes, HEAD, ranges (206/416),
  404 for anything else (no paths are mapped to files; items are served by opaque id, only while ticked), 405, 400
  and the address filter. Routes: `GET /`, `GET /offark-share.json`, `GET /d/<id>` and `GET /offark-<version>.apk`.
- **Share manifest** (`/offark-share.json`, `ShareManifests`): `{"format":1,"app":"offark","version":…,"items":[{id,
  kind: app|map|kit|route-gpx|points-gpx|file, type: apk|pmtiles|zim|obf|gguf|gpx|file, title, file, size, sha256?, path?, date, bbox, minzoom, maxzoom}]}`.
  The receiver drops any item that fails `SharePolicy.isValid` (safe id and file name, type matching the extension).
- **Privacy first**: only `apk`, `pmtiles`, `zim`, `obf` and `gguf` files can ever be offered (`SharePolicy.typeOf`);
  map zones only from the zone index (file inside the volume's maps folder, size as indexed); Mi kit files only
  with a safe path, not hidden or partial. `SharePrivacyTest` puts Mi plan, messages, GPX/KML routes, PIN, prefs,
  backups and photos next to the content and checks none is listed, and that `kit/share` never names the
  personal stores (lock, messages, mesh, my points, KeyValueStore, `filesDir`…).
- **"Mis cosas"** (F36 extension, `share/MyThings.kt`, `share/MineSection.kt`, `share/ShareForbidden.kt`,
  `androidMain/.../share/PickedFiles.kt`): a separate, collapsed section of "Qué compartir", nothing ticked. Personal
  things are offered **only** when the user ticks them one by one, and the selection is forgotten when leaving the
  screen (it lives in `LocalShareStatus`, reset by `stop()`):
  - my routes (each one served as GPX, kind `route-gpx`), my points (one GPX with the ticked ordinary points, kind
    `points-gpx`; "Marcar todos" skips sensitive ones);
  - **sensitive places** — provisions / stashes (`PointType.provision`), home, meeting points, Mi plan places and
    Mi plan routes — only one by one, after a stronger dialog ("Esto dice dónde están tus provisiones o tu familia…"),
    each as its own GPX; the dialog offers "Enviar cifrado a un contacto" (mesh point, M2c) when messages are available;
  - **files of the phone** ("Añadir archivos del móvil"): `ACTION_OPEN_DOCUMENT` (several, any MIME, also SD/USB),
    no storage permission, no persistable grant (read through the pick's temporary grant, only for this session),
    streamed with ranges, size and MIME shown, removable (kind `file`);
  - the first personal tick of a session shows "Cualquiera conectado a esta wifi podrá descargarlo" + the hotspot
    password tip. `MineSelection.toggle` enforces both notices (`MyThingsTest`).
  - **Never shareable** (`ShareForbidden`): PIN/lock data, identity keys, message stores (mine and the mule's),
    settings and backups. They live in app storage, which the share code never reads; a picked document is refused
    when its address is our own provider or points into app storage (`/data/data|user/N/<pkg>`,
    `Android/data|obb|media/<pkg>`, also %-encoded) or when the opened descriptor really resolves
    (`/proc/self/fd`) inside the app's folders. `SharePrivacyTest` + `MyThingsTest` cover it.
  - Manifest: optional `from` (the phone's name, only when "Mis cosas" are offered) and `mime` for files; the page
    lists them under "Compartido por esta persona". Old receivers drop the new kinds (`isValid`).
  - **Receiving**: GPX routes/points go into my map marked `from = <sender>` (`MyPoint.from`, `MyRoute.from`,
    `RouteMeta.from`, route `origin = "recv"`, `ReceivedGpx`): labelled "Recibido de …", and the points list has
    "Míos" / "Recibidos" filters, so they never mix silently with mine. Other files go to `Downloads/OffArk` (never
    into Mi kit). Each offered item shows what it is and where it will go before downloading.
- **Receiver network isolation**: `kit/receive/LanHttpClient` is a minimal GET client over a plain socket that only
  takes **literal private IPv4** addresses (10/8, 172.16/12, 192.168/16, 169.254/16; no host names, so no DNS, no
  redirects, no HTTPS/other schemes) and checks the address again right before connecting.
  `KitNetworkIsolationTest.receiverOnlyTalksToPrivateLanAddresses` and `ShareReceiveTest` (address parser, refusal of
  public/loopback targets, manifest, full download, resume, damaged file, item gone, sender gone) cover it.
- **Needs a real phone**: the emulator has no usable local-only hotspot, so the hotspot path is untested on hardware
  (Android 8–16, STA+AP concurrency varies: some phones refuse while connected to Wi-Fi → the screen suggests the
  system hotspot). The server and the receiver were tested on loopback (unit tests). On the receiving phone, Android
  may keep mobile data as default route for a Wi-Fi "without internet", but the page's private address is reached
  over Wi-Fi. Still to try on phones: serving from a USB-OTG Mi kit (SAF read speed), receiving several GB into
  Mi kit / Downloads, the card as map storage, and a cut + resume between two phones. Downloads run only while the
  receive tab is open (no foreground service yet).

### Proteger mis datos (F38)

Settings → Privacy → "Proteger mis datos" (`lock/`). Optional; off by default.

- **PIN** of 4–8 digits, stored only as PBKDF2-HMAC-SHA256 (60 000 iterations, 16-byte random salt;
  `lock/PinHash.kt`, plain Kotlin so the browser preview works the same; RFC 7914 / RFC 4231 / FIPS vectors in
  `PinHashTest`). Keys `lock.*` in the preferences.
- **Behind the PIN** (`LockGate` in `App.kt`, `Screen.isPersonal`): Mi plan forms (template guides) and their summaries,
  the in-app Ficha médica, my points and routes (`tool:mapa?v=mios|punto`), Mensajes and the "Proteger mis datos" screen
  itself. **Not** locked: the ICE card from the launcher shortcut / lock screen (`MedicalCardActivity`, for whoever
  helps you), guides, tools, the map tab (it still draws my points), Home (only dates, never content).
- **Wrong PINs**: 5 free tries, then 30 s, doubling per wrong PIN up to 15 min; persisted (killing the app does not
  reset it).
- **Auto-lock** after 1 / 5 / 15 / 60 min in the background (`MainActivity.onStop/onStart`). No "immediately": the
  camera app (QR photos) and system pickers also background the app and their result would be lost.
- **Fingerprint/face** (optional switch): framework `android.hardware.biometrics.BiometricPrompt`, Android 11+,
  `BIOMETRIC_WEAK`; **no androidx.biometric dependency**. The PIN always works.
- **Panic PIN** (optional, must differ): typed on the lock screen it **silently** wipes personal data (same set as
  "Borrar mis datos"), removes the lock and opens the screen empty. Both hashes are always checked, so timing does not
  tell them apart.
- **Forgot the PIN?**: no recovery; the only way is to wipe personal data and remove the PIN (explained in the dialog).
- **Emergency wipe**: in Settings, hold the button 5 s (filling bar, countdown) → confirmation dialog → wipe. The UI
  lists what is deleted (Mi plan + medical card, checklist ticks, tool logs, saved positions, points and routes, saved
  whiteboards, messages, contacts, messaging key) and what is kept (guides, tools, installed map zones, Mi kit, settings).
- Unit tests: `AppLockTest` (no PIN stored, unlock, backoff + restart, panic wipe, auto-lock, forgot PIN).
- Limits: the panic PIN cannot stop someone who already has a copy of the files (root/forensics); the PIN hash is in the
  app's private preferences (a 4-digit PIN is brute-forceable offline by someone who can read them: the real protection
  of the data remains the Keystore encryption). Tools' medication/tourniquet logs and the whiteboard are not behind the PIN.

## Phrases, read-aloud and medical card (F23, F39, F35)

### Emergency phrases (Tools → "Frases de emergencia", `tool:frases`)

- Data: `data/frases-emergencia.json` (12 languages, 8 categories, 54 phrases). `tools/build-content.mjs` copies it to
  `files/content/frases-emergencia.json` at build time (no hand-made copy). Model: `data/Phrases.kt`.
- "Mi idioma" defaults to the app language; "Su idioma" is remembered (`phrases.*` keys, wiped by "Borrar mis datos").
  Swap button. Category chips jump to each section; numbers 0–10 are a grid with big digits.
- Tapping a phrase opens a full-screen card: the text in THEIR language auto-sized up to 88 sp, mine small below,
  "Leer en voz alta", "Girar para la otra persona" (rotates the text 180° for someone sitting opposite), screen kept on.
- Languages whose `review` is "machine — needs native speaker review" get a discreet note on the list and on the card
  (today: every language except es/en).
- Scripts: `PhraseText` (tools/ui/PhrasesTool.kt) sets RTL layout + `TextDirection.Rtl` for `dir: rtl` (Arabic), the
  language's locale (`zh-Hans-CN` so Han glyphs are Simplified, `hi-IN`, …) and the system font for ar/uk/ru/zh/hi
  (Atkinson Hyperlegible is Latin-only). **Android needs no bundled font**: checked on API 36, the system Noto fonts
  render Arabic (joined, right-to-left), Devanagari conjuncts, Simplified Chinese and Cyrillic correctly.
- Browser preview only: Skia/wasm has no system fonts, so the Gradle task `webScriptFonts` downloads Noto Sans,
  Noto Sans Arabic, Noto Sans Devanagari and Noto Sans SC (OFL-1.1) once and subsets them to the characters of the
  phrase file (`files/fonts/script/*.ttf`, registered as fallbacks in `main.kt`). Same requirements as the emoji font
  (Python + fontTools, network on the first build); without them those scripts show as boxes in the browser only.

### Read guides aloud ("Escuchar")

- `platform/Speech.kt` (expect) → Android `TextToSpeech`, browser `speechSynthesis`.
- Offline only: Android picks an installed voice for the guide language with `isNetworkConnectionRequired == false` and
  without the `notInstalled` feature (preferring pt-BR, zh-CN, es-ES… when there are several). The app has no
  `INTERNET` anyway; forcing an on-device voice also keeps the engine from sending the text to a server. The browser
  uses `localService` voices only.
- `markdown/SpeechText.kt` turns the parsed guide into plain sentences: no Markdown symbols, emoji or arrows; code
  blocks (calculator/form/decision) and images skipped; table rows read as "cell, header: cell"; long paragraphs
  split at sentence boundaries (≤ 600 chars). One chunk = one utterance, so pause/resume and speed changes restart
  at the current chunk.
- Player bar at the bottom of the guide: Pause/Resume, Stop, "3 of 26", speed 0.75× / 1× / 1.25× / 1.5× (remembered
  as `tts.rate`). Foreground only: leaving the guide stops it; the activity's `onStop` unbinds the engine and the bar
  switches to "Resume" (tested: resume after returning re-binds and continues).
- No voice for the language → Android shows "No hay voz sin conexión…" + "Ajustes de voz" (system TTS settings);
  the browser hides the button.
- Manifest: `<queries><intent action TTS_SERVICE/></queries>` (package visibility, so the app can bind the engine on
  Android 11+). **Not a permission.**

### Medical card (ICE, "Ficha médica")

- Built on the fly from two encrypted Mi plan forms: `mi_plan-salud-familia` (per person: name, birth date, blood
  type, allergies, conditions, medication, cold-chain flag, devices, doctor, notes) and `mi_plan-contactos-emergencia`
  (contacts + "Número de emergencias"; falls back to the selected country's number). Mapping in `data/MedicalCard.kt`
  (unit-tested). Nothing is stored separately; nothing leaves the device.
- Big type, allergies in a red block, blood-type badge, large phone numbers. The empty state links to both forms and
  offers "Ver un ejemplo" (made-up data labelled EJEMPLO, never stored).
- Opened from Home (the "Ficha médica" tile and step), Settings, and an **Android static launcher shortcut** (long-press the
  icon → "Ficha médica"; `res/xml/shortcuts.xml`) that starts `MedicalCardActivity` (not exported, own
  `taskAffinity`, no way into the rest of the app).
- Settings → "Mostrar la ficha sobre la pantalla de bloqueo" (default **off**; the privacy trade-off is explained
  under the switch): when on, `MedicalCardActivity` calls `setShowWhenLocked(true)` (FLAG_SHOW_WHEN_LOCKED on API 26).
  If the card is open when the phone is locked, it appears when the screen is turned on, marked "Móvil bloqueado ·
  solo lectura"; Back returns to the keyguard. It never dismisses the keyguard, and `MainActivity` is never shown over
  it. The text also points to Android's own "Medical information". "Borrar mis datos" turns the option off.
- Browser preview: the same screen with the "web preview, unencrypted" note; no shortcut or lock screen.

Verified on the emulator (API 36, temporary PIN): the shortcut opens the card; with the option on, the card shows over
the keyguard and Back goes to the keyguard; with it off, the keyguard covers it.

### Limitations

- Voices: the emulator's Google TTS has only **en-US** installed offline; es, ar, hi, zh… report "no offline voice"
  until the user installs them in Android settings (needs a connection once). Real phones vary; sw and uk may have no
  offline voice on many engines. Pronunciation of the machine-translated phrases is unverified.
- The lock-screen card only appears if it was the screen in front when the phone was locked (an Android rule for
  `showWhenLocked`); a launcher shortcut cannot be opened from the lock screen.
- Pictograms: see the next section. Phrases whose `pictogram` id has a matching pictogram show it (alias list in `data/pictogramas.json`).
- New icons (`tool_phrases`, `ic_pause`, `ic_heart_pulse`, the shortcut icon) were converted by hand from Lucide,
  not through `tools/svg-to-vector.mjs`.

## Pictograms, phrase search and text size (F24, F23, F39)

### Pictograms (Tools → "Pictogramas", `tool:pictogramas`)

For talking with someone without a common language, or who cannot read: point at a picture and show it.

- Data: `data/pictogramas.json` (70 pictograms, 7 categories: Básico, Necesidades, Salud, Cuerpo, Personas, Seguridad,
  Cómo estoy). Each has an OpenMoji hexcode, the word in the phrase book's **12 languages** and `aliases` (phrase-book
  `pictogram` ids that get this picture). ES and EN words are reviewed; the other 10 languages are machine translations
  marked for native review (same note as the phrases). Copied by `tools/build-content.mjs`; model in `data/Pictograms.kt`.
- Pictures: **OpenMoji 15.1.0** colour SVGs (**CC BY-SA 4.0**; ARASAAC was ruled out because it is non-commercial)
  converted to vector drawables `composeResources/drawable/picto_<id>.xml` by `tools/pictos/build-pictos.mjs` (no
  dependencies; handles exactly OpenMoji's SVG subset and fails on anything else; downloads the pinned SVGs from
  jsDelivr or reads `--src <dir>`). 226 KB of XML for 70 pictograms (~50 KB compressed); budget 300 KB, checked by
  `PictogramDataTest`. Attribution: NOTICE, `files/licenses/OpenMoji-CC-BY-SA-4.0.txt`, Settings → licences and the
  foot of the board.
- Themes: OpenMoji is drawn for a light background, so pictures sit on a white "card" in light and dark themes (like
  guide diagrams); in *Noche roja* the same luminance-to-red filter as the diagrams turns them red on black.
- Screen (`tools/ui/PictogramsTool.kt`): "Mi idioma / Su idioma" shared with Frases; category chips; adaptive grid
  (tiles ≥ 104 dp: picture, word in their language, mine below). Tap → full screen (picture as big as fits, word
  auto-sized, mine below, "Leer en voz alta" with the same offline TTS as Frases, "Girar para la otra persona",
  "Añadir a la frase", screen kept on).
- **Hacer una frase**: a chip switches taps to "add to the sentence" (up to 8 pictures). The bar shows them in order with
  Mostrar / quitar el último / borrar. "Mostrar" lays the pictures out as big as possible (`pictoColumns`) with the
  sentence below; TTS reads the joined words ("Dolor Barriga"; no spaces in Chinese; only the last word keeps its
  ¡!/¿?). The sentence lives in memory only (nothing personal is stored).
- Links both ways: Frases → "¿Sin idioma común? Usa los pictogramas", Pictogramas → "Frases completas en 12 idiomas".
  Home tools row: "Pictos".

### Phrase search and "Mis frases" (F23)

- Search field at the top of Frases: every word must appear in the phrase in my language, theirs or English (case and
  Latin accents ignored, `PhraseBook.search`). No result → link to the pictograms.
- Star on each phrase → "Mis frases", a section (and chip) at the top, in the order starred. Stored as `phrases.fav`
  (ids only), wiped by "Borrar mis datos" like the language choices (`Phrases.forget()` also clears memory).
- Phrases show their pictogram (48 dp) when there is one, and the card shows it big above the text.

### Text size in guides (F39 "Texto grande")

- Settings → "Tamaño del texto en las guías": Normal / Grande (1.25×) / Muy grande (1.5×), with a live sample. Stored as
  `textScale` (a preference, not personal data: "Borrar mis datos" keeps it).
- `GuideTextScale` (ui/Screens.kt) multiplies the system font scale inside the guide body (so it works even if the
  system size was never changed, and adds to it if it was). Guides, Mi plan forms, decisions and calculators grow; the
  read-aloud bar and the app chrome keep the system size. Checked at 1.5× in the browser preview (17 nov 2026,
  the app's 600 dp content column): headings, tables and calculator fields wrap and nothing is clipped. Not yet
  checked on a 360 dp phone screen.

### Offline translation (F22, Tools → "Traducir", `tool:traducir`)

Free text in, translation out, with no network. Design, sizes and licences: `docs/DISENO_TRADUCCION.md`.

- Engine: **bergamot-translator** (Firefox Translations, Marian; MPL-2.0, unmodified) + OffArk's JNI glue, prebuilt as
  `androidMain/jniLibs/arm64-v8a/liboffark_translate.so` by `native/bergamot-android/build.sh` (NDK 27, Android 9+,
  arm64 only; Gradle builds nothing native). Kotlin: `org.offark.app.translate` (`MtModels`: model discovery, routing
  through English, Bergamot config; `Translator`: expect/actual, Android = JNI on one background thread, wasm = stub).
- Models: Mozilla's own files (MPL-2.0) in Mi kit, catalogue items `mt_es_en` (esencial), `mt_fr_en`, `mt_pt_en`,
  `mt_uk_en`, `mt_ar_en` (completo). `source: mozilla` + `files:` (URL, bytes, SHA-256 pinned by
  `tools/mt/mt-models.mjs`); the kit engine (phone and PC builder) downloads each file to
  `OffArk/translate/<from>-<to>/` and the manifest lists them as `type: mt`. The tool copies a pair to the phone
  (`files/drive/translate/…`, "Instalar en el móvil", SHA-256 checked) so it works without the USB drive.
- Screen (`tools/ui/TranslateTool.kt`): only installed pairs can be picked; swap; text box (2000 characters max);
  result with Copy, read aloud (offline TTS, if a voice exists) and "Enseñar a la otra persona" (full screen, turn
  upside down, screen kept on). Pairs without English go through English (shown). Fixed warning: machine translation,
  use the reviewed Emergency phrases for health. No pair → "Añádelo en Mi kit". Frases links here and back.
  Deep link: `tool:traducir?text=…&from=es&to=en`.
- Models are loaded on the first translation and freed when leaving the tool.

## Messages (F6–F7, sneakernet v1)

Design: `docs/DISENO_COMUNICACION.md` §1–§3, §6. Opened from Tools → Mensajes (no Home card until the mesh is automatic, see H1), or a
`tool:mensajes` link. Each view (contacts, compose, QR, message…) is its own back-stack entry
(`tool:mensajes?v=contacts`, `?v=qr&sent=<id>`…), so Back works as everywhere else.

Messages are standard **LXMF "paper" messages** (`lxm://` + base64url), so they interoperate with
Reticulum/LXMF software. Contacts use the **`lxma://<address>:<public key>`** link that Columba uses.

```
messages/LxCrypto.kt          expect: SHA-256, HMAC, AES-CBC, X25519, Ed25519 (Android: Bouncy Castle + JCA; web: not available)
messages/Lxmf.kt              LXMF codec: addresses, pack/sign, Token encryption, lxm:// and lxma://, fingerprint, telemetry
messages/MsgPack.kt           minimal MessagePack (smallest encodings, like the reference) + hex/base64 helpers
messages/QrCode.kt            QR encoder (byte mode, v1–40), shared by Android and the browser preview
messages/Messages.kt          state: identity, contacts, inbox, sent, carried; one JSON in SecurePlanStore
messages/MessagesPlatform.kt  expect: read a QR from a photo / image, save a QR as PNG
messages/ui/MessagesUi.kt     screens
androidMain/.../messages/     Bouncy Castle, ZXing decoding, camera / photo picker / "save as"
```

| Feature | Android |
|---|---|
| Identity | One X25519 + Ed25519 key pair (64-byte private key, same layout as an RNS identity), created on first use. Stored with everything else in `SecurePlanStore` (AES-256-GCM, Keystore key). Shows the LXMF address and an 8-digit check code to compare aloud |
| Contacts | "Mi QR de contacto" shows `lxma://…`; "Añadir contacto" reads one (photo, image, paste, or a tapped `lxma://` link). The address must match the key; the dialog shows the other person's check code |
| Send | Text, one-tap "Estoy bien", "SOS con posición" (GPS like Tools → GPS: permission asked only here; live fix, else last known, or without position). Encrypted to the contact as an LXMF paper message, shown as a full-screen QR (max brightness, screen kept on) + copy text, save PNG (system "save as", no permission), share as text. One QR only (≤ 2 210 bytes; warning above ~1 KB) |
| Fields | `FIELD_CUSTOM_TYPE` (0xFB) = `org.offark.ok` / `org.offark.sos` / `org.offark.point`; `FIELD_CUSTOM_META` (0xFD) = `{expires, ack, pk}` (`pk` = my public key, F6e, switch "Incluir mi tarjeta de contacto", on); SOS also `FIELD_TELEMETRY` (0x02) in Sideband's location format; a shared point `FIELD_CUSTOM_DATA` (0xFC) = `{n, t, la, lo, s, c, o}`. Other clients just see the text |
| Reply (F6e) | "Responder" on a message from a contact. From someone who is not a contact: if the message carries `pk` and it matches the source address and the signature, "Añadir como contacto" with the 8-digit code to compare aloud; otherwise "pídele su QR de contacto" |
| Shared point (F5b/M2c) | From a point's card on the map: "Compartir" → as text / "Enviar a un contacto" (`tool:mensajes?v=compose&k=org.offark.point&pt=<id>`) / "Publicar en el tablón". The received message shows "Añadir a mis puntos" and "Ver en el mapa" |
| Receive | "Foto de un QR" (`ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT` to `cache/qr/`, **no `CAMERA` permission**), "Desde una imagen" (photo picker), "Pegar texto", and an intent filter for `lxm://` / `lxma://` (the camera app's QR reader can open OffArk; `MainActivity` is `singleTask`). Decoding: ZXing core. Decrypt, verify the signature against the contact's key ("Firma comprobada" / "Sin verificar" / bad-signature warning), dedup by message id |
| Carry (mule) | A message for someone else is kept encrypted ("Llevando para otros"), dedup by SHA-256 of the paper message, 14 days, max 200 messages / ~1 MB (oldest dropped). Its QR can be shown to pass it on. The carrier cannot see the type (it is encrypted), so the SOS 3-day expiry only travels inside the message |
| Wipe | "Borrar mis datos" also deletes identity, contacts and messages |
| Browser preview | "Android only" card + a sample LXMF QR (from the test vectors) |

New dependencies: Bouncy Castle `bcprov-jdk18on` 1.80 (MIT; lightweight API only, no JCA provider) and ZXing
`core` 3.5.3 (Apache-2.0). Release APK (R8): 2.70 MB → 2.83 MB (+124 KB for both libraries and the feature); Bouncy Castle data files are excluded in `packaging` (they added 1.2 MB).

### Interop and tests

- `androidUnitTest/.../LxmfVectorsTest.kt`: vectors generated with **Python lxmf 1.3.0 / rns 1.6.0** (fixed keys,
  ephemeral key and IV): OffArk produces **byte-identical** packed messages, paper messages and `lxm://` URIs, and
  reads them back (signature, fields). Addresses and the `lxma://` format checked too.
- `QrCodeTest.kt`: every version 1–40 × L/M/Q/H decoded by ZXing; a full rendered-image pipeline.
- `commonTest/.../MsgPackTest.kt`: encodings, round trip, base64.
- End to end on the emulator against a real Python `LXMRouter`: OffArk → Python (text and SOS, decoded from a
  screenshot of the QR, `signature_validated = True`), Python → OffArk (QR image via the photo picker and `lxm://`
  intent; "Firma comprobada"), duplicate detection, a message for a third party stored as carried.

### Limitations / pending (see docs/BACKLOG.md F6a–F6e)

- Not yet tried with the real Sideband or Columba apps; Sideband's map rendering of our SOS telemetry is unverified
  (format taken from its source). Sideband shares only the address (no public key), so adding a Sideband user needs
  an `lxma://` link (Columba has one). Ratchets/stamps are not used (paper messages skip stamps in LXMF).
- The USB drive as mule (`OffArk/mensajes/<msgid>.lxm`) is not done: the drive is opened read-only today.
- No multi-QR, no animated QR (`CAMERA` is not declared on purpose).
- `ACTION_IMAGE_CAPTURE` without `CAMERA` and the camera's QR reader with long `lxm://` links are unverified on
  Samsung/Xiaomi; the emulator was tested with the photo picker and VIEW intents.
- Our crypto uses only library primitives but has had no external review yet.

## Mesh (F8: Bluetooth LE between OffArk phones)

Design and decisions: [docs/DISENO_MESH.md](../docs/DISENO_MESH.md) (§12 = what is implemented). Field test:
[docs/PRUEBA_MESH.md](../docs/PRUEBA_MESH.md). The protocol core (OAM v1, Noise NN, GCS, mule, receipts)
is pure Kotlin in `org.offark.app.mesh` (commonMain); this section is the part that touches Android.

| Piece | Where | What |
|---|---|---|
| Engine | `mesh/MeshEngine.kt` (common) | Between a radio and the store: who to connect to (`MeshPeers.kt`: smaller ephemeral id connects, equal summaries skip, 1 min after a change, backoff 5 s → 5 min), runs `OamSession`s over links, commits to Messages when no session runs and reopens (picks up what the app changed). One thread (main) |
| Store | `messages/MessagesMeshStore.kt` | Holds **one** `MessagesMesh.Bridge`; returns what changed for notifications (new message, first 🤝, ✅) |
| BLE transport | `androidMain/.../mesh/ble/BleTransport.kt` | Connectable legacy advert (service UUID `3480c7f0-0a02-4c1b-84f7-3831facc9e42` + TX power) and 13-byte scan response (`MeshAdvert`); scan **filtered** by the UUID; GATT server and client in every phone: `rx` = write with response (central → peripheral, the response is the flow control), `tx` = notify (one at a time, waits for `onNotificationSent`); MTU 517 → frames of up to 512 B. No L2CAP in v1 (GATT works from Android 8; L2CAP is M4). Handles Bluetooth off/on (receiver), revoked permissions (`SecurityException` → state), no advertiser / `FEATURE_UNSUPPORTED` (central only: such a phone always connects, since nobody can find it), GATT 133 (close + engine backoff), scan registration errors and the "5 starts / 30 s" limit, scan restarted every 25 min |
| Service | `androidMain/.../mesh/MeshService.kt` | Foreground service `connectedDevice`, notification "OffArk mesh activa · N móviles cerca · Normal" with "Apagar"; `START_STICKY`; kill detection (a run that did not stop cleanly + `ApplicationExitInfo` reason) and "gap" events (Doze); battery sample every 15 min; notifications for a new message, the first 🤝 and ✅ |
| Boot | `MeshBootReceiver` | `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`: restarts the service only if the user had the mesh on and the permissions are still granted |
| Screens | `messages/ui/MeshUi.kt` | Status card on top of Messages; `?v=mesh-intro` (explanation + permissions; opened once the first time Messages is used, DM2), `?v=mesh-battery` (guide per brand from `Build.MANUFACTURER`, `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, autostart screens of Xiaomi/Huawei/Oppo/Samsung when found, app settings), `?v=mesh` (status + settings), `?v=mesh-test`, `?v=mesh-diag`; Sent shows **🤝 lo lleva N · 🔁 en unos N móviles · ✅ entregado** as tinted Lucide icons (they follow Noche roja); Compose: "Enviar por la mesh" + "Por QR (sin mesh)"; the QR reader is the "Por QR (sin mesh)" section at the end of Messages; Home card "Mensajes · red mesh" (H1 slot); Settings → "Red mesh" (on/off, Normal/Ahorro, receipts, counter, test mode) |
| Browser preview | `MeshPlatform.wasmJs.kt` | "Solo en Android" |

**Duty cycle per mode** (`MeshProfile`):

| Profile | When | Scan | Advertise | Links | Same peer again |
|---|---|---|---|---|---|
| Normal | default, app in background | continuous `LOW_POWER`, filtered (screen off: Android cuts it to 512 ms / 10.24 s) | `INTERVAL_HIGH` (~1 s), TX medium | 4 | 1 min after a change; 10 min without summaries |
| Activo | app on screen (Normal) | `BALANCED` | `INTERVAL_MEDIUM` (250 ms) | 4 | 20 s after a change; budget `SessionConfig.ACTIVE` |
| Ahorro | chosen | `LOW_POWER` 10 s every 5 min | `INTERVAL_HIGH`, TX low | 2 | 5 min after a change; 30 min |
| Prueba | automatic test running | `LOW_LATENCY` | `INTERVAL_LOW` (100 ms) | 4 | 5 s after a change |

**Permissions added** (asked only when the user turns the mesh on): `BLUETOOTH_SCAN` (`neverForLocation`),
`BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` ("Dispositivos cercanos", Android 12+); `BLUETOOTH` and
`BLUETOOTH_ADMIN` with `maxSdkVersion=30` plus the already declared `ACCESS_FINE_LOCATION` on Android 8–11;
`POST_NOTIFICATIONS` in the same request. Install time: `FOREGROUND_SERVICE_CONNECTED_DEVICE`,
`RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (fine for APK/F-Droid; to review before
Google Play). `uses-feature bluetooth_le required=false`. **No network**: `KitNetworkIsolationTest` still passes.

**Test build** ("versión fácil" of PRUEBA_MESH.md):

```bash
./gradlew :composeApp:meshTestApk -Poffark.meshTest=true                     # phones (ARM)
./gradlew :composeApp:meshTestApk -Poffark.meshTest=true -Poffark.x86=true   # + emulators
# -> composeApp/build/outputs/mesh-prueba/offark-mesh-prueba.apk  (version 0.1.0-mesh-prueba, debug-signed)
```

In that build "Modo prueba de la mesh" (Settings → Red mesh) starts **on**; in normal builds it is off and
the switch is there for anyone who wants to help with a test. Test mode adds, in Messages: **"Probar la
mesh"** (1 permissions → 2 battery guide → 3 automatic test: fast profile, one test message, time to find
the other phone and to the first exchange, distance by signal, test messages received per phone, best
speed, battery start → now, kills) and **"Diagnóstico mesh"** (phones seen with signal and distance,
encounters, messages passed, kills, battery, last events, "Enviar 50 de prueba", "Guardar informe" →
JSON in Mi kit when it is writable, else the system "save as"; "Compartir informe" → share sheet).
Test messages are real LXMF to a **public** test identity (`MeshTestKit`): any phone carries them, test
phones open and log them; they never reach an inbox and live 1 day.

**Two emulators** (this PC, emulator 36.2.12): the emulator's virtual Bluetooth (netsim, `netsimd.exe`
starts with the first emulator) joins every emulator on the host, **no flags needed**. Second AVD
`OffArk_Mesh_B` = a copy of `Medium_Phone.avd/config.ini` (4 cores, 2 GB) with its own data:

```bash
emulator -avd OffArk_Mesh_B -no-boot-anim -no-audio   # Medium_Phone_API_36.1 = the other one
adb -s emulator-5554 install -r <apk>; adb -s emulator-5556 install -r <apk>
```

Checked between the two (API 36): advertising + filtered scan with scan response, GATT both ways with MTU
517 (frames of 512 B), Noise + sync, a message A → B in ~2.4 s from the start of the test, 50 test messages
in ~1.9 s (~9 KB/s), receipt back (✅), a message for a third phone carried by B (🤝 1 · 🔁 2), the
notifications, reinstall → `MY_PACKAGE_REPLACED` restarted the service and the gap was logged as a kill
with reason "installPackageLI". The emulator reports RSSI **+20 dBm**, so distance shows "?" there.
Cost on this PC: each emulator ~2–2.6 GB RAM and ~30–37 % of one core while idle on screen.

Unit tests (JVM, `MeshEngineTest`): two engines over a fake "air" (in-memory links like GATT) deliver a
message and get the receipt back; a mule carries a message between two phones that never meet and
brings the receipt back; a phone that cannot advertise still connects; equal summaries never connect;
peer-table backoff and rate limits; test messages open with the public test key.

Not verified without real phones: battery per mode, screen-off behaviour over hours (Doze + FGS), phone
makers that kill services, BLE between different chips, RSSI→distance. That is what PRUEBA_MESH.md measures.

## Ask OffArk ("Pregunta a OffArk", F18)

Answers a question with the parts of the guides that answer it. Retrieval only: no AI model, no network.

| Piece | Where |
|---|---|
| Passages | `tools/build-content.mjs` cuts every guide into its `## ` sections as plain text → `files/content/qa-es.json`, `qa-en.json` (~360 KB each, ~130 KB each compressed in the APK: the release APK grows ~0.26 MB; ~880 sections per language; Mi plan forms left out). Also the text of each guide's `⚠️` sections and the `tool:` links of each section |
| Synonyms | `data/ia-sinonimos.yaml` (groups of single words: *sangrar / hemorragia*, *potable / potabilizar*, *quemadura / quemar*…) |
| Engine | `data/Qa.kt`: `QaText` (lowercase, accents folded, ES/EN stopwords, light stemming), `QaIndex` (BM25 over guide title ×3, tags ×2, section heading ×2, text ×1; a synonym counts at 0.7 and a question word scores once through its best term), excerpt of 2–4 sentences with the matching words in bold. Built in memory on first use (one JSON read) |
| Screen | `ui/AskScreen.kt`. Entries: the **Preguntar** pill in Home's search field, the **Buscar / Preguntar** switch at the top of Search (both share the query and one back-stack slot), a card at the top of Tools, and the deep link `tool:preguntar` |
| What it shows | "Respuesta sacada de tus guías"; up to 5 passages (2 per guide at most, none below 35 % of the best score): guide · category, section, excerpt, **Abrir guía**, the section's tool buttons; health guides carry the fixed health warning plus the guide's own "⚠️" lines. Then "Herramientas relacionadas" and either the **Respuesta con IA** card ("OffArk + IA") or a card pointing to PocketPal in Mi kit |
| Tests | `QaEvalTest` (androidUnitTest): eval set `docs/ia/preguntas-eval.yaml` (75 answerable questions ES+EN + 5 out of scope). **Top-3 hit rate 96.0 % (72/75)**, target ≥ 85 %. `OFFARK_QA_DUMP=<file>` writes the passages per question for desktop model runs |

### AI answer ("Respuesta con IA", F19, only in the "OffArk + IA" build)

Under the passages, a local model can write a short answer **from those passages only**. Design, models, RAM
thresholds and phone checklist: `docs/ia/DISENO_IA.md`.

| Piece | Where |
|---|---|
| Engine | llama.cpp **b12470** (MIT, unmodified) + OffArk's JNI glue, prebuilt by `native/llama-android/build.sh` into `src/androidIa/jniLibs/arm64-v8a/` (~5 MB compressed, 7 CPU variants picked at run time; arm64, Android 9+) |
| Build | Build types `ia` (debug key) and `iaRelease` add only those libraries; every other task and path is unchanged and the normal APK carries no native AI code. Same application id: "OffArk + IA" installs over OffArk keeping the data |
| Kotlin | `org.offark.app.llm`: `LlmPrompt.kt` (prompt in es/en/fr/pt, health block, number check), `LlmModels.kt` (catalogue models, choice by RAM, free-licence recommendation), `LocalLlm` (expect; Android: JNI, RAM, thermal status, watchdog; browser: unsupported); screen `ui/AskAi.kt` |
| Models | Mi kit `type: gguf` items with `ram_gb`/`avail_gb` (`catalog/manifest.yaml`): Qwen2.5 0.5B and 1.5B Instruct (Apache-2.0, recommended); Gemma 3 1B and Llama 3.2 3B are restrictive licences, optional and never recommended. Copied to the phone from the card ("Instalar en el móvil") |
| Never | Health / first aid (guide category or health words in the question): no generation, the guides are shown. Numbers not in the passages: the answer is hidden |
| Tests | `LlmTest` (commonTest: prompt, health block, checks, RAM choice, catalogue parsing, UTF-8 streaming, watchdog), `LlmPackagingTest` (real catalogue and licences, libraries only in the IA build, no PC paths, JNI names). The engine itself needs a real arm64 phone |

In the normal APK the card is replaced by the PocketPal hint, as before.

## Tablón (F11: local notice board over the mesh)

Design, format, anti-spam and privacy decisions: [docs/DISENO_MESH.md §14](../docs/DISENO_MESH.md#14-tablón-responder-y-compartir-puntos-rama-feattablon).
Tool **Tablón** (`tool:tablon`, Tools → Comunicarse, also a row in Messages). Public, signed, **not encrypted** notices
that travel like messages (envelope type 3) but in their own box and quota.

```
mesh/Board.kt              notice format (signed LXMF packed + author key), proof-of-work stamp, BoardCategory/BoardPrecision, BoardBox (policy)
messages/Tablon.kt         notices stored in the Messages document (Messages.board / boardHidden), post / delete / hide, mesh bridge
messages/SharedPoint.kt    a point inside a message or notice (FIELD_CUSTOM_DATA) + SenderKey (F6e)
messages/ui/BoardUi.kt     list (`tool:tablon`, `?id=` puts one first), new notice (`?v=new[&pt=<point id>]`)
```

| Piece | What |
|---|---|
| List | Category chips (aviso, agua, comida, ayuda, peligro, se busca/perdido, ofrezco), "Más nuevos" / "Más cercanos" (from the last saved fix; no GPS here), author "Tú" / "Ana (contacto)" / "Desconocido · código 1234 5678", age and expiry, place (approximate/exact) and distance, "Ver en el mapa", "Añadir a mis puntos" (if it carries a point), "Escribirle" (contacts) / "Añadir a contactos" (key in the notice, code shown), "Ocultar a este autor" (this phone only: not shown, not carried; "Volver a mostrarlos"), "Borrar mi aviso" (signed deletion that propagates) |
| New notice | Category, text ≤ 280 characters with counter, place: none / **approximate ~100 m (default)** / exact, from the last saved fix or from the shared point, lasts 1/2/3/7 days (default 2), public warning; strong warning for stashes, homes and meeting points. "Publicar" signs it and makes the stamp off the main thread ("Firmando…"). 5 per day |
| Map | Layers panel → "Avisos del tablón (N)" (on by default; plain pref `map.board`): notices with a place, in the my-points source as rounded-square markers in the category colour (my points are discs; Noche roja turns them red like the rest); tap → card with "Abrir en el tablón" |
| Mesh | Peers announce `CAP_BOARD` in `HELLO`; notices only go to peers that announce it (older builds never get one). The advertised summary now includes notice ids. Battery profiles unchanged |
| Storage | Inside the encrypted Messages document: "Borrar mis datos" wipes them; old builds ignore the new fields |
| Browser preview | "Android only" card (no crypto there) |

Tests: `BoardTest` (format, forgeries, fuzz, rate limits, deletions, expiry, quota, 8-phone simulator, spammer, old peers,
point + sender key through a mule, stamp cost: 18 bits = 17–42 ms on the PC JVM).

## Mi kit tab (phase 2; was "Pendrive")

"Mi kit" is the OffArk folder with its catalogue (`offark-manifest.json`). It can be on a **USB drive, a microSD
card or the phone's own storage**; the app only reads the folder the user picks. The screen opens with what
already works without the kit (guides, tools, Mi plan, the basic world map) and what the kit adds (libraries,
detailed maps, local AI, extra apps), then the "Preparar Mi kit" card (the phone fills the folder from the internet;
"Actualizar o ampliar Mi kit" once a kit exists; see "Preparar Mi kit (F4b): screen"). Code ids keep the old names (`Tab.USB`, `UsbScreen`, `usb_*` strings,
`usb.*` keys). "Pendrive" stays in the texts that are about USB only (exFAT, OTG).

Design: `docs/DISENO_PENDRIVE.md`. The drive can also be prepared on a PC: `builder/make-manifest.mjs` writes
`OffArk/offark-manifest.json` (format: `catalog/offark-manifest.schema.json`, see `builder/README.md`).

```
data/Drive.kt                  manifest model + parser (format check, path sanitising, sections, usb: link lookup)
data/DriveState.kt             app-wide state: status, manifest, copy/verify jobs (survive navigation)
platform/UsbDrive.kt           expect: read, open, Files app, copies, SHA-256, USB hardware, picker, volume events
ui/UsbScreen.kt                Mi kit tab, open/install dialogs, guide footer
androidMain/.../UsbDrive.android.kt   SAF + FileProvider + StorageManager + runtime broadcast receivers
wasmJsMain/.../UsbDrive.wasmJs.kt     "Android only" + bundled files/drive/sample-manifest.json
```

| Feature | Android |
|---|---|
| Choose the drive | `ACTION_OPEN_DOCUMENT_TREE` (starts at `<USB volume>:OffArk` when one is mounted), `takePersistableUriPermission` (read + write: write is used only by "Preparar Mi kit"). The URI is remembered. Choosing the drive root also works if it contains `OffArk/` |
| Drive gone | Detected on open, on resume, and by runtime receivers for `MEDIA_MOUNTED/UNMOUNTED/REMOVED/EJECT/BAD_REMOVAL` and `USB_DEVICE_ATTACHED/DETACHED` (never in the manifest). Shows "No encuentro el pendrive" + the copies on the phone (from the last manifest seen) |
| exFAT plan B | If `UsbManager` lists a mass-storage device but no removable volume is mounted, explains exFAT/FAT32 |
| List | Grouped: Libraries, Maps and routes, Local AI, Apps, Documents, Other. Size, language, target app, "Imprescindible" badge |
| Open | `ACTION_VIEW` + `content://` + `FLAG_GRANT_READ_URI_PERMISSION`, `setPackage` in `open_with` order (Kiwix standalone → Kiwix Play; OsmAnd+ → OsmAnd → Organic Maps for GPX). Installed app without a VIEW handler (PocketPal) → launched + steps. `open_with` empty → system chooser. OsmAnd/PocketPal: warning that they copy the file |
| Missing app | Offers the APK from the drive: "Abrir Archivos" opens the system Files app in `OffArk/apk/` + install steps. No `REQUEST_INSTALL_PACKAGES` |
| APK items | "Instalar" (same steps) or "Abrir app" when installed (needs the package in `<queries>`) |
| Copy to phone | `critical` items only. `getAllocatableBytes` check (+100 MB margin), "Liberar espacio" (`ACTION_MANAGE_STORAGE`), copy to `files/drive/<path>.part`, SHA-256 while copying, rename. Copies open through a `FileProvider` (`files/drive/` only) |
| Verify | SHA-256 on demand, with progress |

Manifest changes: `<queries>` for Kiwix (2), OsmAnd (2), Organic Maps, PocketPal, Briar and DocumentsUI (package visibility, not a permission); `uses-feature usb.host required=false`; a non-exported `FileProvider`.

Emulator test (no real USB): push a fake drive to shared storage and pick it in the picker.

```bash
node builder/make-manifest.mjs /tmp/fake/OffArk
MSYS_NO_PATHCONV=1 adb push /tmp/fake/OffArk /sdcard/Download/   # Git Bash: stop path mangling
# Mi kit tab -> Elegir carpeta OffArk -> Download -> OffArk -> Use this folder -> Allow
```

Not verified without hardware: real USB OTG volumes (exFAT/FAT32, permission after unplug/replug), the
"attached but not mounted" detection, forwarding the grant to Kiwix/OsmAnd/PocketPal (verified only with
the system HTML viewer on the emulator), APK signer check before install (not implemented yet).


## Preparar Mi kit (F4b): engine

**Mi kit** = the OffArk folder the user picks with the system folder picker: a USB drive, a microSD card or a
folder of the phone. The engine fills it from the internet **when the user asks** (docs/ARQUITECTURA.md, decision
of 18 nov 2026: one app, `INTERNET` only for this) and writes the same `OffArk/offark-manifest.json` as the PC
builder, so the Mi kit tab, the map zones and the guides' `usb:` links work the same. The screen is described in
"Preparar Mi kit (F4b): screen" below; a debug-only harness also drives the engine from adb.

```
kit/KitCatalog.kt, KitPlan.kt      commonMain: catalogue model, plan (profile + languages + zones -> files), sources
kit/KitSourceParsers.kt            commonMain: Kiwix listings + .meta4/.sha256, GitHub releases, F-Droid index-v2,
                                   HTML listings, Protomaps builds.json, Hugging Face URLs (pure parsers)
kit/KitManifest.kt                 commonMain: port of builder/make-manifest.mjs (same JSON byte for byte) + hash cache
kit/KitEngine.kt                   commonMain: API for the UI (expect object KitEngine, KitState, folder picker)
kit/KitSizes.kt                    commonMain: recommended drive size, "Mi zona" size estimate, pack groups
kit/MapDownload.kt                 commonMain: API of the direct map download (one zone to the phone, no kit folder)
androidMain/kit/MapDownload.android.kt  KitRunner over files/kit-maps/ -> MapStore.installLocal (+ optional copy to Mi kit)
androidMain/kit/KitHttp.kt         HttpURLConnection: manual redirects (Range kept), HTTPS only. The ONLY network client
androidMain/kit/KitRunner.kt       resolve -> free space -> download / extract -> verify -> manifest (plain JVM)
androidMain/kit/PmtilesExtract.kt  PMTiles v3 extract by HTTP range requests (like `pmtiles extract`), resumable
androidMain/kit/SafKitStorage.kt   SAF tree: "rw" descriptors positioned at the resume offset, .part + rename, statvfs
androidMain/kit/KitService.kt      dataSync foreground service, progress notification (Pause/Cancel), wake + Wi-Fi lock
androidDebug/kit/KitDebugActivity  debug builds only (+ src/debug/AndroidManifest.xml): adb harness, own folder grant
tools/build-catalog.mjs            catalog/manifest.yaml -> composeResources/files/kit/catalog.json (Gradle buildCatalog)
```

API for the UI (`KitEngine`): `folder()` (NotChosen / NeedsWrite / Unavailable / Ready with free bytes),
`rememberKitFolderPicker()` (read + write grant), `network()` (connected, wifi, **metered**: warn on mobile data),
`prepare(KitRequest(profile, languages, zones, exclude, include))` → `state` READY with every file (path, exact size,
version, licence or "not reviewed", SHA-256 or not, PRESENT / PENDING / NO_SPACE / UNRESOLVED), `start()`, `pause()`,
`cancel()`, `reset()`, `notificationPermissionNeeded()`; `state.keepScreenOn` is the hint for `FLAG_KEEP_SCREEN_ON`.
Progress: bytes done/total, rate (last 5 s), ETA.

| Step | How |
|---|---|
| Catalogue | `catalog/manifest.yaml` stays the single source of truth (the PC builder reads it); Gradle converts it to JSON at build time (`buildCatalog`, git-ignored output). Download fields are documented at the top of the YAML |
| Plan | Profile items in the chosen languages (`mul` and items without a language always), plus zones (`maps_zone`, maxzoom capped at the catalogue's 15; always cut when asked for, also with profile `none` = maps only), minus `exclude`, plus `include`. Critical items and the app's own APK first. OsmAnd `.obf` maps: reported as unsupported. Catalogue regions carry their measured size; custom zones ("Mi zona") an estimate (`KitSizes.estimateZoneBytes`) until the engine plans the extract. A run whose profile is not a catalogue pack (or with items ticked by hand) writes `profile: custom` |
| ZIM (Kiwix) | `download.kiwix.org/zim/<kiwix_dir>/` listing → newest `<name>_YYYY-MM.zim` (exact name: `wikipedia_es_all_nopic` never matches `…_medicine_…`); size + SHA-256 from Kiwix's `.meta4` (fallback `.sha256`, then HEAD). Redirects to mirrors are followed with the Range header |
| APK | `self` (the installed APK, no network) · `github` (latest stable release, asset regex, SHA-256 from the API `digest`) · `fdroid` (own repo `index-v2.json`: Briar) · `listing` (OsmAnd's HTML listing, no published hash). Kiwix = **standalone** universal APK. Files keep their name if the PC builder's `match` recognises it, else `<id>-<version>.apk` |
| GGUF | Hugging Face pinned in the catalogue (repo, file, commit, bytes, SHA-256): no lookup needed |
| Maps | Newest Protomaps daily build (`builds.json`) → `maps/<zone>_<date>.pmtiles`, cut on the phone (below). The basic world map (z0–6, 45 MB) is in every profile |
| Present | Same path and size (and the hash cache, when it has the file, agrees with the source SHA-256) → skipped. A model with another file of the same catalogue item → present. Newer ZIM/APK/zone → the old dated copy is deleted after the new one is complete |
| Free space | `statvfs` of the kit's volume (through a hidden probe file), 64 MB margin; in plan order, what does not fit is NO_SPACE and the rest still runs |
| Download | Straight into the SAF tree: `<file>.part`, opened `"rw"` and positioned at its length (resume after pause, error, app killed or a new `prepare`), `Range: bytes=N-` (a 200 answer restarts from 0), up to 7 tries with 1–30 s backoff, pauses (NO_NETWORK) when offline. SHA-256 computed while writing (a resume re-hashes the part first); mismatch → deleted, one retry from zero, then FAILED. Renamed to the final name only when complete. Write errors: ENOSPC → NO_SPACE, EFBIG → "needs exFAT", other storage errors pause the run |
| PMTiles extract | `PmtilesExtract.kt`, from the PMTiles v3 spec: header + root, bbox → tile id ranges (Hilbert quadtree walk), only the leaf directories that intersect (coalesced), entries trimmed to the bbox, offsets re-encoded (clustered, repeated tiles once), new root/leaf directories (root ≤ 16 KiB), header (bounds = bbox, like go-pmtiles). The plan is deterministic, so the tile data is streamed in output order with coalesced range requests (gaps ≤ 256 KB, ≤ 64 MB per request) and resumes at any byte. Refuses > 80 M tiles (phone memory) |
| Manifest | `KitManifest.build` is a line-by-line port of `builder/make-manifest.mjs` (same fields, order, numbers, warnings), over **every** file in the folder (also files copied from a PC). SHA-256 from this run, the shared `.offark-hashcache.json` (same format as the PC), the previous manifest (same path + size) or computed. APK package/version/signer from `PackageManager.getPackageArchiveInfo` on a temporary copy in the cache (SAF has no file path and Android 16 denies reopening `/proc/self/fd/N`), remembered by SHA-256 in `files/kit-apk-facts.json` so later manifests need no copy. `builder: "offark-app <version>"` |
| Background | `KitService` (`foregroundServiceType="dataSync"`) while RESOLVING/RUNNING: ongoing notification with progress, Pause, Cancel; partial wake lock + Wi-Fi lock; stops itself. Android 15+ gives dataSync 6 h a day: `onTimeout` pauses (TIME_LIMIT) |

Permissions added (all install-time except the last): `INTERNET`, `ACCESS_NETWORK_STATE` (metered/wifi check),
`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `WAKE_LOCK`; `POST_NOTIFICATIONS` (runtime on Android 13+,
for the progress notification; the UI asks before `start()`). **Only `org.offark.app.kit` uses the network**:
`KitNetworkIsolationTest` fails if network APIs appear anywhere else in the app's sources, and MapLibre keeps its
HTTP module replaced and OkHttp excluded. No analytics, no background connections, nothing at all when the user
does not prepare a kit.

Tests (`androidUnitTest/kotlin/org/offark/app/kit`, saved responses of the real sources in
`androidUnitTest/resources/kit`): planning; URL resolution from the saved listings; Hilbert ids, bbox ranges vs
brute force, directories, extract of a synthetic archive (exact tile set, leaves, repeated tiles, `pmtiles verify`
when `PMTILES=<go-pmtiles>` is set), resume at any byte; downloader against a local HTTP server (resume with
Range, dropped connections, a server ignoring Range, SHA-256 mismatch, pause/resume, free space); manifest equal to
`node builder/make-manifest.mjs` on the same fake kit (JSON, warnings, hash cache); network isolation.
Opt-in live run (real servers, ~40 MB):

```bash
OFFARK_KIT_NET=1 PMTILES=/path/to/pmtiles OFFARK_KIT_OUT=/tmp/kit ./gradlew :composeApp:testDebugUnitTest --tests '*KitLiveIntegrationTest*'
```

Measured 17 nov 2026: all 24 catalogue items resolve (14 s from this PC); the Madrid-centro zone (2.1 MB) is
identical tile by tile to go-pmtiles 1.31.2's extract; `pmtiles verify` passes. Emulator (API 36, folder in
shared storage through SAF, app in the background, notification-less foreground service): knots ZIM + own APK +
Briar + world z0–6 (45 MB, cut on the phone in ~40 s) + zone = 153 MB, paused and resumed, all SHA-256 checked,
manifest with Briar's signer identical to `apksigner`; a second `prepare` marks everything PRESENT. The Kiwix
mirror served this PC at ~170 KB/s (curl too); Protomaps ranges at ~4 MB/s.

It resolves every catalogue item, downloads `zimgit-knots_en` (paused at 5 MB and resumed by a new runner), cuts
a zone from the Protomaps planet and checks it **tile by tile against `pmtiles extract`** of the same bbox.

Debug harness (debug APK only: `src/androidDebug/kotlin` + `src/debug/AndroidManifest.xml`, because AGP ignores a manifest in `src/androidDebug`; it uses its own folder grant, so the app's chosen folder is never touched):

```bash
adb shell am start -n org.offark.app/org.offark.app.kit.KitDebugActivity --es a pick --es init primary:Download/OffArkKitTest   # choose a test folder
adb shell am start -n org.offark.app/org.offark.app.kit.KitDebugActivity --es a prepare --es profile none \
    --es langs en --es include knots_en,maps_zone --es zone madrid-centro:-3.72,40.40,-3.68,40.43:14
adb shell am start -n org.offark.app/org.offark.app.kit.KitDebugActivity --es a start     # pause | cancel | status | folder | release (use --activity-single-top after the first)
adb logcat -s OffArkKit
```


## Preparar Mi kit (F4b): screen

`ui/KitPrepScreen.kt` (+ `composeResources/values*/kitui.xml`), a pushed screen (`Screen.KitPrep`) over the engine
above. Entry points: Mi kit tab → card "Preparar Mi kit" (button "Actualizar o ampliar Mi kit" once a kit exists);
Home's pending "Mi kit" chip in "Tu preparación". (The map's missing-zone banner now opens the **direct map
download** below instead: a map for this phone needs no kit folder.) While a preparation
exists (resolving, ready, running, paused, finished) Home and Mi kit show one line "Preparando Mi kit · 45 %" /
"Mi kit en pausa · 4 %" that opens it.

Owner feedback of 18 nov 2026 (docs/BACKLOG.md K1–K6), tested on the test phone: the folder step could be
skipped from the map and then "it does not let me" with no reason; sizes said "para 32/128/512 GB" whatever the
real total; libraries and maps were one bundle; the packs were described with generic words ("nudos, primeros
auxilios") that the app already covers. The wizard now:

| Step | What the user sees |
|---|---|
| 1 Dónde | The OffArk folder (`KitEngine.folder()`): name, phone memory vs USB drive/card (tree id `primary:` or not), free space, "there is already a kit here". Not chosen / read-only grant (`NeedsWrite`, folders picked before F4b) / unplugged → explanation + "Elegir carpeta" (`rememberKitFolderPicker`, read + write). **Cannot be skipped** (Android): the bottom bar says "Primero elige dónde guardar tu kit: pendrive, tarjeta o memoria del móvil" and its big button is "Elegir carpeta"; any later step without a folder shows the same warning with the button. Card "¿Solo quieres el mapa de tu zona en este móvil?" → direct map download. USB/card + a planned file over 4 GB → FAT32 note |
| 2 Qué | Card "Ya viene en OffArk, sin kit" (number of guides from the bundled library, tools, basic world map) vs what the kit adds. **Bibliotecas y apps**: Esencial / Completo / **Ninguna** (the old "Total" pack was merged into Completo on 29 nov 2026: a saved request or kit manifest saying `total`, or `--perfil total`, reads as `completo`, `KitRequest.canonicalProfile`; the English Gutenberg technical books are an optional item in "Avanzado"); each card has a plain description, "Unos 3,1 GB · cabe en un pendrive de 8 GB" (`KitSizes.recommendedDriveGb`: smallest of 8/16/32/64/128/256/512 GB/1 TB ≥ total × 1.15), fits / "solo hay X libres" against the folder, and **"Qué incluye (N)"**: every item of the pack in the chosen languages, grouped Salud / Emergencias / Saber / Apps / IA local (`KitSizes.groupOf`), with title, one plain line (`item_text` in the catalogue, ES + EN) and size. Languages ES / EN. **Mapas**: switch "Llevar mapas" (independent of the pack: maps only, libraries only, or both). Running total with drive size. "Avanzado": item by item (libraries, apps, AI) with description, size and licence; then **"Contenido de terceros"** (`third_party`, licence option B) with its `license_note` and "only for your own use". **IA local (opcional)** (23 nov 2026), its own card after Ocio: Ninguna / Básica / Media / Avanzada (`KitRequest.aiItems`, catalogue `tier`) with size and "Recomendada para este móvil" (`KitWizard.recommendedAi`, total RAM); on this phone (memory or its SD card, `KitFolder.Ready.forThisPhone`) the tiers it cannot run are disabled with the reason and the default is the biggest it runs or none; on a USB drive every tier and "Las tres" |
| 3 Mapas | Only when "Llevar mapas" is on. World basic (checkbox); "Mi zona actual": a square of 25/50/100/200 km around the newest GPS fix (`Device.lastKnownFix` / `ToolsData.lastFix`), else the last map view, with an **estimated size per radius** (zone `mi-zona`, z15); catalogue regions (`map_regions`, z15) with their measured size; total of the maps with drive size |
| 4 Resumen | Folder (free space), libraries and apps (pack or "Ninguna", languages, files), map areas (or none), estimated size ("≈ … (tu zona es una estimación)" for custom zones), **recommended drive**, fits / does not fit the folder; warnings: no connection (blocks), **mobile data / metered** (strong, red border, can continue), battery not charging ("Enchufa el cargador"), notifications permission (Android 13+), FAT32 note, a direct map download running (blocks: one download at a time); the notice "OffArk solo usa internet aquí…". Button "Comprobar y preparar" = `prepare()` |
| Comprobando | "Buscando las últimas versiones…" with the files appearing as they resolve |
| Listo para descargar | Exact bytes to download, already in the kit, free space, what does not fit (NO_SPACE), every file with version and status. "Descargar ahora" (confirm dialog on mobile data) or "Terminar" when there is nothing to fetch (only rewrites the manifest); "Cambiar la selección" |
| Progreso | %, bar, bytes, rate and ETA (measured), current file, per-file bars; Pause / Resume / Cancel (confirm: finished files stay, parts are deleted); "Mantener la pantalla encendida" switch (`KeepScreenOn` while the engine says `keepScreenOn`); pause reasons explained: user, connection lost, **Android's 6 h/day `dataSync` limit (TIME_LIMIT)** with Resume, storage error |
| Kit listo | New / already there / could not be added, "catálogo escrito", manifest warnings, per-file results ("comprobado" = SHA-256, "firma verificada" = pinned APK signer, errors in plain words: needs exFAT, arrived damaged, signature not official). "Ver Mi kit"; "Reintentar lo que falló" (and per file) = `prepare()` again with the same request + auto-start: present files are skipped, failed/unresolved ones fetched again |

State: the engine is a process-wide singleton, so leaving the screen or the app and coming back re-attaches (the
foreground service keeps it running). `KitWizard` keeps the choices while the app runs and saves the last request
(`kit.request` in the key-value store) from "Comprobar y preparar" until the kit is finished or cancelled: if the
app was closed meanwhile, Mi kit offers "Dejaste una preparación a medias → Continuar" (resolve again + start; the
`.part` files resume). `App.kt` observes the engine: when a run finishes it refreshes `DriveState`, so Home shows
"Kit listo" and the Mi kit tab lists the new catalogue.

APK signers: the catalogue can pin `signer_sha256` (certificate SHA-256 as `apksigner verify --print-certs` prints
it). The engine checks the downloaded `.part` with `PackageManager` before renaming it; another signer, or an
unreadable APK, is deleted and the item fails ("signature …", not retried automatically). Pinned now: **OsmAnd**
(its site publishes no hash; `d192f4ff…5bed27`, CN=Victor Shcherb, from `net.osmand-5.5.0.apk` of
download.osmand.net) and **Briar** (`501ddf14…ca4e37`, same as its F-Droid index). The others (Kiwix, Organic Maps,
PocketPal from GitHub with a SHA-256 digest; the Hugging Face models with a pinned SHA-256) are checked by hash.

Browser preview: the same wizard, read-only ("solo Android" card, folder and start buttons disabled; the folder
step lets you through so every step can be looked at).

### Download my area to the phone (no kit folder)

`tool:mapa?v=descargar[&lat=…&lon=…]` (`maps/ui/MapDownloadUi.kt`), from the missing-zone banner ("Descargar con
internet", centred on that point), from Zonas ("Descargar mi zona con internet") and from the wizard's folder step.
The user picks **"Mi zona actual"** (25/50/100/200 km around the banner's point, else the newest GPS fix, else the last
map view; estimated size per radius) or a **catalogue region** (measured size); phone free space, "no cabe" with
"Liberar espacio"; the same offline / mobile-data warnings and internet notice. "Descargar" → `MapDownload.prepare`
(newest Protomaps build, exact size of the extract) → "Tamaño exacto" + "Descargar ahora" (confirm on mobile data)
→ progress with Pause / Resume / Cancel (same foreground service and notification as the kit) → "Mapa listo: … ya
está en tu mapa" + "Verla en el mapa" (opens the map framed on it). If a kit folder is ready, **"Guardar también una
copia en Mi kit"** copies the PMTiles to `OffArk/maps/`, drops older copies of that zone and rewrites the kit
manifest (keeping its profile; APK facts and the zone's SHA-256 reused, nothing re-downloaded).

Engine (`org.offark.app.kit.MapDownload`, the network stays inside `org.offark.app.kit`): a `KitRunner` over a
plain `FileKitStorage` in `files/kit-maps/` (resumable `.part`, 64 MB margin, NO_SPACE), then
`MapStore.installLocal` checks the PMTiles header, takes the SHA-256 computed while downloading and **moves** the
file into `files/maps/` (same volume, no second copy), so the zone is listed and drawn at once (`MapZones.reload`,
also indexed for search). "Mi zona" is zone id `mi-zona`: a new one replaces the previous one (the screen says so).
`KitEngine` and `MapDownload` never run at the same time (each screen explains why its button is off); `KitService`
follows whichever is active (pause/cancel actions, 6 h/day timeout).

Emulator check (17 nov 2026, API 36, folder `Download/KitUI/OffArk` in shared storage): Esencial, EN only, unticked
down to Knots + OffArk + Briar + Madrid (ciudad) = 116 MB; mobile data warning and confirm dialog (`adb shell svc wifi
disable`), notifications permission card, pause → leave the app → Home line "Mi kit en pausa" → resume, background
download with the notification, "Kit listo" with "firma verificada" on Briar, Home back to "Kit listo · 116 MB" and the
tab badge gone. Second run in *Noche roja* adding Water (EN): 3 files "Ya estaba", the app force-stopped half way through
Water → Mi kit offered "Dejaste una preparación a medias" → "Continuar" resumed the `.part` and finished (manifest
`profile: custom`). Not exercised on the emulator: the 6 h/day limit (TIME_LIMIT), a real FAT32 USB drive, OsmAnd's
signer (389 MB; covered by `KitDownloadTest.pinnedApkSignerIsChecked`), the map banner button.

## Map (F1, M1: offline maps, `tool:mapa`)

Design: `docs/ARQUITECTURA.md` ("Principio rector", "Mapas"). Opened from the **Mapa** tab of the bottom bar, Tools → Mapa,
or a `tool:mapa` link (`tool:mapa?v=zonas` = zone manager). Primary flow: **USB drive → phone inside the
app** (the PC builder only prepares the drive: `builder/make-maps.mjs`, see `builder/README.md`).

```
maps/Pmtiles.kt           PMTiles v3 header (check before copying, zoom/bounds) + map maths (scale bar)
maps/MapStyle.kt          final style: bundled template cloned per zone (+ overlays: my position, pins)
maps/MapZones.kt          installed zones, imports in progress (app scope), map prefs (camera, GPS on/off)
maps/MapPlatform.kt       expect: MapStore (copy/delete/list), MapCanvas (map view), .pmtiles picker
maps/ui/MapUi.kt          map screen (also the Mapa tab), zone manager, "missing zone" banner
androidMain/.../maps/     MapLibre Native + file copies;  wasmJsMain: "Android only" card
androidMain/assets/maps/  styles/{light,dark,night}.json, glyphs/, sprites/, world.pmtiles (all offline)
```

| Piece | What |
|---|---|
| Engine | **MapLibre Native Android 13.7.1, OpenGL ES build** (`org.maplibre.gl:android-sdk-opengl`, BSD-2). The default `android-sdk` 13.x requires Vulkan (`uses-feature vulkan required=true`), which many cheap/older phones lack. `maplibre-compose` was not used: it wraps the same native engine, and calling it directly keeps full control of the offline set-up and of the size |
| Tiles | Protomaps vector tiles in **PMTiles**, read **in place**: `pmtiles://file://<filesDir>/maps/<zone>.pmtiles` (MapLibre's local file source supports byte ranges since PMTiles support landed). No MBTiles fallback needed |
| Bundled world | `assets/maps/world.pmtiles`, z0–5, 5.2 MB, stored uncompressed in the APK and read in place (`pmtiles://asset://…`, the asset source also supports ranges). Built by `tools/maps/make-world-lite.py` (keeps earth, water, boundaries, places, major roads). The map is never empty, even with no drive. A world zone copied from the drive (z0–6) replaces it |
| No network | MapLibre's manifest asks for `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` (+ `uses-feature wifi`): `ACCESS_WIFI_STATE` and the wifi feature are removed with `tools:node="remove"`; `INTERNET` and `ACCESS_NETWORK_STATE` are declared for "Preparar Mi kit" only (check: `aapt dump permissions`). The map itself never connects: `MapLibre.setConnected(false)`, MapLibre's HTTP module replaced by one that fails at once, **OkHttp excluded** from the build. MapLibre has no telemetry. Style, glyphs and sprites are `asset://` |
| Style | `tools/maps/build-map-styles.mjs` (Protomaps basemaps 5.7.2, BSD-3) → light, dark and **night** (red on black, derived from dark by luminance, no colour icons). Template with one source; `MapStyle.build` clones the layers per zone (world first, then larger → smaller zones), swaps `name:es` for the app language. Landcover is drawn from the world map only (from a zone it would paint a rectangle) |
| Relief | Hill shading and contour lines from a per-zone relief file: see "Relief" below (F5) |
| Glyphs | Noto Sans Regular + Medium, ranges 0-255, 256-511, 8192-8447 only (528 KB raw, ~330 KB in the APK): Spanish, English and most Latin-script languages. **Every other range is an empty placeholder PBF** (506 files of ~40 bytes): MapLibre Native does not skip a glyph range it cannot load, it leaves the **whole tile** unrendered. That was why the bundled world showed no roads/places around Madrid at z5–z8 (those tiles also hold Moroccan names in Arabic/Tifinagh). The basemaps' "Noto Sans Devanagari Regular v1" stack is mapped to NotoSans-Regular. Other scripts are simply not drawn; a full glyph pack on the drive is pending (M4). Refresh with `node tools/maps/build-map-styles.mjs --placeholders-only` |
| Map screen | Pan/zoom/rotate, zoom buttons, compass button (shown when rotated; tap = north up), scale bar, "© OpenStreetMap contributors" always visible, long-press → card with decimal/DMS/UTM + copy, share, "save as return point" (the GPS tool's marked point, also drawn on the map) |
| My position | Reuses `Device.gps()` (GPS_PROVIDER, no Play Services). Off until the user taps the locate button (permission asked then); then on while the map **is on screen** (stops when the app goes to background or the screen closes; remembered between visits). Follow-me toggles off when the user pans; tap again to follow, tap while following to turn GPS off. Accuracy circle in metres |
| Zones | Card "Descargar mi zona con internet" (direct download, with its progress). List (size, zoom range, OSM data date, show/hide, View = frame it, Delete with confirm). **From the drive**: `pmtiles` items of `offark-manifest.json` ("Copy to phone" / "Update" when size or SHA-256 differ). From any file: system picker. Copy: free-space check (`getAllocatableBytes`, +50 MB), `allocateBytes`, PMTiles header checked in the first 127 bytes (wrong files fail at once), `.part` + rename, SHA-256 checked when the manifest has it, cancel, runs in an app scope (survives leaving the screen). Zone id = file name without the builder's date, so a newer copy replaces the old one. Mi kit tab: a `pmtiles` item's button is "Copy to phone" and opens the zone manager |
| Missing zone | Zoomed in past the world map (zoom > world maxzoom + 1.5) over a place no installed zone covers → non-blocking banner "No tienes esta zona con detalle" + "Añadir desde mi kit" (zone manager listing first the drive zones whose bbox covers that point, or how to prepare one) + "Descargar con internet": opens the direct download ("Download my area to the phone") with "Mi zona" around that point, straight into the phone's map storage, no kit folder (owner feedback 18 nov 2026; before, it opened the kit wizard on the Maps step and the folder was missing). The map itself still never connects |
| Battery | Rendering only on change (MapLibre default) and capped at 30 fps; GPS only while visible; no background work |
| Browser preview | "Android only" card |

APK (release, R8, unsigned): **2.87 MB → 15.94 MB**: MapLibre native libs ~7.1 MB compressed (arm64-v8a +
armeabi-v7a; `useLegacyPackaging = true` so they are compressed in the APK, which is what travels on the
drive), dex +0.19 MB, styles/glyphs/sprites ~0.5 MB, bundled world 5.2 MB. ABI filters: release = arm64-v8a +
armeabi-v7a; debug adds x86_64 (emulator); `-Poffark.x86=true` adds it to a release test build.

Emulator test (no real USB): build zones with `builder/make-maps.mjs <fake drive> --world --region madrid-ciudad`,
`adb push` the `maps/*.pmtiles` and `offark-manifest.json` to `/sdcard/Download/OffArk/`, pick that folder in
the Mi kit tab, then Map → Zones → "Copiar al móvil". `adb emu geo fix -3.7038 40.4168` for a position.

Pending (docs/BACKLOG.md F1): a glyph pack for other scripts (search: see "Place search"; relief: see "Relief"). Not verified: real OTG drives and slow USB 2.0
copies (cancel was not exercised on the emulator: copies of 45 MB finish in under a second).

### Relief: hill shading and contour lines (F5)

For the countryside: shaded hills and contour lines with their height in metres, offline, in the light,
dark and red-night styles. Each zone can carry a **relief file** next to its map: elevation tiles, nothing else.

```
maps/relief/Relief.kt         ReliefData (source, zoom and size per zone), Terrarium decoding, ContourLevels,
                              Contours (marching squares + Douglas-Peucker), ContourTiles (seamless contour tiles), ReliefColors
maps/relief/MapRelief.kt      contour lines / hill shading on-off (plain prefs, both on by default)
maps/ui/ReliefUi.kt           layers panel section "Relieve"
androidMain/.../relief/       ReliefContours: MapLibre CustomGeometrySource fed by ContourTiles (WebP decoded by Android)
tools/maps/measure-relief.mjs sizes of a relief extract for any box, reading only the archive's directories
```

| Piece | What |
|---|---|
| Data | Extract of **Mapterhorn**'s `planet.pmtiles` (https://mapterhorn.com; z0–12, 512 px lossless WebP, *terrarium*: elevation = R·256 + G + B/256 − 32768 m). Worldwide Copernicus GLO-30 (30 m); Spain IGN/CNIG MDT02/MDT05 (2–5 m) resampled to the tiles. Licences: docs/LICENCIAS_CATALOGO.md "Relieve" (all open, with attribution; CC BY 4.0 text in Settings → Licences). Chosen over the AWS/Mapzen terrain tiles (loose PNG files, no PMTiles: thousands of requests and a new code path) and over cutting Copernicus GeoTIFFs ourselves (GDAL, a PC-only step): Mapterhorn is already PMTiles, so the same range-request extract the map zones use cuts it on the phone, and `pmtiles extract` on the PC |
| File | `<zone>-relieve_<YYYY-MM-DD>.pmtiles` (date = day it was cut), zone id `<zone>-relieve`, `MapZone.kind = "relief"` (detected from the header: tile type PNG/WebP; maps are MVT). Copied from the drive, imported, shared phone to phone and deleted like any zone; listed in the zone manager with a mountain icon. `MapZones.zones` stays maps only; relief zones are `MapZones.relief` |
| Zoom | z12 up to 60 000 km² (≈19 m per pixel; a province, "Mi zona" up to ~120 km across), z11 up to 400 000 km², z10 above (a whole country); no relief for the world or a continent (> 2.5 M km²). Same rule in the app (`ReliefData.zoomFor`), the kit and `builder/make-maps.mjs --relief` |
| Getting it | **"Descargar mi zona"**: tick "También el relieve" (size shown, added to the free-space check). **Zone manager**: "Añadir relieve (unos X MB)" on every map zone without one (downloads only the relief, same screen and foreground service). **Preparar Mi kit** → Mapas: "Relieve de las zonas" (catalogue item `maps_relief`, in no pack; PC console `--add maps_relief`). **PC builder**: `make-maps.mjs --relief`. Kit engine: `KitSource.Mapterhorn` → `PmtilesExtractPlan` on the main URL, then the official mirror (catalogue `mirrors`); a relief already in the kit is kept whatever its date (elevation does not change) |
| Hill shading | MapLibre's `hillshade` layer over a `raster-dem` source (`encoding: terrarium`, `tileSize: 512`) reading the file in place (`pmtiles://file://…`). `MapStyle.build(…, relief)` puts it inside the most detailed zone: above its land and parks, under its water, roads and buildings (`reliefSlots`). Colours per style (`ReliefColors`): light = brown-grey shadows; dark = black shadows, dim highlights; **noche roja** = black shadows, dark-red highlights (a test checks every relief colour is red or black) |
| Contour lines | **Made on the phone**, not stored: a `CustomGeometrySource` (z9–15, overzoomed above) asks for each map tile; `ContourTiles.build` reads the elevation tile (and its neighbours for the edges) through the kit's `PmtilesReader`, decodes the WebP with `BitmapFactory` (LRU of 16 decoded tiles, ~1 MB each), samples a 256×256 grid (box average, or bilinear when zoomed past z12) whose points depend only on their world position, so **neighbouring tiles meet exactly**, runs marching squares (saddles by the cell mean), joins the segments into lines and drops points under ¼ cell (Douglas–Peucker, −75 % points). Interval: z9 100 m (thick 500), z10–11 50 m (200), z12 20 m (100), z13+ 10 m (50). Only above 0 m. Thick lines carry "1200 m" labels along the line (from z11, under the basemap's labels). The two layers go under the anchors MapStyle leaves (`offark-contour-anchor`, `offark-contour-label-anchor`) |
| Switches | Layers panel → **Relieve**: "Curvas de nivel" and "Sombras de los montes", on by default once a relief zone exists, switched with `visibility` (no style reload). Without relief: a short text and "Añadir relieve" (zone manager). "Relieve: Mapterhorn · Copernicus GLO-30 · IGN" shows under the OSM attribution while it is drawn |
| Cost | Measured on the PC (JVM) on a real z12 tile of the Sierra de Guadarrama (1 265–2 378 m): 231 lines, 10 k points, **18 ms** per tile at z12, 10–20 ms at z13–14 (`ReliefRealTest`, opt-in). A phone is ~3–6× slower and MapLibre makes 4 tiles at a time, so a new screen of contours takes a fraction of a second; no extra storage, no background work |

**Measured sizes** (`node tools/maps/measure-relief.mjs`, Mapterhorn v0.0.13, 19 nov 2026; in bold the zoom the app picks):

| Zone | Relief | Map (z15) |
|---|---|---|
| Madrid (ciudad), 264 km² | **3.1 MB** (z12) | 19.4 MB |
| "Mi zona" 25 km, La Mancha (flat) | **7.8 MB** (z12) | – |
| "Mi zona" 25 km, Sierra de Guadarrama | **10.9 MB** (z12) | – |
| "Mi zona" 25 km, Picos de Europa | **14.6 MB** (z12) | – |
| Comunidad de Madrid | **51.8 MB** (z12) | 121 MB |
| Provincia de Valencia | **60.9 MB** (z12) | 115 MB |
| Portugal | **87.5 MB** (z11) | 653 MB |
| España peninsular | **146.9 MB** (z10) | 3 364 MB |

Before downloading the app shows an estimate (`ReliefData.estimateBytes`: ~2 MB of low-zoom tiles + 2.9 / 0.6 / 0.18 KB per km²
at z12 / z11 / z10, within ×1.5 of the measured zones; mountains are denser), and the exact size once the extract is planned.

**Tests:** `ReliefTest` (common: terrarium, levels, cone → closed ring at the right distance, plane → one open line per level,
saddle, simplification, two neighbouring tiles share every line end, overzoom stays inside the tile, nothing without data /
below z9 / at sea level, tile maths, zoom and size against the measurements, zone kind and old indexes, style placement and
noche-roja colours), `KitReliefTest` (JVM: catalogue item optional and never for the world, relief-only request, extract
from a local "planet" and kept on the next run, manifest), `ReliefRealTest` (opt-in: `OFFARK_RELIEF_ARGB=<512×512 ARGB file>`).
**Needs the real phone:** MapLibre Native reading a `raster-dem` from `pmtiles://file://` with WebP tiles, the custom source's
speed on a low-end phone, and how the shading and the labels look in the three styles.

### My points and routes (M2: F3, F5b)

Personal places and tracks on the map: home, meeting points, water, supplies… They reveal where the family
lives and keeps things, so **everything is encrypted at rest** and wiped by "Borrar mis datos".

```
maps/mine/MyMapModel.kt   MyPoint (10 types, stock hay/agotado/no se sabe, created/confirmed), MyRoute/RouteMeta, RouteMath (length, bbox, Douglas-Peucker), Leg (distance + bearing), PointShare (text + geo: URI)
maps/mine/CoordParse.kt   typed coordinates: decimal, DMS, degrees + decimal minutes, hemisphere letters (N/S/E/W/O, before or after), UTM
maps/mine/Gpx.kt          GPX 1.0/1.1 reader/writer with a tiny XML tokenizer (namespaces, extensions, CDATA, entities, BOM; no dependency)
maps/mine/MyMapRepo.kt    storage on SecretDocs (= SecurePlanStore), compact route codec, TrackFilter, Mi plan points
maps/mine/MyMap.kt        app-wide Compose state (points, routes, layers, "navigate" target), writes under one lock in an app scope
maps/mine/TrackRecorder.kt recording state (pause = new GPX segment), saved encrypted every 5 points / 1 min; expect TrackPlatform
maps/mine/MyMapGeo.kt     GeoJSON for the map sources;  MapStyle.kt adds the sources/layers (clustered points, routes, recording, navigate line)
maps/ui/MyMapUi.kt        cards, layers panel, add-point menu, navigate banner, recording bar, point form, list (points/routes), GPX import/export
androidMain/.../mine/     TrackService (foreground service type "location"), GPX open/save pickers (SAF);  MapPlatform.android.kt: marker icons, taps
```

| Piece | What |
|---|---|
| Add a point | Long-press → "Guardar en mis puntos"; the pin button → "Donde estoy" (current fix, or GPS while the form is open), "En el centro del mapa", "Escribir coordenadas". Form: name, type (chips), stock for supply types, coordinates in any format (live DMS/UTM preview), "Usar mi posición", note, "Comprobado ahora" (last confirmed), created date |
| Types | 🏠 casa/refugio, 👪 punto de encuentro, 💧 agua, 🍲 comida, ⛽ combustible, 💊 medicinas/botiquín, 🔋 carga eléctrica, 📦 alijo/provisiones, ⚠️ peligro, 📍 otro. Marker = disc in the type colour + emoji (system emoji font, drawn into a bitmap on style load). **Noche roja**: the marker bitmap (and the emoji in lists and chips) goes through a red-luminance colour matrix, so nothing but red lights the screen. A supply site marked "agotado" fades (icon-opacity 0.45) |
| On the map | GeoJSON sources with **clustering** (radius 42 px up to z14; tap a cluster = zoom in), names only from z13 (`text-optional`). Tap a marker → card: name, type, stock, last check, note, coordinates, distance + bearing from me, "Ir hacia allí", share, edit, move (crosshair: pan the map under it, "Ponerlo aquí"), delete with confirm. Layers button → panel: my points / my routes / Mi plan points on/off, filter by type, "Mis puntos y rutas", "Importar GPX", "Grabar mi ruta", "Zonas" |
| Navigate | Straight dashed line from my position to the target + banner "→ name · 1.2 km · 245° SO" ("en línea recta: el camino real puede ser más largo"). No road routing (offline, and roads may be blocked). Turns the map's GPS on (still only while the map is visible) |
| List | `tool:mapa?v=mios`: points (filter by type, sorted by distance from the **last saved fix**, no GPS on this screen) and routes (length, points, imported/recorded, date, "Ruta de Mi plan"). Show on map, navigate, edit, export, delete. "Exportar todo (GPX)" |
| Mi plan | Meeting points (`mi_plan-puntos-encuentro`) and the family plan's meeting points/destinations (`mi_plan-plan-familiar`, `*_loc` fields) are drawn read-only when their location field holds coordinates (an address cannot be placed offline). A route can be marked "Ruta de Mi plan" (route to the relatives' home, alternative route): it is drawn in another colour and listed first |
| GPX import | System picker (works for Mi kit, Downloads, other apps), up to 30 MB. Tracks (and GPX 1.0 `rte`) → routes, segments kept; waypoints → my points (optional) with a type guessed from `<sym>`/`<type>` (ours round-trip as `offark:<type>`). A file cut short is rejected (no silent half route). The map frames what was imported |
| GPX export | One route, or everything (points as waypoints + all routes), through the system "save as" (SAF). The user is told the file is **not** encrypted |
| Record my route | Layers → "Grabar mi ruta". Foreground service of type `location` with an ongoing notification ("Grabando tu ruta · 2.3 km · 85 puntos", Pausar/Seguir), started from the map screen only. `GPS_PROVIDER` every **10 s / 10 m**; a fix is kept if accuracy ≤ 50 m and it moved ≥ max(10 m, accuracy/2); pause turns the GPS off and starts a new segment. No wake lock (location callbacks wake the CPU). Saved encrypted every 5 points or 1 min; if the system kills the app, the recording comes back paused ("pulsa Seguir"). Finish → name + "Ruta de Mi plan" → a route |
| Share | "Compartir" → as plain text (name, type, decimal, DMS, UTM, stock, last check, note, `geo:` URI) through the share sheet; **"Enviar a un contacto"** (encrypted LXMF message over the mesh with the point as a structured field: the recipient taps "Añadir a mis puntos"); **"Publicar en el tablón"** (public; strong warning for stashes/homes). See "Tablón" and Messages "Shared point" |
| Storage | `SecurePlanStore` (AES-256-GCM, Keystore key, id as AAD): `mymap.points`, `mymap.routes` (index), `mymap.route.<id>` (JSON header + one `lat,lon,ele,time` line per point, ~35 B/point), `mymap.rec`. `SecurePlanStore.delete(id)` added. The AES-GCM file format moved to `PlanCipher` (unit-tested with a software key) |
| Borrar mis datos | Stops a recording, deletes points, routes and the recording (text updated ES/EN) |
| Battery | GPS only while the map is visible or while recording (with the notification). The list and the form use the last saved fix; "Usar mi posición" runs the GPS only until a fix ≤ 25 m (max 60 s) |
| Browser preview | Map features are "Android only"; the data model compiles and is tested in common code |

**Permissions added:** `FOREGROUND_SERVICE_LOCATION` (install time) for the recording service. No
`ACCESS_BACKGROUND_LOCATION`: the service is started from the visible map, so the "while in use" location
permission is enough (Android 10+ treats a foreground service started from the foreground like the app in use).
`POST_NOTIFICATIONS` (already declared) is asked before the first recording on Android 13+; without it the
recording still works, only the notification is hidden. GPX files go through the system pickers: no storage permission.

Emulator: `adb emu geo fix <lon> <lat>` for a position; a GPX playback for recording tests is a loop of
`geo fix` every ~11 s (the filter drops fixes < 10 s apart).

### Useful places, "Lo más cercano", Mi plan ↔ map (M3: F2, M2a, M2b)

Hospitals, pharmacies, water, shelters… taken from the `pois` layer of the Protomaps basemap (v4 schema) that
is **already inside the installed zones**. Nothing is downloaded; where a zone has no such place, nothing shows.

```
maps/poi/Poi.kt           PoiGroup (7 layers: kinds, emoji, colour, type for "save"), NearCategory, PoiMvt (MVT reader for the pois layer), PoiSearch (ring search), TileMath
maps/poi/PoiState.kt      MapPoi (layers shown: plain pref `map.poi`; nearest search), expect PoiFiles
maps/ui/PoiUi.kt          layers section, place card, "Lo más cercano" panel, pick overlay
maps/ui/MapPick.kt        Mi plan field <-> map (pick mode, "Ver en el mapa")
tools/SecureLocation.kt   last GPS fix + last map camera (M2b), return point + compass manual place (M3), encrypted
androidMain/.../poi/      PoiFiles: reads the zone's PMTiles in place (kit's PmtilesReader, now with a leaf-directory cache)
```

| Piece | What |
|---|---|
| Layers | Layers panel → **Lugares útiles**: 🏥 Salud (hospital, clinic, doctors), 💊 Farmacias (pharmacy), 💧 Agua potable (drinking_water, water_point), 🛖 Refugios y albergues (shelter, alpine_hut, wilderness_hut, refugee_site, hostel), 🚒 Bomberos y policía (fire_station, police), ⛽ Gasolineras (fuel), 🛒 Alimentación (supermarket, convenience, marketplace). Off by default. `fountain` is left out: the basemap drops `drinking_water=yes`, so a decorative fountain cannot be told from a drinkable one |
| Style | `tools/maps/build-map-styles.mjs` (`POI_GROUPS`) appends one symbol layer `offark-poi-<group>` per group to light/dark/night: source-layer `pois`, `visibility: none`, min zoom 12–14, names from z16 (`text-optional`), `symbol-sort-key` (health first), on top of the basemap's own pois so ours win collisions. `MapStyle.build` clones them per zone like every layer; `MapCanvas` switches the per-zone copies with `setProperties(visibility)` (no style reload). `PoiStyleSyncTest` keeps the kinds equal to `PoiGroup` |
| Icons | Drawn at style load (not in the sprite): emoji on a **rounded square** in the group colour (my points are discs). Noche roja: same red-luminance matrix as my points |
| Tap | My points win, then places, then routes. Card: name (or the kind), kind, coordinates, distance + bearing from me, "Dato de OpenStreetMap: puede haber cambiado", **Ir hacia allí** (M2 navigate line), **Guardar en mis puntos** (point form with name, coordinates and type: health/pharmacy → medicinas, water → agua, shelter → casa/refugio, fuel → combustible, food → comida, fire/police → otro) |
| Lo más cercano | Layers panel → "Lo más cercano": nearest 3 hospitals, health centres, pharmacies, water points and shelters with distance and bearing, from my live fix, else the last saved fix (with its time), else the map centre (said so). Not MapLibre's `querySourceFeatures` (it only sees the tiles loaded for the view): the app reads the **PMTiles file itself**, ring by ring around the point at the zone's max zoom (≤ 15), and stops when no unread tile can be closer; 25 km cap, ≤ 2 100 decoded tiles per zone (the 25 km radius at z15), duplicates from overlapping zones merged. Madrid z14 zone: ~90 ms on a PC (JVM); Madrid ciudad z15: 53 ms, pharmacies and drinking water found within 200 m of Sol. Tap a row → the map goes there with the place's card |
| Data limit | Measured on the Protomaps build of 17 nov 2026 (Madrid): `hospital`, `police`, `clinic`, `fire_station`, `fuel`, `supermarket`, `marketplace` are in z13–z14 tiles; **`pharmacy`, `drinking_water`, `water_point`, `shelter`, `convenience`, `toilets` only in z15 tiles**. So since 17 nov 2026 every detailed zone is cut at **z15** (catalogue `maps_zone` and `map_regions`, builder default, "Mi zona actual" on the phone): about 2× the z14 size (España 2.0 → 3.95 GB, Comunidad de Madrid 58 → 121 MB; table in builder/README.md). A zone cut at z14 (older drives, `--maxzoom 14`) has none of them; "Lo más cercano" then says the map lacks detail (only when every zone covering the point is below z15) |
| Mi plan ↔ map (M2a) | Every `location` field of a Mi plan form has **Elegir en el mapa** (map in pick mode: crosshair in the centre, live coordinates, "Elegir este sitio"; the field gets `lat, lon` with 6 decimals) and, when the field holds coordinates, **Ver en el mapa** (map centred there with the coordinates card). The hint no longer says "GPS próximamente". The form screen is rebuilt on return, so the field picks its result up by (plan, field, item) (`MapPick`) |
| Encrypted location (M2b) | The last GPS fix (`tools.fix`) and the last map camera (`map.camera`) moved from plain preferences to `SecurePlanStore` (document `loc.last`, AES-GCM). Read synchronously from Compose state loaded at start-up (and before the map opens); writes coalesced (1.5 s). The plain keys are migrated once (encrypted copy written first, then the plain keys deleted). Home's mini-map waits for it, so the cached `files/maps/home-preview.png` is reused when nothing changed. "Borrar mis datos" wipes it. **M3 follow-up:** the GPS tool's return point (`tools.mark`, also set from the map and from a received position) and the compass's manual place (`tools.place`) moved into the same document the same way (one-time migration, plain keys deleted only after the encrypted write; set or cleared before loading wins) |
| Tests | `PoiTest` (MVT reader with hand-built tiles, ring search, early stop, dedupe, z15 detection, form link), `SecureLocationTest` (codec incl. return point and manual place, old formats, merge, MapPick), `SecureLocationMigrationTest` (JVM: plain keys → encrypted document, failed write keeps them, wipe), `PoiStyleSyncTest` (bundled styles ↔ `PoiGroup`; opt-in real zone: `OFFARK_POI_PMTILES=<file> [OFFARK_POI_AT=lat,lon]`) |


### Place search (F4: "búsqueda de direcciones offline")

Search field on the map (🔍 button, top right): type a name and pick a result; everything comes from data already
on the phone, nothing is sent anywhere and nothing is downloaded.

```
maps/search/SearchText.kt         folding (case + accents: "alcala" = "Alcalá", "espana" = "España"), words, stopwords
maps/search/SearchMvt.kt          MVT reader for names (places, pois, roads, water), street lines and house numbers
maps/search/SearchIndex.kt        on-disk index: writer (segments) and reader (random reads, nothing big in memory)
maps/search/SearchIndexBuilder.kt builds an index from a zone's tiles (ZoneScan)
maps/search/MapSearch.kt          MapSearchIndex (build/keep/drop indexes), SearchKinds ("farmacia" = pharmacy), MapSearch (query, ranking)
maps/search/SearchStore.kt        expect: index files + map tiles (Android: files/maps/search/<name>.idx, PMTiles read leaf by leaf)
maps/ui/SearchUi.kt               search panel, result rows, kind labels (values*/mapabuscar.xml)
```

| What is searchable | From |
|---|---|
| **My points** and Mi plan points (name and note) | in memory, decrypted from `SecurePlanStore`; never written to an index. Always ranked first |
| **Places**: countries, regions, cities, towns, villages, hamlets, districts, neighbourhoods | `places` layer of the bundled world map (≈3 000 names, with `name:es` / `name:en`, so "Londres" finds London) and of every installed zone |
| **Useful and other places by name**: "Hospital La Paz", "Mercadona", "Farmacia Alcalá", parks, stations, schools… | named features of the `pois` layer (bus/tram stops, metro entrances and `administrative` points are left out: they repeat street, station and place names thousands of times) |
| **By kind**: "farmacia", "hospital", "agua", "gasolinera", "centro de salud"… (ES + EN words, `SearchKinds`) | alone: the nearest of that kind (named or not, ranked by distance only), read from the tiles around like "Lo más cercano" (15 km, 8 results); with a name ("farmacia goya"): places of that kind with that name first |
| **Streets** and roads, paths, railways; **rivers**, streams, lakes | named features of `roads` and `water` (one entry per name per z14 cell, ≈2 km; results: one per town) |
| **House numbers**: "Calle Mayor 5", "C/ de Alcalá, 120" | only where the basemap has them: Protomaps v4 keeps OSM house numbers as `address` points in the `buildings` layer **without the street name** (83 500 in Madrid ciudad; few in villages). The app finds the street in the index, reads the z15 tiles along it and takes the point with that number nearest the street line (≤ 60 m). If there is none: "El número X no está en el mapa: se muestra la calle". Postcodes and full addresses are not in the basemap |
| **Coordinates** pasted or typed: decimal, DMS, degrees + minutes, UTM | `CoordParse` (same as the point form) → the coordinates card |

**Index.** One file per installed zone (`z-<zone id>.idx`) plus one for the bundled world map (`world.idx`), in
`files/maps/search/` (not encrypted: public map data only). Built in the background, one at a time, the first
time the zones are loaded after an install or an update (`MapZones.reload` → `MapSearchIndex.sync`); the search
panel shows "Preparando la búsqueda en <zona>… 42 %" and searches the indexes already built meanwhile. A
zone replaced by a newer copy (its install time or size changed) is re-indexed; a deleted zone's index is
deleted and its build cancelled; a build cut by the app being killed is restarted next time. Format
(`SearchIndex.kt`): segments of ≤ 120 000 records (the builder never holds more than one segment in memory,
whatever the zone size), each with its records (class, kind, population rank, lat/lon·1e6, name,
`name:es`/`name:en`), a sorted table of folded words with delta-coded postings, and a footer with the towns
(for "Calle Mayor · Alcalá de Henares"). Stopwords (de, la, el, the…) are not indexed. Only the tiles of the
zone's max zoom are read (they hold every name: checked on Madrid z15), leaf directory by leaf directory;
repeated tiles (sea) are skipped.

**Matching and ranking.** Case- and accent-insensitive; every typed word must be the start of a word of the name
(or of its Spanish/English name), so "hosp la paz", "gran v" and "alcala" work. The rarest word of 3+ letters
picks the candidates, the others are checked on the names. Score = text (whole name 100, name starts with the
query 85, first word 70, any word 60) + kind (country 40, region 25, city 18 + population rank, town, village…;
useful places +8; streets +4) − distance (10·log10(1 + km) from my position, else from the map centre) + 40 for
my points. The same name of the same class close by is one result (places 20 km, water 5 km, streets 2.5 km or
same town, other places 300 m). Tap a result: the map goes there (zoom by kind: country 5, city 12, town 14, street
16, place 17) with the existing card (distance and bearing, **Ir hacia allí**, **Guardar en mis puntos**; the kind
line says "Calle · Alcalá de Henares"); my points open their own card, coordinates the coordinates card.

**Measured** (PC, JVM, `SearchIndexRealTest`, Protomaps build 20261117, z15 extracts):

| Map | Map file | Tiles read | Records | Index | Index / map | Build |
|---|---|---|---|---|---|---|
| World (bundled, z0–5) | 5.2 MB | 578 | 3 043 | 238 KB | 4.6 % | 0.17 s |
| Madrid ciudad z15 | 19.4 MB | 342 | 47 299 | 2.1 MB | 10.9 % | 0.46 s |
| Comunidad de Madrid z15 | 121 MB | 21 677 | 199 358 | 8.4 MB | 6.9 % | 1.7 s |

On the emulator (x86_64, API 36) the indexes of the bundled world, "Mundo básico" z6 (45 MB), Madrid ciudad z14
(8 MB) and Madrid z15 (19 MB) were all ready ≈8 s after starting the app. Queries take 0.3–5 ms on these indexes ("la paz", "calle de alcala", "sol" with 1 200 candidates).
**Extrapolation for España z15 (3.95 GB):** Comunidad de Madrid holds ~14 % of the population and ~3 % of the
bytes; named features follow people more than bytes, so ≈1.5–3 M records → an index of **≈60–150 MB (2–4 % of
the zone)**. Build time: ~70 MB/s of map on the PC; a mid-range phone is ~3–6× slower (gzip is native in both) →
**≈3–6 min** for España, ~5–10 s for a province, done once per zone and in the background. Memory: one
segment (≤ 120 000 records). To be confirmed on a real phone (BACKLOG F4).

**Tests:** `SearchTest` (commonTest: folding, kind words, index from hand-built MVT tiles, accent/case/prefix
matching, stopwords, unnamed and skipped pois, street dedupe, many segments = one, towns, alternative names,
ranking), `SearchPmtilesTest` (JVM: index built from a synthetic PMTiles with leaf directories and a run of
repeated tiles, progress, street + house-number reading, coordinates and my points through `MapSearch.search`),
`SearchIndexRealTest` (opt-in: `OFFARK_SEARCH_PMTILES=<zone.pmtiles>` prints size, time and sample queries).
