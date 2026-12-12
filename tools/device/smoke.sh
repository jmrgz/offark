#!/usr/bin/env bash
# OffArk: prueba rápida en un móvil real por USB (adb). Git Bash en Windows, Linux o macOS.
#
#   tools/device/smoke.sh                 # espera un móvil, instala el APK debug y recorre las pantallas
#   tools/device/smoke.sh --dry-run       # solo muestra el plan, sin móvil
#   tools/device/smoke.sh ruta/a/otro.apk # instala ese APK
#   tools/device/smoke.sh --no-install    # usa la app que ya está instalada
#   tools/device/smoke.sh -s SERIAL     # elige el móvil si hay varios (o OFFARK_ADB_SERIAL=SERIAL)
#   tools/device/smoke.sh --out DIR       # carpeta de salida (por defecto ../pruebas/capturas/<fecha-hora> junto al repo, o OFFARK_SMOKE_OUT)
#
# Qué hace: espera el móvil, "adb install -r" (nunca desinstala ni borra datos: los del propietario
# viven ahí), abre la app, recorre las pantallas clave, saca una captura de cada una, guarda el
# logcat de la app, el búfer de cierres, la memoria (dumpsys meminfo) y un resumen (resumen.txt) con
# cierres/ANR sí o no. No concede permisos: si la app pide uno, se ve en la captura.
#
# Pantallas por enlace: el APK debug trae DebugRouteActivity (src/androidDebug), que abre los mismos
# enlaces que las guías (tool:…, guide:…). Las demás (Inicio, Buscar, Mapa, Packs, Herramientas,
# Ajustes = la rueda ⚙️ de la cabecera de Inicio, Licencias, Lectura fácil) se abren tocando su texto
# o su descripción (content-desc) en pantalla (uiautomator), solo textos de una lista fija (es, en,
# fr, pt). "Lectura fácil" se activa para la captura y se deja como estaba.
# Teclado: "Pregunta a OffArk" y Buscar lo abren solos y tapa las pestañas de abajo; antes de tocar
# una pestaña se cierra (tecla Atrás, solo si el teclado está abierto). Si no encuentra un texto,
# guarda lo que había en pantalla en ui_NN_falta.xml para ver por qué.
# Idioma: el de la app en ese momento (no hay forma de cambiarlo por intent sin tocar los ajustes
# del propietario); para el otro idioma, cámbialo en Ajustes y vuelve a lanzar el script.

set -u
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'   # Git Bash: no convertir /sdcard, /dev/tty…

PKG=org.offark.app
# Móvil preferido si hay varios: su número de serie va en el entorno, nunca en el repositorio.
DEFAULT_SERIAL="${OFFARK_ADB_SERIAL:-}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
APK="$REPO/app/composeApp/build/outputs/apk/debug/composeApp-debug.apk"
DRY=0; INSTALL=1; SERIAL=""; OUT=""; WAIT_S=600

usage() { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-0}"; }
while [ $# -gt 0 ]; do
    case "$1" in
        --dry-run|-n) DRY=1 ;;
        --no-install) INSTALL=0 ;;
        -s) SERIAL="${2:-}"; shift ;;
        --out) OUT="${2:-}"; shift ;;
        --wait) WAIT_S="${2:-600}"; shift ;;
        -h|--help) usage 0 ;;
        -*) echo "Opción desconocida: $1"; usage 2 ;;
        *) APK="$1" ;;
    esac
    shift
done

