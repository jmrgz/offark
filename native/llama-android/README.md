# Motor de IA local (F19): llama.cpp para «OffArk + IA»

La **Respuesta con IA** de «Pregunta a OffArk» (`org.offark.app.llm`) usa [llama.cpp](https://github.com/ggml-org/llama.cpp)
compilado para Android **arm64-v8a**, Android 9+ (API 28). Diseño, umbrales de RAM y pruebas:
[docs/ia/DISENO_IA.md](../../docs/ia/DISENO_IA.md).

Solo va en la variante **«OffArk + IA»** (tipos de compilación `ia` / `iaRelease`): el APK normal no lleva
nada de esto. Gradle no compila nada nativo: la app usa las `.so` del repo.

| Fichero | Qué es | Licencia |
|---|---|---|
| `offark_llm.h/.cpp` | Capa propia sobre la API C de llama.cpp: cargar (mmap), plantilla de chat del modelo, generar con *streaming*, cancelar, liberar | Apache-2.0 (OffArk) |
| `offark_llm_jni.cpp` | Puente JNI (`org.offark.app.llm.LlamaNative`) | Apache-2.0 (OffArk) |
| `offark_llm_cli.cpp` | Programa de prueba para el PC (misma capa, sin JNI) | Apache-2.0 (OffArk) |
| `CMakeLists.txt` | Une llama.cpp (sin tocar) y la capa propia; solo la librería, sin herramientas, servidor ni red | Apache-2.0 (OffArk) |
| `build.sh` | Descarga el tag fijado de llama.cpp, compila y copia las `.so` a la app | Apache-2.0 (OffArk) |
| `app/composeApp/src/androidIa/jniLibs/arm64-v8a/*.so` | Resultado (binarios, en el repo) | MIT (llama.cpp/ggml) + Apache-2.0 (puente) |

## Licencia

llama.cpp y ggml son **MIT** ("Copyright (c) 2023-2026 The ggml authors"). Se usan **sin modificar**: `build.sh`
clona el tag **`b12470`** (commit `dde9de82cbb9b1050ae75c95ab9a9f955340647f`, 17 nov 2026) y no cambia ni un
fichero. Solo se compilan `src/` (llama) y `ggml/`; nada de `vendor/` (httplib, json, miniaudio, stb), `common/`,
`tools/` ni descargas en tiempo de compilación (KleidiAI desactivado, sin curl ni OpenSSL). El aviso está en
[NOTICE](../../NOTICE) y el texto MIT en la app (Ajustes → Licencias, `files/licenses/MIT.txt`).

## Qué se compila

| Librería | En disco | Comprimida (≈ en el APK) |
|---|---|---|
| `libllama.so` | 4,5 MB | 1,7 MB |
| `libggml-base.so` + `libggml.so` | 1,2 MB | 0,5 MB |
| `libggml-cpu-android_*.so` (7 variantes: armv8.0, 8.2 dotprod, 8.2 fp16, 8.6 i8mm, 9.0 sve2, 9.2 sme ×2) | 6,8 MB | 2,8 MB |
| `liboffark_llm.so` (puente) | 0,05 MB | 0,02 MB |
| **Total** | **12,6 MB** | **~5 MB** |

Las variantes de CPU son las de llama.cpp para Android (`GGML_CPU_ALL_VARIANTS` + `GGML_BACKEND_DL`): ggml carga
con `dlopen` la mejor para el procesador del móvil desde la carpeta de librerías de la app
(`LlamaNative.init(nativeLibraryDir)`). Así funciona en móviles viejos (Cortex-A53, armv8.0) y va rápido en los
que tienen *dotprod*/*i8mm*. Páginas de 16 KB (Android 15+): enlazado con `-z max-page-size=16384`.

## Compilar

Requisitos: los mismos que Bergamot: Android SDK con **NDK 27.3.13750724** y **CMake 3.31.6**, git y bash (Git Bash).

```sh
native/llama-android/build.sh                  # trabaja en ../llama-build (fuera del repo), 2 procesos
JOBS=2 CLI=1 native/llama-android/build.sh     # además el programa de prueba para qemu
```

~15–20 min con 2 procesos. Al final comprueba que ninguna carpeta del PC (repo, SDK, usuario) quedó dentro de las
`.so` (además, `LlmPackagingTest` lo vuelve a mirar en cada `testDebugUnitTest`). Al cambiar de versión de
llama.cpp: tag y commit en `build.sh`, NOTICE y este fichero; la API C cambia a menudo (por ejemplo en b12470
`llama_decode` está obsoleta y se usa `llama_process` + `llama_batch_ext`).

## Comprobar en el PC sin móvil (qemu)

Como Bergamot: `offark-llm-cli` es la misma capa compilada para Android arm64 pero estática, y corre en WSL con
qemu-user:

```sh
qemu-aarch64-static ./offark-llm-cli qwen2.5-0.5b-instruct-q4_k_m.gguf sistema.txt usuario.txt 120 2
```

Prueba hecha (19 nov 2026, Qwen2.5 0.5B Q4_K_M, prompt real de la app con 3 trozos de las guías de agua): carga en
11 s, plantilla ChatML del modelo, 102 piezas de texto en *streaming* y parada por fin de respuesta. Bajo qemu
va 10–30 veces más lento que un móvil: el tiempo no vale como medida. La calidad del 0.5B es pobre (copió un
extracto en vez de contestar): ver DISENO_IA.md.
