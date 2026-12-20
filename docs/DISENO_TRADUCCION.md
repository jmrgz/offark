# Traducción offline (F22): evaluación y plan

Estado (18 nov 2026): **implementado en la rama `feat/traductor`, pendiente de probar en un móvil real.**
Herramientas → **Traducir** (`tool:traducir`), motor Bergamot dentro del APK (solo arm64-v8a, Android 9+), modelos de
Mozilla en Mi kit. Lo hecho, los números medidos y qué falta comprobar están en "Estado de la implementación" al final;
lo de arriba es la evaluación del 17 nov 2026, que sigue valiendo.

## Requisitos

- Funciona **sin internet** (Principio rector, `docs/ARQUITECTURA.md`). Los modelos van en **Mi kit**; la app solo los lee.
- Texto de entrada y salida, al menos **ES ↔ EN**; después FR, PT, AR, UK.
- Sin código GPL ajeno. Dependencias MIT/Apache/BSD; MPL-2.0 solo si es inevitable y en ficheros aparte sin modificar.
- Sin permisos nuevos. La red solo en `org.offark.app.kit` (los modelos se descargan con "Preparar Mi kit").
- APK contenido (hoy ~16,6 MB release; mapas aceptados hasta ~12 MB de motor).

## Opciones evaluadas

| Opción | Motor | Licencia motor | Modelos | Licencia modelos | Tamaño por dirección | Trabajo en Android |
|---|---|---|---|---|---|---|
| **A. Bergamot** (Firefox Translations) | bergamot-translator (C++, Marian) | MPL-2.0 | `mozilla/firefox-translations-models` | MPL-2.0 | **14–17 MB** `.gz` (tiny), 24–25 MB (base-memory) | Compilar con NDK para arm64-v8a + JNI pequeño |
| B. ONNX Runtime + OPUS-MT | ONNX Runtime Android (`com.microsoft.onnxruntime:onnxruntime-android`) | MIT | Helsinki-NLP/opus-mt (export ONNX int8, p. ej. `Xenova/opus-mt-es-en`) | CC BY 4.0 | **~107 MB** (encoder 50 + decoder fusionado 57, int8) | AAR listo; hay que escribir tokenizador SentencePiece + búsqueda (greedy/beam) en Kotlin |
| C. Argos Translate | CTranslate2 (C++) + Python | MIT | paquetes Argos (OPUS-MT) | variable por paquete (mayoría CC BY 4.0) | ~60–100 MB | Sin build Android oficial; Python no es viable en la app |
| D. Firefox Translations en WASM | bergamot WASM | MPL-2.0 | los de A | MPL-2.0 | como A | Requiere WebView/motor WASM: descartado (WebView está vetado por `KitNetworkIsolationTest` y añade superficie) |
| E. ML Kit Translation (Google) | propietario | — | descarga desde Google Play services | — | ~30 MB | Descartado: propietario, depende de Play services y descarga los modelos por su cuenta |

Medido el 17 nov 2026 (tamaños LFS del repositorio de Mozilla y API de Hugging Face; calidad COMET publicada por Mozilla en
`metadata.json`, conjunto FLORES):

| Par | Arquitectura | Descarga (.gz, ida + vuelta) | Calidad COMET (→EN / EN→) |
|---|---|---|---|
| ES ↔ EN | tiny | ~30 MB (15 + 14) | 0,85 / 0,84 |
| FR ↔ EN | tiny | ~33 MB | 0,88 / 0,86 |
| PT ↔ EN | tiny | ~31 MB | 0,89 / 0,89 |
| AR ↔ EN | base-memory (no hay tiny) | ~49 MB | 0,86 / 0,86 |
| UK ↔ EN | tiny | ~28 MB | 0,84 / 0,86 |

Pares sin inglés (p. ej. ES → AR) se hacen **pivotando por EN** (dos pasos), como Firefox: solo hacen falta modelos X↔EN.

### Impacto en el APK (estimado, sin verificar)

- **A (Bergamot):** una `.so` arm64-v8a de Marian/bergamot. Estimación **3–6 MB** comprimida en el APK (solo arm64; en otras ABI
  la herramienta dice "no disponible en este móvil"). Hay que medirlo al compilar.