# adb: $ADB, el del PATH o el del SDK de Android en Windows.
if [ -z "${ADB:-}" ]; then
    if command -v adb >/dev/null 2>&1; then ADB=adb
    elif [ -x "/c/Users/${USERNAME:-$USER}/AppData/Local/Android/Sdk/platform-tools/adb.exe" ]; then ADB="/c/Users/${USERNAME:-$USER}/AppData/Local/Android/Sdk/platform-tools/adb.exe"
    elif [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/platform-tools/adb" ]; then ADB="$ANDROID_HOME/platform-tools/adb"
    else ADB=adb; fi
fi

STAMP="$(date +%Y-%m-%d_%H-%M-%S)"
if [ -z "$OUT" ]; then
    OUT="${OFFARK_SMOKE_OUT:-$REPO/../pruebas/capturas}/$STAMP"
fi

# ------------------------------------------------------------------ helpers

say() { echo "$*"; [ $DRY -eq 1 ] || echo "$*" >> "$OUT/registro.txt"; }
a() { "$ADB" ${SERIAL:+-s "$SERIAL"} "$@"; }
sh_() { a shell "$@" 2>/dev/null | tr -d '\r'; }
pause() { [ $DRY -eq 1 ] || sleep "$1"; }

declare -a RESULTS=()
note() { RESULTS+=("$1"); }

app_pid() { sh_ pidof "$PKG" | awk '{print $1}'; }

LAST_PID=""
check_alive() {   # $1 = paso. Detecta si el proceso murió o cambió (cierre) desde el último paso.
    local pid; pid="$(app_pid)"
    if [ -z "$pid" ]; then say "  !! la app no está en marcha tras: $1"; note "PROCESO PERDIDO tras: $1"; launch_app
    elif [ -n "$LAST_PID" ] && [ "$pid" != "$LAST_PID" ]; then say "  !! la app se reinició (pid $LAST_PID -> $pid) tras: $1"; note "REINICIO tras: $1"; fi
    LAST_PID="$(app_pid)"
}

launch_app() { sh_ am start -W -n "$PKG/.MainActivity" >/dev/null; pause 3; }

N=0
shot() {   # $1 = nombre legible
    N=$((N + 1)); local f; f="$(printf '%02d_%s.png' "$N" "$1")"
    if [ $DRY -eq 1 ]; then echo "     captura -> $f"; return; fi
    pause 1
    a exec-out screencap -p > "$OUT/$f" 2>/dev/null
    if [ -s "$OUT/$f" ]; then say "     captura $f"; else say "     (captura fallida $f)"; rm -f "$OUT/$f"; fi
}

UI=""
dump_ui() {   # vuelca la jerarquía de la pantalla en $UI (un nodo por línea)
    local i x err=""
    for i in 1 2 3; do
        x="$(a exec-out uiautomator dump /dev/tty 2>/dev/null | tr -d '\r')"
        case "$x" in *"<node"*) UI="$(printf '%s' "$x" | sed 's/<node /\n<node /g')"; return 0 ;; esac
        err="$x"
        # algunos móviles no dejan escribir en /dev/tty: archivo temporal propio, que se borra
        sh_ uiautomator dump /sdcard/offark-smoke-ui.xml >/dev/null
        x="$(sh_ cat /sdcard/offark-smoke-ui.xml)"; sh_ rm -f /sdcard/offark-smoke-ui.xml >/dev/null
        case "$x" in *"<node"*) UI="$(printf '%s' "$x" | sed 's/<node /\n<node /g')"; return 0 ;; esac
        sleep 1
    done
    # p. ej. "could not get idle state" (una animación que no para)
    [ -n "$err" ] && say "     uiautomator: $(printf '%s' "$err" | head -c 160)"
    UI=""; return 1
}

kb_shown() { sh_ dumpsys input_method | grep -qE 'mInputShown=true|mIsInputViewShown=true|isInputViewShown=true'; }

hide_kb() {   # cierra el teclado si está abierto (tapa las pestañas); sin teclado no pulsa Atrás
    [ $DRY -eq 1 ] && return 0
    kb_shown || return 0
    sh_ input keyevent 4 >/dev/null   # KEYCODE_BACK: con el teclado abierto solo lo cierra
    pause 1
    return 0
}

