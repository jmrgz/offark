#!/bin/sh
# OffArk: preparar Mi kit (pendrive) desde el PC (Linux). Ejecútalo y responde a las preguntas:
#   ./preparar-kit.sh                 (o con opciones: ./preparar-kit.sh /media/usb --actualizar; ver --ayuda)
HERE="$(cd "$(dirname "$0")" && pwd)"
exec "$HERE/runtime/bin/java" -Xmx2g -Doffark.console.utf8=true "-Doffark.home=$HERE" -jar "$HERE/lib/offark-kit-pc.jar" "$@"