- **B (ONNX Runtime):** el AAR completo pesa 27,9 MB (todas las ABI). Solo arm64 y con R8 ~**8–10 MB** en el APK; con un build
  reducido de ORT (operadores mínimos) ~3–4 MB, pero eso ya es trabajo nativo.

## Decisión

**Motor recomendado: A, Bergamot**, por tamaño de modelo (7× menos que OPUS-MT ONNX), calidad comprobada por Mozilla, pares
mantenidos (incluye uk y ar) y un formato que ya usan Firefox de escritorio y de Android.

**No se ha incluido en esta rama** porque exige compilar C++ (Marian + intgemm/ruy + SentencePiece) con el NDK y verificarlo en
móviles reales (no se usan emuladores en esta tarea), y no cabe en el alcance sin arriesgar el APK y la batería. Se entrega en su
lugar: Pictogramas, Frases mejoradas y los **marcadores del catálogo** (`catalog/manifest.yaml`, `type: mt`, `planned: true`).

### Licencias (A)

- `bergamot-translator` y sus dependencias Marian: **MPL-2.0** (copyleft *a nivel de fichero*). Compatible con una app Apache-2.0
  si: (1) se usan los ficheros **sin modificar** o, si se modifican, esos ficheros se publican bajo MPL-2.0; (2) el código MPL vive
  **aparte** (una `.so` propia + su código fuente o enlace a él); (3) se avisa en NOTICE y en las licencias de la app. No contagia
  al resto del código.
- Dependencias del motor a revisar antes de integrar: intgemm (MIT), ruy (Apache-2.0), SentencePiece (Apache-2.0), protobuf-lite
  (BSD-3), pathie-cpp (BSD-2), ssplit (Apache-2.0). Ninguna GPL.
- Modelos: **MPL-2.0**, se distribuyen como ficheros separados en Mi kit, sin modificar.

## Plan de implementación (17 nov 2026; hecho, con los cambios anotados al final)

1. **Motor** (`androidMain/.../translate/`): compilar `bergamot-translator` con CMake/NDK r27 para `arm64-v8a`
   (`-DUSE_WASM_COMPATIBLE_SOURCE=off -DCOMPILE_CUDA=off`, backend ARM con ruy). JNI mínimo:
   `load(modelDir) / translate(text): String / close()`. Una sola traducción a la vez, en un hilo de fondo.
2. **Modelos en Mi kit**: carpeta `OffArk/translate/<par>/` con `model.*.intgemm.alphas.bin`, `lex.*.s2t.bin`, `vocab.*.spm`
   y `metadata.json`. El motor de Mi kit los descarga **sin cambios de red fuera de `org.offark.app.kit`**:
   - nueva fuente `source: firefox` en `KitPlan.sourceOf` + resolutor en `KitSourceParsers` (lista de ficheros de
     `firefox-translations-models` o de Remote Settings de Mozilla, con `sha256`), o fijar URL + bytes + sha256 como `hf`;
   - descomprimir `.gz` al escribir (como el recorte de PMTiles, en streaming);
   - quitar `planned: true` y meter `mt_es_en` en el perfil *esencial* (30 MB), el resto en *completo*;
   - `type: mt` en `catalog/offark-manifest.schema.json`, `builder/make-manifest.mjs` y su port `KitManifest.kt` (misma salida
     byte a byte; los tests de igualdad lo comprueban).
3. **Copiar al móvil**: como los mapas, el par ES↔EN se copia del kit al almacenamiento de la app (`files/translate/`) para que
   funcione sin el pendrive puesto (30 MB).
4. **Herramienta "Traducir"** (`tool:traducir`): caja de texto, idiomas de/para (reusar "Mi idioma / Su idioma" de Frases),
   botón Traducir, resultado grande con "Leer en voz alta" (TTS existente) y "Girar para la otra persona". Aviso fijo:
   "Traducción automática: puede tener errores; para salud usa las Frases revisadas". Sin modelo → enlace a Mi kit.
5. **Batería**: los modelos tiny están hechos para CPU y frases cortas; tiempo por frase y RAM **sin medir en ARM** (hacerlo en
   el paso 6 y anotarlo aquí). Cargar el modelo solo al abrir la herramienta y liberarlo al salir; traducir solo cuando el
   usuario pulsa "Traducir" (no mientras escribe). Nunca en segundo plano.