missing() {   # $1 = regex buscada: guarda la pantalla para ver por qué no estaba
    [ $DRY -eq 1 ] && return 0
    local f; f="$(printf 'ui_%02d_falta.xml' "$((N + 1))")"
    say "     (no está en pantalla: /$1/; pantalla guardada en $f)"
    [ -n "$UI" ] && printf '%s\n' "$UI" > "$OUT/$f"
    return 0
}

# Centro del nodo cuyo text o content-desc casa (regex extendida, completa) con $1.
# $2 = first (el primero) | last (el más bajo en pantalla: las pestañas de abajo).
find_node() {
    local re="$1" which="${2:-first}" xy
    xy="$(printf '%s\n' "$UI" | grep -E "(text|content-desc)=\"($re)\"" |
        sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' |
        awk '{ printf "%d %d\n", ($1+$3)/2, ($2+$4)/2 }')"
    [ -n "$xy" ] || return 1
    if [ "$which" = last ]; then printf '%s\n' "$xy" | sort -n -k2 | tail -n 1; else printf '%s\n' "$xy" | head -n 1; fi
}

tap_text() {   # $1 = regex del texto, $2 = first|last (last = pestaña de abajo). Devuelve 1 si no está.
    if [ $DRY -eq 1 ]; then echo "     tocar el texto /$1/"; return 0; fi
    [ "${2:-first}" = last ] && hide_kb
    dump_ui || { say "     (no se pudo leer la pantalla)"; return 1; }
    local xy; xy="$(find_node "$1" "${2:-first}")"
    [ -n "$xy" ] || { missing "$1"; return 1; }
    sh_ input tap $xy >/dev/null
    pause 2
}

scroll_to_text() {   # desliza hasta ver $1 (máx. $2 veces); $3 = down (por defecto) | up (volver arriba)
    if [ $DRY -eq 1 ]; then echo "     deslizar (${3:-down}) hasta ver /$1/"; return 0; fi
    local i size w h y0 y1
    size="$(sh_ wm size | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -n 1)"; w="${size% *}"; h="${size#* }"
    [ -n "$w" ] || { w=1080; h=2400; }
    # hacia arriba: el dedo baja desde 1/3 (no desde el borde, que abre la barra de notificaciones)
    if [ "${3:-down}" = up ]; then y0=$((h / 3)); y1=$((h * 3 / 4)); else y0=$((h * 3 / 4)); y1=$((h / 4)); fi
    for i in $(seq 1 "${2:-12}"); do
        dump_ui && [ -n "$(find_node "$1")" ] && return 0
        sh_ input swipe $((w / 2)) $y0 $((w / 2)) $y1 300 >/dev/null
        pause 1
    done
    dump_ui && [ -n "$(find_node "$1")" ] && return 0
    missing "$1"; return 1
}

HAS_ROUTE=0
route() {   # $1 = enlace tool:…/guide:…
    if [ $DRY -eq 1 ]; then echo "     am start -n $PKG/.DebugRouteActivity --es route '$1'"; return 0; fi
    if [ $HAS_ROUTE -eq 1 ]; then
        sh_ "am start -W -n $PKG/.DebugRouteActivity --es route '$1'" >/dev/null
    elif [ "${1#tool:mensajes}" != "$1" ]; then
        sh_ "am start -W -n $PKG/.MainActivity --es org.offark.app.ROUTE '$1'" >/dev/null   # también en release
    else
        return 1
    fi
    pause 3
}

T_HOME="Inicio|Home|Accueil|Início"
T_SETTINGS="Ajustes|Settings|Réglages"          # content-desc de la rueda ⚙️ de la cabecera de Inicio
T_SEARCH="Buscar en las gu.*|Search the guides.*|Chercher dans les guides.*|Buscar nos guias.*"
T_LICENCES="Textos completos de las licencias|Full licence texts|Textes complets des licences|Textos completos das licenças"
T_EASY="Lectura fácil|Easy read|Lecture facile|Leitura fácil"

go_home() { tap_text "$T_HOME" last || { launch_app; tap_text "$T_HOME" last; }; }
# La cabecera de Inicio (buscador y ⚙️) solo se ve arriba del todo: la app puede volver a Inicio desplazada.
home_top() { scroll_to_text "$1" 6 up; }

