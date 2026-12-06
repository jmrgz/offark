# Motor de traducción (F22): `liboffark_translate.so`

La herramienta **Traducir** (`tool:traducir`, `org.offark.app.translate`) usa
[bergamot-translator](https://github.com/browsermt/bergamot-translator) (el motor de Firefox Translations,
basado en Marian) compilado para Android **arm64-v8a**, Android 9+ (API 28). Diseño y decisiones:
[docs/DISENO_TRADUCCION.md](../../docs/DISENO_TRADUCCION.md).

| Fichero | Qué es | Licencia |
|---|---|---|
| `offark_translate.cpp/.h` | Puente JNI propio (`BergamotNative.load/translate/free`) | Apache-2.0 (OffArk) |
| `offark_translate_cli.cpp` | Programa de prueba para el PC (misma librería, sin JNI) | Apache-2.0 (OffArk) |
| `CMakeLists.txt` | Une bergamot-translator (sin tocar) y el puente | Apache-2.0 (OffArk) |
| `build.sh` | Descarga el commit fijado de bergamot-translator, compila y copia la `.so` a la app | Apache-2.0 (OffArk) |
| `app/composeApp/src/androidMain/jniLibs/arm64-v8a/liboffark_translate.so` | Resultado (binario, en el repo) | MPL-2.0 + componentes, ver [NOTICE](../../NOTICE) |

## Licencias (MPL-2.0)

bergamot-translator es **MPL-2.0** (copyleft por fichero). Se usa **sin modificar**, como componente aparte:
`build.sh` clona el commit `9271618ebbdc5d21ac4dc4df9e72beb7ce644774` (v0.4.5+, 12 may 2024) con sus
submódulos y no cambia ni un fichero. El código fuente de esa versión exacta está en GitHub (enlace en
NOTICE y en Ajustes → Licencias de la app); el texto de la MPL-2.0 va en la app
(`composeResources/files/licenses/MPL-2.0.txt`). Lo que se enlaza dentro de la `.so` y su licencia está en
[NOTICE](../../NOTICE); no hay nada GPL. Los ficheros `nonbreaking_prefixes` de ssplit-cpp (LGPL) **no** se
incluyen (solo se leerían en tiempo de ejecución si se configurasen; OffArk no lo hace).

Los modelos (Mozilla, MPL-2.0) no van en la app: los descarga Mi kit sin modificar (ítems `mt_*` de
`catalog/manifest.yaml`, generados con `tools/mt/mt-models.mjs`).

## Compilar

Requisitos: Android SDK con **NDK 27.3.13750724** y **CMake 3.31.6** (`sdkmanager "ndk;27.3.13750724" "cmake;3.31.6"`,
~2,4 GB), git y bash (Git Bash en Windows).

```sh
native/bergamot-android/build.sh            # trabaja en ../bergamot-build (fuera del repo)
JOBS=2 native/bergamot-android/build.sh     # más despacio, para no cargar el PC
```

Compila con 4 procesos como mucho (~40 min en un portátil). Deja la `.so` ya *strip* en
`app/composeApp/src/androidMain/jniLibs/arm64-v8a/` y el programa de prueba en `../bergamot-build/offark-translate-cli`.
Gradle no compila nada nativo: la app usa la `.so` del repo. Al cambiar de versión de bergamot, actualizar el
commit en `build.sh`, NOTICE y este fichero.

Notas de la compilación (sin parches al código ajeno):

- `ANDROID_PLATFORM=android-28`: pathie-cpp (rutas de ficheros de Marian) usa `iconv` y `glob`, que Android
  tiene desde la API 28. En Android 8 (API 26-27) la librería no carga y la herramienta lo dice.
- pcre2 se compila como *ExternalProject* con un `cmake` sin generador: en Windows cogería Visual Studio.
  `build.sh` exporta `CMAKE_GENERATOR=Ninja` para que use el mismo NDK.
- En ARM, Marian usa **ruy** (Apache-2.0) para las multiplicaciones int8 y sgemm, y `sse2neon`/`simd_utils`;
  en x86 usaría intgemm (no se compila aquí).

## Comprobar en el PC sin móvil ni emulador (qemu)

El programa de prueba es la misma librería compilada para Android arm64, pero estática. Corre en Linux x86
con **qemu-user** (WSL sirve; no hace falta root: `apt download qemu-user-static && dpkg -x qemu-user-static_*.deb q`):

```sh
cat > es-en.yml <<EOF   # rutas a los modelos de Mi kit (OffArk/translate/es-en/...)
models: [es-en/model.esen.intgemm.alphas.bin]
vocabs: [es-en/vocab.esen.spm, es-en/vocab.esen.spm]
shortlist: [es-en/lex.50.50.esen.s2t.bin, false]
beam-size: 1
gemm-precision: int8shiftAlphaAll
quiet: true
EOF
echo "Necesito agua potable." | q/usr/bin/qemu-aarch64-static ./offark-translate-cli es-en.yml
```

Con dos configuraciones (`es-en.yml en-fr.yml`) prueba el pivote por inglés. Bajo qemu va ~10-30 veces más
lento que en un móvil: los tiempos solo sirven para comparar.