6. **Pruebas**: unit tests del resolutor y del plan; prueba instrumentada en un móvil arm64 real con frases de
   `data/frases-emergencia.json` (comparar con las revisadas ES/EN).

## Estado de la implementación (18 nov 2026)

### Qué hay

| Pieza | Dónde | Notas |
|---|---|---|
| Motor nativo | `native/bergamot-android/` → `app/composeApp/src/androidMain/jniLibs/arm64-v8a/liboffark_translate.so` | bergamot-translator `9271618` **sin modificar** + puente JNI propio (Apache-2.0). NDK 27.3, `android-28`, `c++_static`, Release, *strip*. Gradle no compila nada nativo |
| Kotlin | `org.offark.app.translate` | `MtModels` (descubre direcciones en `translate/<de>-<a>/`, ruta directa o por inglés, config de Bergamot), `MtKit` (pares del manifiesto), `Translator` expect/actual (Android: JNI en un solo hilo; wasm: no disponible) |
| Herramienta | `tools/ui/TranslateTool.kt` | Solo pares instalados; cambiar idiomas; copiar; leer en voz alta (TTS offline si hay voz); "Enseñar a la otra persona" (pantalla completa, girar); aviso fijo "puede equivocarse, para salud usa Frases"; "Instalar en el móvil" desde Mi kit; "Quitar del móvil". Enlace desde Frases y vuelta |
| Catálogo | `catalog/manifest.yaml` (`mt_es_en` en *esencial*; `mt_fr_en`, `mt_pt_en`, `mt_uk_en`, `mt_ar_en` en *completo*) | `source: mozilla` + `files:` (URL de Mozilla, bytes, SHA-256) generados por `tools/mt/mt-models.mjs` |
| Mi kit | `KitPlanner` (una tarea por fichero, `KitSource.Pinned`), `KitRunner`, `KitManifest` + `builder/make-manifest.mjs` (`type: mt` para `translate/…`), esquema | Mismo motor en el móvil y en el PC (`preparar-kit`) |

### Cambios respecto al plan

- **Origen de los modelos:** el repositorio `mozilla/firefox-translations-models` ya no se mantiene y sus ficheros LFS
  dan 404. Se usa la lista que usa el propio Firefox (Remote Settings, colección `translations-models`) y su CDN
  (`firefox-settings-attachments.cdn.mozilla.net`), que publica tamaño y SHA-256 de cada fichero. Los ficheros vienen
  **sin comprimir**, así que no hace falta descomprimir `.gz` al descargar.
- **Tamaños reales** (sin comprimir, ida + vuelta): ES↔EN **43 MB**, FR↔EN 53 MB, PT↔EN 45 MB (tiny 1.0);
  UK↔EN 57 MB (uk→en tiny 1.1, en→uk base 2.2: no hay tiny publicado para todos); AR↔EN 73 MB (base 2.2).
  Se eligen siempre los publicados para todos (`filter_expression` vacío).
- **Android 9+** (API 28): pathie-cpp (rutas de Marian) usa `iconv` y `glob`, que Bionic tiene desde la API 28. En
  Android 8 la librería no carga y la herramienta dice que este móvil no puede usar el traductor (como en móviles de
  32 bits o x86). La app sigue con `minSdk 26`.
- **Copiar al móvil:** con el mecanismo de copias de Mi kit (`UsbDrive.copyToPhone`, SHA-256), a `files/drive/translate/…`.
  También funciona "Copiar al móvil" fichero a fichero desde la pestaña Mi kit; tocar un fichero `mt` abre Traducir.
- **Pivote por inglés** con `BlockingService.pivotMultiple` de Bergamot (dos modelos cargados a la vez).

### Tamaño en el APK: sin sabor aparte

La `.so` mide **8,4 MB** sin comprimir y **3,5 MB comprimida** (medido en el APK: 3 544 988 bytes; el APK guarda las librerías comprimidas,
`useLegacyPackaging`). Solo hay arm64-v8a. Está dentro de la estimación (3–6 MB) y del presupuesto de motor (~12 MB),
así que va en el APK normal. **No** se hace un sabor como `ia` (F19): un APK distinto complica compartir la app de
móvil a móvil y el traductor es útil para todos; los modelos (lo grande) ya están fuera, en Mi kit. Si algún día pesa
más, la vía sería un sabor `traductor` igual que el de IA.