step() {   # $1 = nombre, resto = acciones; ejecuta, captura y comprueba el proceso
    local name="$1"; shift
    say "  - $name"
    if "$@"; then shot "$name"; note "ok        $name"
    else say "     (no se pudo abrir: $name)"; note "SALTADA   $name"; fi
    [ $DRY -eq 1 ] || check_alive "$name"
}

# ------------------------------------------------------------------ pasos de la prueba

s_home()      { go_home; }
s_search()    { go_home && home_top "$T_SEARCH" && tap_text "$T_SEARCH"; }
# escribe y cierra el teclado para que la captura muestre los resultados
s_search_q()  { [ $DRY -eq 1 ] && { echo "     escribir: agua"; return 0; }; sh_ input text agua >/dev/null; pause 2; hide_kb; }
s_ask()       { route "tool:preguntar"; }
s_map()       { tap_text "Mapa|Map|Carte" last && pause 4; }
s_kit()       { tap_text "Packs|Pacotes" last; }
s_share()     { route "tool:kit?v=compartir"; }
s_receive()   { tap_text "Recibir|Receive|Recevoir|Receber"; }
s_messages()  { route "tool:mensajes"; }
s_tools()     { tap_text "Herramientas|Tools|Outils|Ferramentas" last; }
s_translate() { route "tool:traducir" && pause 2; }
s_board()     { route "tool:pizarra"; }
s_stars()     { route "tool:estrellas"; }
s_guide()     { route "guide:primeros_auxilios-hemorragias"; }
EASY_FLIPPED=0
s_easy()      { tap_text "$T_EASY" && EASY_FLIPPED=1; }
s_easy_back() { [ $EASY_FLIPPED -eq 1 ] || return 0; tap_text "$T_EASY" && EASY_FLIPPED=0; }
s_settings()  { go_home && home_top "$T_SETTINGS" && tap_text "$T_SETTINGS"; }
s_licences()  { scroll_to_text "$T_LICENCES" 15; }
s_lic_text()  { tap_text "$T_LICENCES"; }
s_lic_close() { tap_text "Cerrar|Close|Fermer|Fechar" last || { sh_ input keyevent 4 >/dev/null; pause 1; }; }

# ------------------------------------------------------------------ main

if [ $DRY -eq 1 ]; then
    echo "== OffArk smoke (DRY-RUN: no se toca ningún móvil) =="
    echo "adb:     $ADB"
    echo "APK:     $APK $( [ -f "$APK" ] && echo "(existe, $(du -h "$APK" | cut -f1))" || echo "(NO existe: compílalo con ./gradlew :composeApp:assembleDebug)")"
    echo "Salida:  $OUT"
    echo "Plan:"
    echo "  1. esperar un móvil (máx. ${WAIT_S}s), preferir ${DEFAULT_SERIAL:-(OFFARK_ADB_SERIAL)} si hay varios"
    [ $INSTALL -eq 1 ] && echo "  2. $ADB install -r \"$APK\"   (nunca desinstala ni borra datos)" || echo "  2. (sin instalar: --no-install)"
    echo "  3. despertar la pantalla, anotar modelo/Android/versión de la app, abrir la app"
