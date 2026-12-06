#!/bin/sh
# OffArk: preparar Mi kit (pendrive) desde el Mac. Doble clic y responde a las preguntas.
# La primera vez macOS puede bloquearlo (no está firmado por Apple): clic derecho -> Abrir -> Abrir.
HERE="$(cd "$(dirname "$0")" && pwd)"
# Lo descargado de internet lleva la marca de cuarentena: se quita solo a esta carpeta, para que arranque Java.
xattr -dr com.apple.quarantine "$HERE" 2>/dev/null
"$HERE/runtime/bin/java" -Xmx2g -Doffark.console.utf8=true "-Doffark.home=$HERE" -jar "$HERE/lib/offark-kit-pc.jar" "$@"
CODE=$?
if [ $# -eq 0 ]; then printf '\nPulsa Enter para cerrar. '; read _; fi
exit $CODE
