#!/bin/sh
# OffArk: preparar Mi kit desde el PC, desde el repositorio (para desarrollo; Linux, macOS, Git Bash).
# Lo normal para cualquier persona es el zip con Java incluido (builder/README.md).
# Necesita JDK 17+, el SDK de Android y Node: compila el programa con Gradle (rápido si no cambió nada).
HERE="$(cd "$(dirname "$0")" && pwd)"
JAR="$HERE/../app/composeApp/build/kitpc/offark-kit-pc.jar"
( cd "$HERE/../app" && ./gradlew -q :composeApp:kitPcJar ) || [ -f "$JAR" ] || { echo "No se pudo compilar el programa. Mira builder/README.md." >&2; exit 1; }
exec java -Xmx2g -Doffark.console.utf8=true "-Doffark.home=$HERE" -jar "$JAR" "$@"