else
    mkdir -p "$OUT" || { echo "No puedo crear $OUT"; exit 1; }
    echo "== OffArk smoke $STAMP ==" | tee "$OUT/registro.txt"
    if [ $INSTALL -eq 1 ] && [ ! -f "$APK" ]; then say "No existe el APK: $APK (compílalo: cd app && ./gradlew :composeApp:assembleDebug)"; exit 1; fi

    # 1. el móvil
    if [ -z "$SERIAL" ]; then
        say "Esperando un móvil por USB (máx. ${WAIT_S}s; acepta 'Depuración USB' en el móvil)…"
        t=0
        while :; do
            devs="$("$ADB" devices 2>/dev/null | tr -d '\r' | awk 'NR>1 && $2=="device" {print $1}')"
            unauth="$("$ADB" devices 2>/dev/null | tr -d '\r' | awk 'NR>1 && $2=="unauthorized" {print $1}')"
            n=$(printf '%s\n' "$devs" | grep -c .)
            if [ "$n" -eq 1 ]; then SERIAL="$devs"; break; fi
            if [ "$n" -gt 1 ]; then
                if [ -n "$DEFAULT_SERIAL" ] && printf '%s\n' "$devs" | grep -qx "$DEFAULT_SERIAL"; then SERIAL="$DEFAULT_SERIAL"; break; fi
                say "Hay varios móviles; elige uno con -s:"; printf '%s\n' "$devs"; exit 1
            fi
            [ -n "$unauth" ] && [ $((t % 20)) -eq 0 ] && say "  el móvil $unauth pide permiso: acepta el aviso 'Permitir depuración USB'"
            [ "$t" -ge "$WAIT_S" ] && { say "No apareció ningún móvil en ${WAIT_S}s."; exit 1; }
            sleep 2; t=$((t + 2))
        done
    else
        a wait-for-device
    fi
    say "Móvil: $SERIAL — $(sh_ getprop ro.product.manufacturer) $(sh_ getprop ro.product.model), Android $(sh_ getprop ro.build.version.release) (API $(sh_ getprop ro.build.version.sdk)), $(sh_ getprop ro.product.cpu.abi)"

    # 2. instalar (solo reemplazar)
    if [ $INSTALL -eq 1 ]; then
        say "Instalando (install -r) $APK …"
        APK_ARG="$APK"   # adb.exe de Windows no entiende las rutas /c/... de Git Bash
        command -v cygpath >/dev/null 2>&1 && APK_ARG="$(cygpath -w "$APK")"
        r="$(a install -r "$APK_ARG" 2>&1 | tr -d '\r')"; echo "$r" >> "$OUT/registro.txt"
        if ! printf '%s' "$r" | grep -q Success; then
            say "!! La instalación falló. NO se desinstala nada (perderías tus datos)."
            printf '%s' "$r" | grep -q UPDATE_INCOMPATIBLE && say "   El APK está firmado con otra clave que la app instalada. Usa --no-install para probar la que ya tienes."
            printf '%s' "$r" | grep -q VERSION_DOWNGRADE && say "   El APK es más antiguo que el instalado. Usa --no-install o compila uno más nuevo."
            exit 1
        fi
        note "ok        instalación (install -r)"
    fi
    VER="$(sh_ dumpsys package "$PKG" | sed -n 's/.*versionName=\(.*\)/\1/p' | head -n 1)"
    [ -n "$VER" ] || { say "La app $PKG no está instalada."; exit 1; }
    say "App: $PKG $VER"
    # MIUI no lista en "dumpsys package" las actividades sin filtro: se pregunta directamente
    sh_ cmd package resolve-activity --brief -n "$PKG/.DebugRouteActivity" | grep -q DebugRouteActivity && HAS_ROUTE=1
    [ $HAS_ROUTE -eq 1 ] || { sh_ dumpsys package "$PKG" | grep -q DebugRouteActivity && HAS_ROUTE=1; }
    [ $HAS_ROUTE -eq 1 ] || say "  (APK sin DebugRouteActivity: es release o antiguo; las pantallas por enlace se saltan salvo Mensajes)"

    # 3. pantalla encendida y app abierta; los registros desde ahora
    sh_ input keyevent KEYCODE_WAKEUP >/dev/null
    sh_ dumpsys window | grep -q 'mDreamingLockscreen=true\|isStatusBarKeyguard=true\|mShowingLockscreen=true' &&
        say "  !! el móvil parece bloqueado: desbloquéalo (el script espera 15 s)" && sleep 15
    T0="$(sh_ date '+%m-%d %H:%M:%S.000')"
    launch_app
    LAST_PID="$(app_pid)"
    say "Proceso de la app: pid ${LAST_PID:-?}"