### Comprobado en el PC (sin móvil ni emulador)

El mismo código compilado para Android arm64 (programa estático `offark-translate-cli`, ver
`native/bergamot-android/README.md`) ejecutado con **qemu-aarch64** en WSL, con los modelos descargados de Mozilla y
comprobados por SHA-256. Funcionan ES→EN, EN→ES, AR→EN (modelo *base* 2.2) y el pivote ES→FR. Tiempos bajo qemu
(mucho más lento que un móvil): carga 2–4 s por dirección tiny, 0,5–1,5 s por frase.

| ES → EN | EN → ES |
|---|---|
| Necesito agua potable y comida para tres personas. → *I need drinking water and food for three people.* | We need to leave before the storm arrives. → *Tenemos que irme antes de que llegue la tormenta.* |
| Mi hijo tiene fiebre alta desde ayer por la noche. → *My son has had a high fever since last night.* | Is there a doctor or a nurse here? → *Hay un médico o una enfermera aquí?* |
| ¿Dónde está el refugio más cercano? → *Where's the nearest shelter?* | Do not drink the water from the river, it is contaminated. → *No beba el agua del río, está contaminada.* |
| El puente está roto, no podemos cruzar el río. → *The bridge is broken, we can't cross the river.* | My grandmother takes medicine for her heart every morning. → *Mi abuela toma medicina para su corazón todas las mañanas.* |
| Tenemos que hervir el agua durante un minuto antes de beberla. → *We have to boil the water for a minute before drinking it.* | The road to the village is blocked by fallen trees. → *El camino al pueblo está bloqueado por árboles caídos.* |

Errores vistos: "Tenemos que irme" (concordancia) y la falta de "¿" inicial. Por eso el aviso fijo y el enlace a Frases.

### Probado en el móvil (20 dic 2026, Xiaomi arm64)

Modelos leídos de la tarjeta SD (Mi kit). ES→EN: buena traducción, al momento; ES→FR por inglés: 0,4 s con el aviso «pasando por inglés», la primera vez copia el par al móvil (< 3 s). «Enseñar a la otra persona» en grande y girable. RAM de la app traduciendo: ~210 MB (PSS). «Leer en voz alta» solo sale si el móvil tiene voz de ese idioma (en inglés sí, en francés no en este móvil). Cambios: el tiempo ya no sale como «0.0 s» en una repetición y usa coma decimal en es/fr/pt. Sigue pendiente: móvil barato, Android 8 / 32 bits.

### Falta (en un móvil real, arm64, Android 9+)

1. Mi kit con el perfil *esencial* (o "Avanzado" → Traductor sin internet) descarga los 6 ficheros de ES↔EN.
2. Traducir → "Instalar en el móvil (41 MB)" → traducir las frases de arriba; anotar aquí **tiempo por frase, tiempo
   de carga y RAM** (`adb shell dumpsys meminfo org.offark.app`) en un móvil barato y en uno medio.
3. Cambiar idiomas, copiar, leer en voz alta, "Enseñar a la otra persona" y girar; quitar el par y ver el aviso
   "Añádelo en Mi kit"; salir de la herramienta y comprobar que la memoria baja.
4. Con FR↔EN instalado: ES→FR (pivote, aviso "pasando por inglés").
5. En un móvil Android 8 o de 32 bits: mensaje de "no disponible", sin cierre.

## Qué hay ya en el repo

- `catalog/manifest.yaml`: `mt_es_en`, `mt_fr_en`, `mt_pt_en`, `mt_uk_en`, `mt_ar_en` con sus ficheros fijados (ya sin
  `planned`); comprobados por `KitPlanAndSourcesTest.translationModelsArePinnedMozillaFiles`.
- Herramientas para hablar sin idioma común que **sí** funcionan hoy: Frases (54 frases × 12 idiomas, voz offline, buscador,
  Mis frases) y Pictogramas (99 pictogramas OpenMoji con palabra en 12 idiomas, frases cortas, pantalla completa).