fi

echo "Pantallas:"
step "inicio"                  s_home
step "buscar"                  s_search
step "buscar-agua"             s_search_q
step "pregunta-a-offark"       s_ask
step "mapa"                    s_map
step "packs"                   s_kit
step "compartir"               s_share
step "recibir"                 s_receive
step "mensajes"                s_messages
step "herramientas"            s_tools
step "traducir"                s_translate
step "pizarra"                 s_board
step "estrellas"               s_stars
step "guia-primeros-auxilios"  s_guide
step "guia-lectura-facil"      s_easy
step "guia-lectura-facil-restaurada" s_easy_back
step "ajustes"                 s_settings
step "ajustes-licencias"       s_licences
step "licencias-texto-completo" s_lic_text
s_lic_close >/dev/null 2>&1 || true

if [ $DRY -eq 1 ]; then
    echo "Al final: logcat de la app (por PID) + búfer 'crash' + eventos am_crash/am_anr, dumpsys meminfo, resumen.txt"
    echo "(dry-run: nada ejecutado)"
    exit 0
fi

# ------------------------------------------------------------------ registros y resumen

go_home >/dev/null 2>&1   # deja la app en Inicio
PID="$(app_pid)"
sh_ dumpsys meminfo "$PKG" > "$OUT/memoria.txt"
# logcat dentro de "adb shell", con la hora entre comillas (lleva un espacio)
[ -n "$PID" ] && sh_ "logcat -d -T '$T0' --pid=$PID" > "$OUT/logcat-app.txt"
sh_ "logcat -d -T '$T0'" | grep -E "$PKG|AndroidRuntime|FATAL|ANR|OffArk" > "$OUT/logcat-filtrado.txt"
sh_ "logcat -d -b crash -T '$T0'" > "$OUT/logcat-cierres.txt"
sh_ "logcat -d -b events -T '$T0'" | grep -E "am_(crash|anr|proc_died|low_memory)" | grep "$PKG" > "$OUT/eventos.txt"

CRASH=no; ANR=no
grep -q "$PKG" "$OUT/logcat-cierres.txt" 2>/dev/null && CRASH=sí
grep -q "am_crash" "$OUT/eventos.txt" 2>/dev/null && CRASH=sí
grep -q "FATAL EXCEPTION" "$OUT/logcat-filtrado.txt" 2>/dev/null && grep -q "Process: $PKG" "$OUT/logcat-filtrado.txt" && CRASH=sí
grep -q "am_anr" "$OUT/eventos.txt" 2>/dev/null && ANR=sí
grep -q "ANR in $PKG" "$OUT/logcat-filtrado.txt" 2>/dev/null && ANR=sí
PSS="$(grep -m1 'TOTAL PSS:\|TOTAL:' "$OUT/memoria.txt" | tr -s ' ')"
NSHOTS="$(ls "$OUT"/*.png 2>/dev/null | wc -l | tr -d ' ')"

{
    echo "OffArk — prueba rápida en el móvil ($STAMP)"
    echo "Móvil:   $(sh_ getprop ro.product.manufacturer) $(sh_ getprop ro.product.model), Android $(sh_ getprop ro.build.version.release), $SERIAL"
    echo "App:     $PKG $VER"
    echo "Cierres (crash): $CRASH"
    echo "ANR (no responde): $ANR"
    echo "Memoria: ${PSS:-ver memoria.txt}"
    echo "Capturas: $NSHOTS en $OUT"
    echo
    echo "Pasos:"
    for r in "${RESULTS[@]}"; do echo "  $r"; done
    echo
    echo "Archivos: registro.txt, logcat-app.txt, logcat-filtrado.txt, logcat-cierres.txt, eventos.txt, memoria.txt"
} > "$OUT/resumen.txt"
cat "$OUT/resumen.txt"
[ "$CRASH" = no ] && [ "$ANR" = no ]
