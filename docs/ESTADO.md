# Estado de OffArk — para retomar

Última actualización: 21 dic 2026, 04:00 (ver 0.1.7 abajo). Antes: 20 dic 2026, 18:00. Rama `feat/0.1.6` (sale de `feat/0.1.5`, que sale de `main` = 0.1.4).
879 pruebas automáticas, 0 fallos. **Una sola subida a Play con todo** (decisión del dueño, 20 dic): 0.1.4 + 0.1.5 + 0.1.6.

## ▶ Retomar aquí (21 dic, madrugada): 0.1.7 en marcha en `feat/0.1.7`

Rama `feat/0.1.7` (sale de `feat/0.1.6`), 922 pruebas, 0 fallos (tras las revisiones R17–R20). Todavía con versionCode 8 / 0.1.6 en el código:
subir a 9 / 0.1.7 al preparar la subida (las novedades de Play ya están en `changelogs/9.txt`, 4 idiomas).

| Qué | Estado |
|---|---|
| Radar Bluetooth (sensores CO₂ y presencia), detector de metales (solo modo vector, sensibilidad automática), rayo, sensación térmica, panel solar, sin GPS, arrastrar puntos | ✅ probado en el móvil (20–21 dic) |
| Centinela: «Puerta abierta» y «Luz en la oscuridad» | ✅ medidores en el móvil; **falta armarlo de verdad** con el guardia |
| Regla (calibrable con tarjeta), reloj del móvil según el GPS | ✅ probado en el móvil |
| «¿Cuándo dar la vuelta?» (Sol y luna) | ✅ código y prueba; **falta verlo de día** |
| DTMF más robusto (tono ±1,2 %, desvío 12 dB, eco) | ✅ pruebas; **falta repetir en el móvil** (con altavoz, no cascos) |
| La guía vuelve a donde se dejó al volver del mapa (M2a) | ✅ código |
| Ficha de Play y web: 40 herramientas, ≤ 4000 caracteres | ✅ en la rama; se publica con la subida |
| Revisión de código R17 (lo nuevo de 0.1.7) y R18 (seguridad de 0.1.5/0.1.6: caídas, Si no vuelvo, turnos, recordatorios, mensajes) | ✅ 921 pruebas; **falta en el móvil**: permitir «Alarmas y recordatorios», caídas tras reiniciar, Si no vuelvo en reposo |
| Revisión R19: centinela (enlace, alarmas que no se pierden, Detener con desbloqueo) y Tableros (cookie de admin) | ✅ hecho lo que no cambia el protocolo; ACK de alarmas y hora del evento **pendientes**, a probar con dos móviles |
| Revisión R20: mensajes y mesh (censura con acuse inventado, sesión lenta que bloqueaba la mesh, SOS falso con nombre de contacto) | ✅ lo grave; pendientes de política de la mula en BACKLOG R20 |
| APRS (oculto): más robusto, sigue oculto hasta probar con un walkie | ✅ pruebas |
| F50 radiación con la cámara | 📄 investigado, recomendación de no hacerlo sin fuente calibrada: decide el dueño |
| Biblioteca del campo, próxima edición (F55) | 🟡 38 candidatos en `docs/campo/F55_CANDIDATOS.md`, 8 decisiones del dueño |

**Para la subida de la 0.1.7**: permiso nuevo `SCHEDULE_EXACT_ALARM` (acceso especial que concede el usuario; Play no pide declaración, solo `USE_EXACT_ALARM` la pide y no lo usamos). Política de privacidad actualizada en `site/` (publicar con la subida). versionCode 9 / 0.1.7.

Al publicarse la 0.1.6: merge a `main`, 0.1.6 a `RELEASES` en `tools/build-site.py` y NEXT desde
`docs/NOVEDADES_0.1.7.md`, publicar la web.

## ▶ Retomar aquí (20 dic, tarde): 0.1.6 probada en el móvil y lista para subir

**22 dic, madrugada: 0.1.7 (versionCode 9) enviada a revisión en Google Play**, 100 %, publicación gestionada desactivada (sale sola si la aprueban). Van con ella: descripción con 40 herramientas y captura 7 («40 herramientas») en los 4 idiomas; declaración IA de recursos: «Don't label assets». AAB en `..\entrega-0.1.7\offark-0.1.7.aab`. 0.1.6 publicada el 21 dic: `main` = 0.1.6, web con 0.1.6 en versiones y 0.1.7 en preparación (publicada). Cuando salga la 0.1.7: merge de `feat/0.1.7` a `main`, pasar 0.1.7 a `RELEASES` en `tools/build-site.py` y republicar la web.

**20 dic, 18:30: 0.1.6 (versionCode 8) enviada a revisión en Google Play**, 100 %, publicación gestionada desactivada (sale sola si la aprueban). Servicios en primer plano: `health` declarado («Other») con vídeo oculto https://youtu.be/FREnPZ46ylI; cámara y micrófono con descripción nueva acorde a la política. Cuando se publique: merge de `feat/0.1.6` a `main`, pasar 0.1.6 a `RELEASES` en `tools/build-site.py` (vaciar `NEXT`) y republicar la web.

- **Tarde del 20 dic, pruebas en el móvil con el dueño** (AAB rehecho a las 17:51 con todo): caídas ✅ (arreglado: la
  vibración no paraba con «Estoy bien»), turnos, sismógrafo, recordatorio con la app cerrada, seguir ruta ✅; punto por QR:
  mostrar ✅, leer con foto falló → **lector con la cámara en directo** en Mensajes ✅; Pizarra por QR ida y vuelta ✅;
  informar de un error ✅ («1 aviso» en singular); títulos en inglés ✅ (arreglado: se veía `don\'t`; prueba
  `ComposeStringsTest`); iconos nuevos sin repetir. **Nuevo: «Cómo llegar» a pie (F81)** con bici y coche estimados,
  salida desde la última posición o elegida en el mapa, marca de destino, «Recalcular» en la notificación; probado
  hasta 22 km (< 15 s). **Fotos de más de 512 KB por QR** se ofrecen reducidas (640/1024/1600 px, sin metadatos).
  Archivos grandes por QR: futuro (F82). Falta en la calle: «Ir» andando y «Recalcular» de verdad. El diálogo de
  notificaciones de Tableros no se pudo ver (permiso ya concedido en este móvil).
- **AAB firmado**: `..\entrega-0.1.6\offark-0.1.6.aab` (+ `.apk`), versionCode 8, 0.1.6, misma firma que la 0.1.4
  (SHA-256 2119b7e8…). En Play solo está la 0.1.3 (5): los códigos 6 y 7 no se subieron, no pasa nada.
- **Lo que hace el dueño en Play Console**: subir el AAB; novedades = `fastlane/metadata/android/*/changelogs/8.txt`;
  descripción = `full_description.txt` (34 herramientas en 0.1.6; 40 en la rama `feat/0.1.7`, ≤ 4000 caracteres); **declaraciones de servicios en primer plano**: además de las que
  ya había, `connectedDevice` también lo usan los Tableros y hay un tipo nuevo **`health`** (Detector de caídas; permisos
  nuevos `FOREGROUND_SERVICE_HEALTH` y `HIGH_SAMPLING_RATE_SENSORS`, este de instalación, sin diálogo); cámara/micrófono del
  centinela (ahora también vídeo en directo) y la sección de seguridad de los datos. Política de privacidad publicada el 20 dic.
- **Noche del 19 al 20 dic (modo automático)**, todo en `feat/0.1.6`, probado solo con pruebas automáticas (el móvil no
  estaba): Tableros pide permiso de notificaciones · «Informar de un error» en cada guía (M9) · **Aviso si no vuelvo** (F47)
  · **Turnos de guardia** (F49) · plantillas de Tableros (habilidades, personas buscadas, turnos, almacén) · Pizarra por QR
  · punto del mapa por QR (enlace `geo:`, lo lee el lector de Mensajes) · **seguir una ruta** con aviso al salirse y perfil
  de altura (F3) · **Detector de caídas** (F48) · **Sismógrafo** (F53) · SSTV recibe Martin/Scottie/PD (F77) ·
  **recordatorios con la app cerrada** (temporizadores, tomas, caducidades de la despensa) · F6g v2 ya estaba completa.
  Web y ficha actualizadas y publicadas (gh-pages `1ead4ff`).
- **Pendiente con dos móviles** (después de publicar): vídeo en directo del centinela, «si no vuelvo» y
  caídas con SOS real, baliza, sonido, vigilabebés.
- **Prueba intermitente** `MuleAndSimulatorTest.chainABCWithReceiptBack`: explicada y arreglada (20 dic). El filtro de
  inventario GCS (P = 10) tiene ~0,1 % de falsos positivos **por diseño**, con sal nueva en cada sesión, y lo oculto pasa
  en el siguiente encuentro; la prueba suponía cero. Ahora permite hasta 3 encuentros por entrega. No es un fallo de la app.
- **Barómetro**: previsión Zambretti de las próximas horas (F69), necesita la altitud del sitio (se guarda al calibrar).
- **Ramas**: `main` sigue en 0.1.4; fusionar `feat/0.1.6` en `main` cuando el dueño suba la versión.

## ▶ Retomar aquí (18 dic, tarde): 0.1.3 publicada; empieza la 0.1.4

- **Noche del 19 dic (modo automático, el dueño fuera)**:
  - **Web de funciones publicada** en GitHub Pages (rama `gh-pages`, con OK del dueño): `index.html` (inglés) + `es/fr/pt.html`,
    funciones y capturas de la ficha de Play, **todos los packs** del catálogo por categoría y novedades por versión (0.1.4 como
    «en preparación»). Se genera con `python tools/build-site.py`; para publicar, copiar `site/` a la rama `gh-pages`.
    El hook de commit admite ahora imágenes en `site/img/` (y `img/` en gh-pages), decisión del dueño.
  - **Política de privacidad al día y publicada** (4 idiomas, 19 dic): centinela (micrófono, cámara, foto y escucha en directo
    cifradas solo al móvil emparejado), documentos, mensajes y fotos por sonido, Morse con la cámara, biblioteca por wifi,
    inicio al encender. **Falta la declaración de Play Console** (la hace el dueño).
  - **F71 cartel wifi, F72 baliza Bluetooth, F73 archivos por QR, F74 modo discreto por ultrasonido, F75 APRS, F76 tonos DTMF,
    F78 RTTY/PSK31**: hechos en código (ver BACKLOG). F77 aplazado. F74–F78 solo recibir donde hace falta licencia.
    Nuevo permiso `ACCESS_WIFI_STATE` (de instalación, sin diálogo) por F71. Al publicar la 0.1.4: la web lista lo de la 0.1.4
    (quitar de `NEXT` en `tools/build-site.py` lo que ya salga en la ficha).
  - **Mañana del 19 dic, pruebas en el móvil** (móvil de pruebas, release, sonidos desde los altavoces del PC):
    DTMF ✅ (arreglado: una bajada del sonido repetía la tecla), mensaje normal ✅, **modo discreto (ultrasonido) ✅**,
    PSK31 ✅ salvo la primera letra y RTTY ✅ entero (arreglado: se perdía el principio; ahora relee los últimos 4 s).
    **APRS no descodificó** ni con auricular ni a 10 cm (el canal emborrona el tono de 1200 Hz ~0,7 ms y lo distorsiona):
    **oculto** por decisión del dueño (`APRS_ENABLED = false`), fuera de la web y la política. Archivos por QR ✅
    (cámara a la pantalla del PC, 18 códigos, SHA-256 comprobado). Cartel wifi ✅ tras dos arreglos (`e4d6b94`): Android
    quita a los 10 s un grupo wifi directo sin clientes (la app lo recrea, ~1 s de hueco) y, con el permiso ya concedido,
    el botón mandaba el texto vacío. Se ve desde el PC (para `netsh wlan` Windows pide la ubicación: se miró a mano).
    Faltan las de dos móviles.
  - **F68 plantas y setas peligrosas** (tarde del 19 dic): packs Europa y Norteamérica montados (ver BACKLOG). Generador `tools/plantas/build.py`;
    `python -I tools/plantas/build.py eu|na` (fotos en ../plantas-cache, salida en ../plantas-build). Publicados en la release `plantas-2026-12` y en el catálogo (llegan con la 0.1.4). Noche: también Latinoamérica y Oceanía (`build.py la|oc`), probadas en el móvil con la 0.1.4 (búsqueda, ficha, enlace «se confunde con», teléfonos de la región). 0.1.4 lista para Play: `..\entrega-0.1.4\offark-0.1.4.aab` (versionCode 6, misma firma que la 0.1.3). **Pestaña Packs reorganizada** (pedido del dueño, 19 dic noche): cada sección dice si se lee desde los packs o se copia al móvil; cada pack lleva su línea de estado («Se lee desde tus packs», «Se copia al móvil la primera vez que lo usas», «✓ En el móvil») y «Quitar del móvil» a la vista (copias en `drive/` o zona del mapa); botones que dicen lo que hacen («Añadir al mapa», «Usar en Traducir», «Usar en Preguntar»); traductores y plantas agrupados en una tarjeta que se abre; «En el móvil: X» en el resumen. Probado en el móvil.
  - **Ficha de Play preparada para la 0.1.4** (sin publicar): descripción en 4 idiomas con **29 herramientas** (no 27:
    contando como la 0.1.3, que tenía 28 entradas y decía 26, la 0.1.4 suma Mensajes por sonido, Documentos y Archivos por
    QR), centinela 2, cartel wifi, baliza, Morse con cámara, documentos, sonido, QR y onda corta; todas por debajo de 4000
    caracteres. Novedades en `changelogs/6.txt` (se supone versionCode 6: cambiarlo si es otro). La versión sigue en
    0.1.3 / 5 en `build.gradle.kts`. Ojo: `tools/build-site.py` lee esta descripción; no regenerar la web antes de publicar.

- **Centinela 2 (F46), parte A: historial** (19 dic, probado en el móvil): cada móvil (centinela y guardia) guarda su historial
  **cifrado** (`SentinelLog` sobre SecurePlanStore; 500 entradas o 30 días; se borra con el PIN de pánico y «Borrar mis datos»).
  Además de los avisos, apunta armado/desarmado y desde dónde (guardia, el propio centinela o su horario), conexión perdida y
  recuperada estando armado, «dejó de oírse» y el aviso enviado por la red sin internet. Pantalla: por días, icono por tipo,
  alarmas en rojo, filtro «Todo / Solo alarmas», «Ver más» y «Borrar historial» con confirmación. Nuevo `formatDate`.
- **Centinela 2 (F46), parte B: foto de la alarma al guardia** (19 dic, probado: emulador de centinela → móvil de guardia por
  wifi). Interruptor «Foto de cada alarma al guardia» (apagado por defecto; requiere la cámara). Al saltar cualquier alarma
  hace una foto (segunda salida JPEG de la misma sesión Camera2, solo cuando se pide; si la cámara no admite dos salidas,
  sigue vigilando sin fotos), la reduce a ~960 px y la gira, la **cifra con la clave del emparejamiento** (AES-CBC + HMAC: el
  canal firmado no cifra) y la manda en trozos firmados (`PhotoChunks`, 2400 caracteres por trozo). Como mucho una cada 20 s.
  No se guarda en el centinela; el guardia la muestra en la tarjeta roja y la guarda cifrada en su historial (como mucho 40;
  se van con su entrada). Arreglado de paso: al dar el permiso de cámara o micrófono la pantalla no se actualizaba.
- **Centinela 2 (F46), parte C: vigilabebés** (19 dic). Un solo micrófono reparte trozos de 100 ms (`micPieces`) para el ruido,
  el llanto y el directo. `CryDetector`: sonido sonoro y agudo (fundamental 300-800 Hz por autocorrelación, por encima de la voz
  adulta), 12 dB sobre el fondo, 15 de 40 trozos (1,5 s en 4 s); luego 30 s de descanso. «Escuchar en directo» desde el guardia
  solo si el centinela lo permite (apagado por defecto): 8 kHz mu-law, cifrado con la clave del emparejamiento, en líneas de
  200 ms; se corta solo 45 s después de la última petición; el centinela lo muestra en grande y lo apunta en su historial.
  Probado: llanto sintético por los altavoces del PC → móvil real armado → alarma 👶 (con el fondo de la habitación a -30 dB
  no llegaba a los 12 dB; a -43 dB sí). Voces sintéticas de Windows: sin falsa alarma, pero llegaban flojas (prueba parcial).
  Directo: estados y rechazo probados (emulador ↔ móvil), pero el emulador no recibe el micrófono del PC: **el sonido en sí
  falta oírlo con dos móviles reales**.
  **Centinela 2 completo.** Antes de publicar: declaración de Play (servicio en primer plano con micrófono y cámara que ahora
  SÍ envían foto y sonido si se activa) y política de privacidad (`site/privacidad*.html`). B y C cambian la
  declaración de Play («no se graba ni envía foto ni audio»): actualizar declaración y política de privacidad antes de publicar.
  Después: página web de funciones en GitHub Pages, en 4 idiomas, generada desde el código (mostrar en local antes de publicar).

- **0.1.3 publicada en Google Play** (18 dic). Miniaturas nuevas de promo general en los 4 vídeos de la ficha
  (`fastlane/_src/make_thumbnail.py` → `..\entrega-video\miniaturas\`). Borrados del canal los 4 vídeos viejos del 17 dic.
- **Hoja de ruta** decidida por el dueño: `BACKLOG.md`, sección «Hoja de ruta 0.1.4 → 0.1.6» (F62–F69). Fuentes y licencias de la
  biblioteca de plantas y setas (F68): `DISENO_PLANTAS_SETAS.md`.
- **F62, biblioteca compartida por wifi** (hecho en código, **falta probar en el móvil**): en *Compartir OffArk → por wifi*, casilla
  «Bibliotecas, para leer en el navegador» (desmarcada por defecto). Cualquier navegador de la red local abre `http://<móvil>:8080/l/`:
  lista de bibliotecas, buscador de títulos en todas (`/l/buscar?q=`) y cada página con el mismo lector de la app
  (`zim/ZimWebShare.kt` sobre `ZimServer.serve`; `/l/<id>/<ruta>`, enlaces desde la raíz reescritos). Los PDF salen como texto con
  «Abrir el PDF» (el navegador dibuja sus páginas). El servidor (`LocalShareServer`, paquete `kit`) solo añade una ruta `web`; sigue
  sin conexiones salientes y solo para clientes locales. Pruebas: `ZimWebShareTest`, `LocalShareServerTest.webPagesAnswerOtherAddressesOnly`.
- **F64, armado programado del centinela** (hecho en código, **falta probar en el móvil**): en el móvil centinela, «Armar solo por la
  noche» con hora de inicio y fin (pasos de 30 min; puede cruzar la medianoche). Solo actúan los **cambios** de franja: si el dueño
  desarma a mano dentro de la franja, no se rearma hasta la noche siguiente. Al desarmar por horario manda al guardia un aviso firmado
  `SCHED` para que no salte «desarmado sin orden»; y el guardia vuelve a exigir orden tras un nuevo armado (antes una orden vieja
  valía para siempre). Con la franja activa, el centinela no se para al salir de la app. Pruebas: `ArmScheduleTest`.
- **F63, documentos importantes** (hecho en código, **falta probar en el móvil**): herramienta «Documentos» (grupo Organizar). Fotos
  de DNI, pasaporte, seguros, recetas…: cámara del sistema o varias de la galería, reducidas a 2000 px en JPEG, guardadas en
  `SecurePlanStore` (índice `docs-index` + `doc-<id>-<n>`), así que se borran con «Borrar mis datos» y el PIN de pánico. Sin bloqueo de capturas (el dueño no lo quiere, 18 dic).
  Categorías, nota, buscador, ver y borrar. Pruebas: `DocVaultTest` (androidUnitTest).
- **F66, leer Morse con la cámara** (hecho en código, **falta probar en el móvil**): en la herramienta SOS/Morse, «Leer Morse con la
  cámara». Usa la misma cámara trasera del centinela en modo rápido (`SentinelCamera.frames(..., fast = true)`, 32×24 a ~30 fps;
  el centinela sigue con sus valores de siempre). Mira el punto más brillante del recuadro central (`MorseSpot`). `MorseReader`
  aprende la velocidad sola, sigue los cambios de luz de la escena e ignora parpadeos de un fotograma. Nada se guarda. Pruebas:
  `MorseReaderTest` (de 80 a 600 ms por punto, ruido, 10 fps, escena que se aclara).
- **F65, mensajes por sonido** (hecho en código, **falta probar con dos móviles**): herramienta «Mensajes por sonido» (grupo
  Comunicar). 4-FSK de 1200 a 2550 Hz, 40 ms por tono (50 bit/s), fase continua, CRC-16; hasta 120 bytes (~20 s). Sirve también por
  walkie. Al escuchar se revisan los últimos 24 s cada segundo; un mensaje dañado se descarta. Micrófono en VOICE_RECOGNITION para
  que el móvil no quite los tonos como ruido. Pruebas: `SoundModemTest` (ruido, zumbido de 50 Hz, relojes desfasados ±0,2 %, dos
  mensajes seguidos, cortes de UTF-8).
- **Probado en el móvil de pruebas (18 dic, noche, release)**: F62 ✅ (navegador del PC), F64 ✅ (se armó a las 21:00 y se desarmó a las 21:30 con
  la app en segundo plano), F63 ✅ tras arreglar la galería (leer solo el tamaño devuelve null; se tomaba por fallo) y, por decisión
  del dueño, **sin bloqueo de capturas**; F66 ✅ (leyó «SOS AGUA» desde la pantalla del PC). F65: con altavoz de portátil llegaban 7/10
  y luego 0/10; una versión de diagnóstico (solo local, grabaciones borradas) mostró que 1200 Hz llegaba ~15 dB por debajo de 1650 Hz.
  Arreglo: el receptor mide cada tono en el preámbulo+sincronía y lo iguala, y la sincronía admite un tono mal oído → **9/10** en directo.
  Falta: probar con dos móviles (aviso SCHED al guardia, sonido de móvil a móvil) y, si hace falta, corrección de errores.
- **F70, fotos por sonido (SSTV Robot36)** (19 dic, probado en el móvil): sección «Fotos por sonido» dentro de «Mensajes por sonido».
  Foto de cámara o galería recortada a 4:3 y reducida a 320×240, ~37 s de sonido estándar Robot36; se recibe con la misma escucha
  que los mensajes, se ve formarse línea a línea y se guarda en Documentos (BMP). Código puro en `algo/Sstv.kt` (`Sstv.encode/fit/toBmp`,
  `SstvReceiver`), pruebas en `SstvTest` (limpio, ruido, relojes ±0,2 %, eco de habitación, sin cabecera, foto cortada, otros modos).
  Receptor: la cabecera VIS y los pulsos de línea se buscan por **energía de cada tono** (no por FM: en una habitación el eco del tono
  de 1900 Hz dura ~80 ms y tapa el de 1200); si la cabecera se pierde, arranca con 4 pulsos seguidos a 150 ms; sigue el reloj con un
  lazo suave buscando el **inicio** de cada pulso; cierra la foto si faltan pulsos 1,5 s (la guarda si llegaron ≥ 40 líneas).
  En el móvil, altavoz del PC → micrófono: a 50 cm llegaba muy borrosa (eco fuerte a 9 ms, del mismo nivel que el sonido directo);
  a **10 cm se lee el texto** de la imagen de la ficha. Con un **auricular pegado al móvil** (sin el subwoofer ni el procesado de los
  altavoces del PC) sale **nítida y en color, igual que en la app Robot36**, que también la decodifica: el formato es estándar.
  Los altavoces del PC eran la causa principal.
  Asistente antes de enviar (19 dic, probado en el móvil): **Recortar** (arrastrar la foto para elegir la parte y zoom hasta ×4) o
  **Entera** (con bandas oscuras), y **Girar** de cuarto en cuarto; lo que se ve es justo lo que se envía (`Sstv.Framing`, `frame`,
  `cropOf`, `clamp`). Tarjeta «Para que llegue nítida» con 3 pasos (altavoz pegado al micrófono, volumen alto sin Bluetooth,
  silencio). El texto y el subtítulo de la herramienta dicen que sirve para enviar y recibir imágenes **por radio**. Probado y descartado: igualador CMA (con eco fuerte borra el texto) y ponderar
  píxeles por volumen (sin mejora). El texto de la app aconseja acercar los móviles o usar walkie. Falta: probar móvil a móvil y por
  walkie.

## ▶ Retomar aquí (18 dic): 0.1.3 lista para enviar a Google Play (rama `feat/0.1.3`, sin subir)

- **0.1.3** (versionCode 5; incluye la 0.1.2, que no se publicó): AAB y APK firmados en `..\entrega-0.1.3\`. Probada en el móvil del
  dueño (release). Novedades en `changelogs/5.txt` (4 idiomas).
- **Modo centinela (beta)**, decisión del dueño (17 dic): tarjeta propia en Inicio (bajo mapa y Mensajes) y arriba en Herramientas,
  fuera del grupo Emergencia (`FeaturedTools`); se envía ya marcado como beta. Pide el permiso de notificaciones, avisa si están
  bloqueadas y se para al salir de la app si está desarmado y sin guardia; la notificación tiene «Detener».
- **PDF de las bibliotecas**: se abren como páginas (con dibujos); «Leer como texto» y ⇄ llevan al texto, que ahora quita cabeceras y
  números repetidos, une palabras partidas por el escaneo y frases cortadas por página; SERE (47 MB) ya tiene texto (límite 64 MB).
- **Ficha**: apartado «Modo centinela (beta)» en la descripción (≤ 4.000 caracteres), cartel del centinela 2.º (sale el del campo),
  escena del centinela en el vídeo (`..\entrega-video\`, sin música: hay que volver a subirlos a YouTube).
- **Falta (dueño)**: subir el AAB en Play Console, rellenar la declaración de servicios en primer plano de **cámara y micrófono**
  (texto en `PUBLICAR.md` §4b) con un vídeo de demostración, subir los 4 vídeos nuevos a YouTube y la ficha.
- **Falta probar** con dos móviles reales: aviso al guardia, su wifi con QR, alarma por mesh y desarme inesperado.
- Detalles vistos: el título traducido de un PDF sale en minúsculas («(fm 4-25.11)»); descripción de Farm Library cortada a 80
  caracteres en el ZIM («…rabbits, be»).

## ▶ Retomar aquí (16 dic): bibliotecas navegables, traductor desde los packs y pendrive (rama `feat/bibliotecas`)

OffArk 0.1.0 y la ficha nueva están **publicadas en Google Play** (visto en Play Console el 16 dic). Feedback del dueño con
la versión de Play y todos los packs en la SD:

- **Cada biblioteca tiene inicio propio** (`zim/ui/ZimHomeUi.kt`, `zim/ZimBrowse.kt`): buscador normal, sin IA, solo en esa biblioteca
  (títulos, también palabras de en medio; dentro del texto si está preparada), portada, al azar, temas e índice A–Z. Sobre cada
  artículo, barra «Buscar e índice»; la IA pasa de botón flotante a icono. Wikipedia entera supera `MAX_TITLES`: sin palabras de en medio.
- **Project Gutenberg** (`zim/ZimGutenberg.kt`): su portada y sus autores necesitan JavaScript (el visor no lo ejecuta); se leen sus
  ficheros de datos: lista de libros, búsqueda por título y autor, página de autor.
- **Lector**: tema oscuro legible en iFixit, páginas de wiki adaptadas al móvil (Vikidia), fuera el apartado de Kiwix de Wikipedia.
- **Traductor**: los idiomas de los packs cuentan como disponibles; se copian solos la primera vez. Packs: una tarjeta por traductor.
- **Pendrive**: tarjeta «Todo fuera del móvil» en Packs.
- **Ficha de Play** (enviada a revisión el 17 dic): cartel de la biblioteca como 2.ª imagen (`library()` en `make_store_images.py`), solo con
  lo que el catálogo tiene en cada idioma; gráfico destacado; «elige tus idiomas»; textos al día.
- **Catálogo**: nuevas `wikipedia_en_nopic` (53 GB) y `wikipedia_en_mini` (14 GB), opcionales, e `ifixit_en/fr/pt` en Completo. La ficha las
  anuncia: **no subirla antes que la 0.1.1**. Estas cinco no se han abierto aún en la app.
- Probado en emulador y, el 16 dic, en el móvil del dueño con los packs en la SD (instalada encima de la de Play).
- **Agricultura y ganadería**: 9 guías nuevas en 4 idiomas (192 en total), `review: sourced`. Sin revisar por un agricultor o veterinario.
- **Agricultura y ganadería** (16 dic): sección propia en el asistente de packs, en todos los idiomas aunque los libros estén en inglés
  (`KitRequest.isFarming`, categoría `cultivar`); biblioteca nueva `gardening_en` (Stack Exchange, 0,93 GB, CC BY-SA), probada en el móvil del dueño desde la tarjeta (buscar, abrir, fotos).
- **Carteles de Play** (`fastlane/_src/posters.py`): 2 biblioteca, 3 campo, 4 pendrive; «cortes» y «brújula» salen (máximo 8 imágenes).
- **0.1.2 cerrada, sin publicar** (17 dic, rama `feat/campo`, versionCode 4): bibliotecas del campo ES/EN alojadas en GitHub Releases `campo-2026-12`, guías enlazadas a su manual, créditos y avisos en la app, el asistente marca lo que ya hay en la carpeta, fuera la línea «Más información en Packs». Probada en el móvil del dueño. Decisión del dueño: **ni vídeos nuevos ni envío a Google todavía**; se publica más adelante.
- **Biblioteca del campo, base hecha** (17 dic, rama `feat/campo`): escritor de ZIM propio desde la especificación (`pcBuilder/.../zim/pc/PcZimWriter.kt`, `:composeApp:zimWrite`, formato nautilus: `home.html`, `database.js`, `files/*.pdf`, MD5); `tools/campo/build.py` descarga una lista con licencias comprobadas y monta el ZIM; catálogo `type: zim` + `source: pinned` (url, file, bytes, sha256) se descarga a `zim/` y sustituye su edición anterior; las guías pueden apuntar a un documento (`usb: - zim: campo_es#files/x.pdf`) y la tarjeta del final lo abre. Falta: lista de manuales (investigación de licencias), alojamiento (propuesta: GitHub Releases, decide el dueño), referencias en las guías.
- **0.1.2, «Biblioteca del campo»**: manuales de INTA, FAO y boletines antiguos del USDA, primero en español. Revisar la licencia de cada uno:
  los NC no pueden ir en pendrives que se vendan; CD3WD, sin licencia clara.
- **Bibliotecas sin desplazamiento lateral** (17 dic 2026): `READER_CSS` y `READER_HOME_CSS` (portadas: las tablas que solo colocan cajas van una debajo de otra) en `ZimUi.kt`. Medido a 392 px con 250 páginas por biblioteca: portadas 0; quedan unos pocos libros antiguos de Gutenberg y páginas sueltas. Las tablas de datos anchas se deslizan solas, a propósito. Gutenberg: 12 de 801 libros aún se salen. Las fotos con pie van encima del texto, no al lado. Probado en el móvil con las 7 bibliotecas.
- **Vídeo de la ficha** (17 dic): 30 s en 4 idiomas, sin sonido, en `../entrega-video/` (fuera del repo); se genera con `fastlane/_src/make_store_video.py`. Subido el 17 dic como **oculto** al canal de marca **OffArk** (@OffArkApp), sin música: es-ES https://youtu.be/q4f6ydkj8Cc · en-US https://youtu.be/5-j7gQQyCdk · fr-FR https://youtu.be/ddM-Ty36dKU · pt-BR https://youtu.be/JWiDyap37ek. Canal verificado por teléfono. Música: «Dream State» (biblioteca de audio de YouTube, sin atribución), añadida en el editor de Studio a los 4 (los MP4 locales siguen sin música). Decisión del dueño (17 dic): los enlaces van a la ficha **junto con la próxima versión** (0.1.2), después de revisar juntos los vídeos con lo que se añada.
- **Siguiente**: mapas leídos directamente de los packs (hoy hay que copiarlos). La 0.1.1 (versionCode 3) y la ficha nueva en 4 idiomas se **enviaron a revisión en Google Play el 17 dic 2026**; sin publicación gestionada: si la aprueban, sale sola. Imágenes declaradas como «no etiquetar» (IA), decisión del dueño.

## ▶ Retomar aquí (12 dic): ficha de Google Play rehecha, falta subirla

- Enfoque de la ficha: supervivencia extrema (apagones globales, guerras, caída de internet y pagos, búnker). Herramientas
  nombradas una a una (26, sin contar Juegos), mapas, mensajes, packs con todo lo que pueden llevar; juegos al final.
- Textos en `fastlane/metadata/android/<idioma>/` (4 idiomas, dentro de los límites 30/80/4000).
- Capturas con titular y cabecera nueva: `python -I fastlane/_src/make_store_images.py` (capturas en bruto, fuera del repo, en
  `..\pruebas\ficha-play\raw\<idioma>\`). Vista previa: `..\pruebas\ficha-play\vista-previa-ficha.html`.
- **Siguiente**: subirlo a mano en Play Console (Presencia en la tienda → Ficha principal, 4 idiomas). Con el móvil de
  pruebas, sacar una 8.ª captura (mensajes o packs) y rehacer las fr/pt/en con «Madrid (ciudad)» traducido.
## ▶ Retomar aquí (7 dic): OffArk enviada a revisión en Google Play

- **Enviada a revisión** el 7 dic 2026: `org.offark.app`, versión 2 (0.1.0), 178 países, ficha en es/en/fr/pt
  (textos e imágenes en `fastlane/metadata/android/`), sin publicación gestionada: si la aprueban, sale sola.
- Firma: clave propia fuera del repositorio (`~/.offark/signing.properties`), subida a Google como clave de firma
  de la app (PEPK), así las APK de Play y de GitHub/IzzyOnDroid llevan la misma firma.
- Play entrega OffArk en una sola pieza (`bundle { … enableSplit = false }`), para poder compartirla sin internet.
- Arreglado para Play: motor de IA con páginas de 16 KB (variantes `libggml-cpu-*` son módulos), enlace a la
  política de privacidad dentro de la app (Ajustes → Privacidad).
- Declaraciones hechas: privacidad, seguridad de datos (no se recoge nada), salud (podómetro), servicios en primer
  plano con 3 vídeos de demostración (enlace de Drive del dueño), clasificación IARC, público 13+, no comerciante.
- **Siguiente**: esperar la revisión; luego APK firmada en GitHub Releases + IzzyOnDroid; página «Qué comprar para
  tu kit» en la web; el móvil de pruebas lleva una versión firmada con la clave de pruebas (habrá que desinstalar
  una vez para pasar a la de Play, con copia de los datos).

## ▶ Retomar aquí (1 dic): feedback del probador hecho y probado en el móvil de pruebas; queda preparar la publicación

| # | Feedback del probador (30 nov) | Resultado |
|---|---|---|
| 1 | «Mi zona» con el GPS apagado | No era un cierre: con el GPS apagado, «Mi zona» se centraba en una posición vieja o donde se dejó el Mapa, sin decirlo, y el usuario no veía nada al acercarse a su zona. **Arreglado** (`maps/ui/MyZoneWhere.kt`, en «Descargar mi zona» y en el paso Mapas del asistente): «Alrededor de Madrid, España · 40.417, -3.704» (`PlaceList.label`, sin internet), de dónde sale (GPS y fecha, o el Mapa) y, si la posición tiene más de 1 hora o no es del GPS, aviso + «Buscar mi posición ahora» (pide permiso; con la ubicación apagada lo dice y ofrece «Activar la ubicación»; 90 s sin señal → elegir la ciudad en la lista). Probado en el móvil de pruebas con la ubicación apagada y luego encendida: posición nueva en segundos |
| 2 | «Mi zona» bajada no se ve hasta reiniciar | **Reproducido y arreglado**. Al sustituir una zona, el archivo nuevo se llamaba igual (`mi-zona.pmtiles`) y MapLibre seguía con lo leído del viejo: solo se veía el relieve. Ahora cada copia lleva su marca (`mi-zona.i<ms>.pmtiles`, `MapZone.fileFor`); `idFor`/`titleFor` la quitan, así compartir con otro móvil sigue igual. Probado: la ciudad con calles nada más bajar |
| 3 | Juegos vuelve al último juego | **Arreglado**: la flecha de arriba vuelve primero a la lista (`GamesNav.goBack`) y salir de Juegos desde la preparación de un juego deja la lista. Una partida empezada sigue guardándose al salir por la barra de abajo. Probado |
| 4 | «Descargar packs» parece que descarga ya | **Arreglado**: botón «Elegir qué descargar» / «Elegir qué actualizar o añadir» + «4 pasos cortos. No se descarga nada hasta que lo confirmes al final.» (4 idiomas). Probado |

Los 3 fallos en francés, **arreglados y vistos en el móvil de pruebas**: «Monde (de base)» en «Dans vos packs», relieve de una
zona propia sin «(relieve)» (la tarjeta ya dice que es relieve) y `'` → `’` en **132** textos de 4 idiomas
(sobre todo las ayudas de los juegos: Compose no interpreta `'`). 692 pruebas, 0 fallos. Andorra (zona de
prueba) borrada; «Mi zona» de 50 km vuelta a bajar; idioma en «Sistema».

**Siguiente**: los 8 juegos, **versión release firmada probada en el móvil de pruebas**, descargas de APK del catálogo frente a
las normas de Google Play, capturas y textos de la ficha.

## Feedback de un probador (30 nov) y plan de publicación

Feedback recibido el 30 nov:

| # | Problema | Primera pista (sin comprobar) |
|---|---|---|
| 1 | Con el GPS desactivado, «Mi zona» **se cierra (crash)**. ¿Avisar y pedir permisos / activar ubicación? | `MapUi.kt` `DownloadMyZoneCard` → `MapDownloadUi.kt` `ChooseView` (`centerOf(lat, lon)`); reproducir en el móvil de pruebas con la ubicación apagada y leer logcat |
| 2 | Tras bajar «Mi zona» no se ve hasta cerrar y abrir la app: parece que ha fallado | Al terminar `MapDownload` no se avisa a `MapZones` (subir `MapZones.version` / recargar estilo del mapa) |
| 3 | Juegos: al salir de un juego con atrás y volver a «Juegos», vuelve a ese juego | `GamesNav.screen` es global a propósito; la flecha de la barra de arriba no pasa por `GamesNav.back()` (solo el gesto del sistema). Hacer como `ZimViewerBack` y volver al listado al salir de la herramienta (salvo partida en red en curso) |
| 4 | «Descargar packs»: el botón inicial parece que descarga ya, pero abre el asistente | Cambiar el texto del botón (p. ej. «Elegir qué descargar») y quizá una línea debajo |

Después: los 3 fallos en francés, los 8 juegos, **versión release firmada probada en el móvil de pruebas**, revisar
descargas de APK del catálogo frente a las normas de Google Play, capturas y textos de la ficha. Publicación:
Google Play primero; APK en GitHub Releases + IzzyOnDroid; F-Droid oficial después (necesita compilar llama.cpp y
bergamot desde el código). Pendiente del dueño: cuenta de Play personal o de empresa (cuál), si ya existe, y
dónde alojar la política de privacidad. Commits subidos a GitHub el 30 nov.

## ▶ Retomar aquí (30 nov): IA simplificada (chat aparte + preguntar/resumir el texto abierto)

Decidido por el dueño el 30 nov: fuera la «Respuesta con IA» de Pregunta a OffArk; dentro **Charlar con la IA**
(pantalla aparte con aviso) y **Preguntar o resumir con IA** en guías (no las de salud) y artículos de bibliotecas.
Media y Avanzada abren 4.096 tokens. Detalle en `docs/ia/DISENO_IA.md` §0. 692 pruebas, 0 fallos.
Probado en el móvil de pruebas (Media, Qwen2.5 1.5B) el 30 nov: chat 19–27 s por respuesta, salud bloqueada; guía
Potabilizar: resumen 61 s y «¿cuántas gotas de lejía por litro?» → «2 gotas clara, 4 turbia» (28 s), «¿cómo se
hace un pozo?» → «no está en este texto»; Wikipedia Médica «Cólera», apartado Historia: resumen 91 s (cifras
correctas, pero no respeta «3 a 6 puntos»). Arreglado en la prueba: teclado del chat, hoja que no crecía con
artículos largos, apartados repetidos (se juntan) y lista de apartados → desplegable. Avanzada sin probar aquí
(el móvil de pruebas tiene 6 GB); el modelo de 2,5 GB de prueba, borrado del móvil.
«Quitar de mis packs» probado en la SD con «Prueba quitar»: confirmación con el espacio, fichero borrado,
manifiesto 11 → 10 elementos y el resto intacto (solo cae el `open_with` antiguo de la Wikipedia y de la IA,
que la versión actual ya no escribe: los abre OffArk). Zonas en francés (Carte → Calques → Zones): las del móvil bien, pero **3 fallos para mañana**: (1) en «Dans
vos packs» la zona del catálogo sale «Mundo (básico)» (no usa `regionTitle` en esa tarjeta); (2) una zona
propia descargada lleva el sufijo «(relieve)» en español; (3) en Calques → Relief se ve «l'altitude» (apóstrofo
escapado a mano en el XML francés: buscar `'` en values-fr). La app quedó otra vez en «Sistema».
**Mañana también:** los 8 juegos.

## ▶ Retomar aquí (29 nov): decisiones del dueño hechas, pruebas en el móvil de pruebas a medias

- **Decisiones del dueño (29 nov), hechas**: Total unido a Completo (los libros técnicos en inglés,
  `gutenberg_en_tech`, son opcionales en «Avanzado»; un «total» antiguo se lee como completo); «Quitar de mis
  packs» en la ficha de cada elemento (confirma, borra el fichero o el traductor entero y rehace el manifiesto);
  bibliotecas fr/pt (Wikipedia medicina en esencial; Wikipedia entera, Vikidia, Wikilibros en completo;
  Gutenberg en ocio; sin iFixit fr/pt, casi todo en inglés); fr/pt ya no añaden el inglés por defecto
  (`LIBRARY_LANGUAGES`); nombres de zonas de mapa en 4 idiomas (`region_title`). 691 pruebas, 0 fallos.
- **Probado en el móvil de pruebas (29 nov)**: «agua» → Potabilizar ✅; «Partidas cerca» siempre visible ✅; Brisca ✅.
  - **IA directa desde la SD: NO funciona.** `MediaProvider: Permission … denied` al abrir `/proc/self/fd/<n>`
    (FUSE vuelve a comprobar la ruta). El respaldo copia el modelo al móvil (1,1 GB, ~24 s) y va bien. Arreglarlo
    exigiría que llama.cpp abra por descriptor (parche al cargador) o aceptar la copia.
  - **Avanzada (Qwen3 4B) en 6 GB**: carga y no se cierra, pero 3 GB de PSS (quedan 0,47 GB libres), ~150 s con
    guías y 56 s general. Con guías dijo **«5 ml de lejía por litro»** para beber (es la dosis de lavar garrafas;
    lo correcto, 2 gotas). Decisión: **sigue en 8 GB**.
  - Sin probar aún (móvil bloqueado): «Quitar de mis packs» con el fichero de prueba `OffArk/docs/prueba-quitar.txt`
    ya metido en el manifiesto de la SD (copia del manifiesto original en `..\pruebas\backup-sd-29nov\`);
    zonas en francés; 8 juegos (oca, escoba, cinquillo, siete y media, solitario, picas, puntos y cajas, código
    secreto); alturas de las curvas; «Libre en este móvil» en la SD; pestaña Mapa al venir de rutas.
  - En el móvil de pruebas queda el modelo Qwen3 4B (2,5 GB) en `files/drive/ai/` de la app: borrarlo al acabar.
- **IA y dosis (pendiente de decidir)**: el control de cifras (`LlmCheck.unsupportedNumbers`) no lo pilló porque
  «5 ml» y «30 segundos» sí están en un trozo (el de garrafas): la IA mezcla trozos. Además la búsqueda no trajo el
  trozo de las gotas de Potabilizar. Ver opciones en el informe del 29 nov.
- **Automatizar el móvil**: la guarda de primer plano paró el script dos veces (diálogo «Usar USB para» y pantalla
  bloqueada). `svc power stayon usb` se pierde al reconectar el cable.

## Retomar (24 nov): una sola app, sin apps de terceros, IA más útil

- **Una sola APK** (`..\pruebas\offark.apk`): el motor de IA (llama.cpp, ~5 MB, arm64) va en todas las
  versiones (`src/androidMain/jniLibs`); ya no existen los build types `ia`/`iaRelease` ni `offark-ia.apk`.
- **Fuera apps de terceros**: PocketPal eliminado (manifiesto, constructor del PC, textos); Kiwix ya no se ofrece
  para abrir bibliotecas («Abrir en Kiwix» quitado; los PDF escaneados de un ZIM se ven como páginas con
  `PdfRenderer`). Quedan OsmAnd/Organic Maps solo para `.obf`/`.gpx`/`.kml` que el usuario ponga a mano.
- **IA en Preguntar** (tarjeta «IA del móvil», arriba del todo):
  - Si hay trozos de guías **sobre la pregunta** (≥ 50 % de sus términos, `LlmPromptBuilder.covers`) responde solo
    con ellos; si no, responde **con lo que sabe** y lo dice («Respuesta general de la IA…»). Si con las guías dice
    «no lo sé», ofrece «Responder con lo que sabe la IA».
  - Salud: solo bloquea la **pregunta** (palabras de salud), no los trozos que salgan. Los trozos sin relación
    («pasta» → guía de higiene) se pliegan bajo «Ver los trozos más parecidos».
  - **Sin «Instalar en el móvil»**: el modelo se lee desde los packs (SD, pendrive o móvil) por
    `/proc/self/fd/<n>` del fichero SAF (`LlmSources`, `drive:`). Si el motor no puede abrirlo así, lo copia
    solo una vez («Preparando la IA en tu móvil…») y reintenta. **Sin probar en el móvil**: comprobar si la vía
    directa funciona en la SD del móvil de pruebas (logcat `OffArkLlm: load failed (packs)` si no).
  - **Memoria**: `avail_gb` ahora es solo contexto + búferes (los pesos van por mmap): Básica 0,35, Media 0,5,
    Avanzada 0,9 GB. Antes exigía 1,7 GB libres para la Media y el móvil de pruebas (1,2 GB libres) daba «no hay memoria».
- **Probado en el móvil de pruebas (24 nov)**: el modelo carga en < 5 s **desde la copia del móvil** (`files/drive/ai/`;
  la vía SD sigue sin probar); sin error de memoria. Media: 26 s (pasta, general) y 38 s (agua, con guías).
  Salud bloqueada bien. Arreglado tras probar: «pasta» casaba con «pastos» (misma raíz: `covers` exige ahora la
  misma palabra en raíces cortas); «hiervo»/«beberla» no encontraban Potabilizar (`QaText.base`: verbos
  irregulares y pronombres pegados al infinitivo); aviso de salud decía «guía de arriba».
- **Calidad de la Media (Qwen2.5 1.5B)**: con la guía correcta delante aún cambia cifras («al menos 3 minutos»
  en vez de 1) y de memoria inventa («pasta 4-5 min, compruébala con una colilla»). Decisión del dueño: basta con
  avisarlo claro → `llm_note`/`llm_note_general` dicen que se equivoca a menudo en cifras, tiempos y cantidades.
- **Backlog IA**: probar la **Avanzada (Qwen3 4B, 2,5 GB) en el móvil de pruebas de 6 GB** (la app solo la ofrece con 8 GB;
  con mmap quizá quepa): calidad, velocidad y si aguanta sin cerrarse. Si va bien, bajar su `ram_gb` a 6.

## IA local como pack aparte (23 nov 2026)

- La IA sale de esencial/completo/total y es un **pack propio y opcional** con tres niveles (pseudo-perfil `ia`):
  🟢 Básica Qwen2.5 0.5B (0,49 GB, móviles de 3 GB), 🟡 Media Qwen2.5 1.5B (1,12 GB, 4 GB),
  🔴 Avanzada Qwen3 4B Instruct 2507 (2,50 GB, 8 GB **estimado**). Gemma, Llama y Phi-4 mini solo a mano.
- Asistente: tarjeta «IA local (opcional)» tras Ocio; recomienda el nivel por la RAM; si no cabe ninguno no baja nada;
  la **tarjeta SD cuenta como el móvil** (antes, como pendrive). PC: `--ia basica|media|avanzada|todas`.
- **Completo y Total llevan todos los traductores** (es, fr, pt, uk, ar ↔ en, ~270 MB) sea cual sea el idioma.
- Pendiente en el móvil: medir RAM y velocidad de la avanzada (¿basta con 8 GB? ¿va en 6 GB?) y comprobar que la SD
  se reconoce como tarjeta (tabla de montajes) y un pendrive OTG como pendrive. Detalle en `docs/ia/DISENO_IA.md` §3.

## ▶ Retomar aquí (23 nov): Juegos revisados en el móvil de pruebas, IA por niveles, 12 guías nuevas

- (Superado el 24 nov: ya hay una sola APK, ver arriba.)
- **Juegos (28)**: parchís rehecho (antihorario, casillas para 2 fichas, abrir barrera, dado encima del tablero),
  oca en espiral, cartas españolas y francesas dibujadas con sus palos y figuras, 6 juegos de baraja francesa,
  portada por grupos. Capturas en el móvil hechas de todos salvo: oca, brisca, escoba, cinquillo, siete y media,
  solitario, picas, puntos y cajas y código secreto (tras los arreglos) → revisarlas.
- **Automatizar el móvil por adb**: SOLO con guarda de primer plano (antes de cada toque, `mCurrentFocus` debe ser
  `org.offark.app/`). Un script sin guarda abrió el Teléfono y marcó un número del historial (22 nov).
- **Guías**: 176 por idioma (12 nuevas: SODIS, lejía en depósitos, pozos, letrinas, colada, higiene bucal y
  menstrual, plagas, cuidar a un enfermo, generador, 12 V). Pendiente revisión experta (lista en el informe de esas
  guías: dosis de pozos, letrinas, señales de alarma, tabla de cables) y nativa fr/pt.
- **Guías limpias** de bibliotecas y apps quitadas; `build-content` falla si una guía enlaza una biblioteca que
  ningún pack ofrece. Las bibliotecas se abren en el lector de OffArk. **«Abrir en Kiwix» quitado** (decidido el
  24 nov 2026: nada de apps de terceros donde no hagan falta): los PDF escaneados se ven como páginas dentro de
  OffArk (`PdfRenderer` del sistema, con zoom; los PDF con texto tienen «Ver páginas») y los formatos que no se
  pueden mostrar (vídeo…) lo dicen sin mandar a otra app.
- **Decisiones abiertas del propietario**: ¿fusionar Total con Completo?; ¿«Quitar de mis packs»?; ¿buscar contenido
  libre en fr/pt?; traducir nombres de zonas de mapa (pendiente de hacer).

## Retomar (21 nov, noche): Packs curados y Juegos

- **Packs**: sin apps de terceros ni mapas OsmAnd (OffArk lo abre todo); idioma primero, solo el de la app
  por defecto; clasificados por necesidad; pack aparte de **Ocio** (libros y novelas); una sola IA según
  el móvil. Fuera: Wikiviajes, Ready.gov, Khan Academy.
- **Juegos** (herramienta nueva, grupo Ocio; docs/JUEGOS.md): 22 juegos en 4 idiomas. Solo, contra la
  máquina, pasando el móvil o entre móviles en la misma wifi/punto de acceso (IPv6 link-local).
  Quiz de supervivencia (102 preguntas de las guías), ajedrez, damas, cuatro en línea, tres en raya,
  brisca, escoba, cinquillo, siete y media, dominó, cinco dados, oca, parchís, hundir la flota, puntos y
  cajas, código secreto, ahorcado, parejas, sudoku, buscaminas, solitario, puzle 15.
- 651 pruebas en verde. APK: `..\pruebas\offark-juegos.apk` (sin instalar: móvil de pruebas desconectado).
- Falta: ver los tableros en el móvil, probar juegos entre 2 móviles, guías nuevas (agua, reconstruir,
  oficios), bibliotecas FR/PT y contenido práctico en español para «Total».

## Sesión del 20 nov, noche

Se empezó la prueba en el móvil de pruebas (Android 13, MIUI). Instalado el APK debug
del 19 nov 14:47 (incluye todo lo de `main`).

### Hecho

| Qué | Resultado |
|---|---|
| Instalar APK debug | ✅ `adb install -r`, sin perder datos |
| `smoke.cmd` | ✅ 15/19 pantallas, **0 cierres, 0 ANR**, ~190 MB PSS. Capturas en `..\pruebas\capturas\2026-11-20_23-08-53\` |
| Pestañas de abajo | ✅ Funcionan (probado a mano). Capturas en `capturas\manual-pestanas\` |
| Mapa | ✅ No sale en blanco: calles, lugares y marcadores a 20 m |
| Primeros auxilios, Estrellas, Mensajes | ✅ Se ven bien |
| 🔴 **Relieve (21 nov)** | ✅ Descargado a la **microSD nueva** (31 MB, < 30 s por wifi). Sombras ✅ y curvas ✅ en el móvil de pruebas. Mapas en la SD (prueba 1.5) ✅ |
| microSD nueva | ✅ 64 GB, portátil. Fotos de la cámara (6,9 GB, MD5 comprobado) y caché de Spotify movidas a la SD; interna 85 % → 70 % |

### Arreglado en `tools/device/smoke.sh` (sin commit)

1. La instalación fallaba en Windows: `adb.exe` no entiende rutas `/c/...` → ahora usa `cygpath -w`.
2. En MIUI `dumpsys package` no lista `DebugRouteActivity` → ahora se detecta con `cmd package resolve-activity`.

### Encontrado (pendiente de arreglar)

| | Qué | Gravedad |
|---|---|---|
| 1 | **Mi kit** muestra un aviso para programadores: «Esta carpeta no tiene catálogo OffArk… `offark-manifest.json`… builder/make-manifest.mjs». Debe ir en lenguaje sencillo («Esta carpeta no es un kit de OffArk. Elige otra o usa Preparar Mi kit») | 🟡 |
| 2 | Preguntar «agua» da primero «Agua reutilizada» (huerto), no potabilizar | 🟡 |
| 3 | `smoke.sh`: en «Pregunta a OffArk» el teclado se abre solo y tapa las pestañas → las capturas de Inicio/Mapa/Mi kit/Herramientas salen mal. Cerrar teclado (`input keyevent 4`) antes de tocar pestañas | 🟢 script |
| 4 | `smoke.sh`: no encuentra Ajustes ni Licencias (pasos saltados) y el paso «buscar» | 🟢 script |
| 6 | ✅ **Arreglado 21 nov**: grabar ruta con el móvil en el bolsillo/entre edificios dibujaba zigzags. `TrackFilter`: precisión máx. 30 m (1.º punto 20 m), moverse ≥ su error, sin saltos > 70 m/s, quita picos de ida y vuelta (en vivo y al guardar); aviso «Esperando buena señal GPS…». Test `trackSpikes`. Falta probarlo andando | ✅ |
| 7 | ✅ **Arreglado 21 nov**: «Añadir relieve» en Zonas no descargaba nada (lanzaba en un `rememberCoroutineScope` de una pantalla que se cierra al pulsar → cancelado). Ahora `appScope` | ✅ |
| 8 | Curvas de nivel: **no se ven las alturas** en las curvas gruesas (a 200 m de escala) | 🟡 |
| 9 | Mapa con relieve: **522 MB PSS** (antes ~190 MB) y 11 % de fotogramas lentos al mover; vigilar en gama baja | 🟡 |
| 10 | Descarga a la SD: dice «Libre en este móvil: 50 GB» cuando es la tarjeta | 🟢 |
| 11 | Al abrir el mapa desde una ruta/zonas, la pestaña marcada abajo es «Inicio», no «Mapa» | 🟢 |
| 5 | Nota: en PowerShell/Git Bash, `adb pull /storage/...` desde Bash lo convierte MSYS en ruta de Windows: usar PowerShell o `MSYS_NO_PATHCONV=1` | info |

### Hecho 21 nov (tarde) — home v4 y tablón

| Qué | Detalle |
|---|---|
| Home v4 | Orden: buscador → herramientas (una fila) → mapa + **Mensajes** (tablón: nº de avisos, peligros, último aviso; estado de la red o «Activar») → seguir leyendo → guías → **Packs** (Conocimiento, Mapas y relieve, Asistente IA, Traductor, con ✓/＋ reales) → «Tu preparación» en una línea (Mi plan / Ficha médica salen como acceso rápido solo si están rellenas) → consejo. `ui/HomeScreen.kt`, `ui/HomePacks.kt`, `MeshHomeTile` |
| Mensajes | **Tablón primero** (✅ Estoy bien público · 🔎 Busco a…, 3 avisos con peligros delante, Publicar / Ver todo); privados, Estoy bien/SOS a contactos y QR debajo. Estado de la red en una línea (`MeshStatusLine`) |
| Tablón | Categorías nuevas **Personas** (180 días) y **Refugio y encuentro** (90); aviso/ayuda/busco/ofrezco 60, agua/comida 30, peligro 14. Máx. 180 días (`Board.MAX_TTL_DAYS`, `Envelope.MAX_TTL_DAYS` 90→180). Cuota 1→4 MB, vivos por autor 10→20. Posición **exacta** por defecto. «Sigue vigente» (renovar), buscador por nombre/texto sin acentos, pantalla «Estoy bien» (`tool:tablon?v=ok`, recuerda el nombre). Cambia el formato (sin publicar aún: no rompe nada). Test `everyCategoryLivesItsDefault` |
| Avisos del tablón | **Avisan** (antes no). El autor elige «🔔 Que suene al recibirlo» (por defecto en Peligro y Ayuda; firmado en el aviso, `"n": 1`). El receptor: urgentes y **nombres que busco** («Avisarme si aparece…» desde el buscador) suenan; el resto, una línea **silenciosa** agrupada (canal `board_quiet`). Modo del receptor (manda siempre): Todo / Solo urgentes y a quien busco / Nada (escondido). `messages/BoardAlerts.kt`, `MeshService.notifyNews`, test `BoardAlertsTest`. Falta probar la notificación real con 2 móviles |
| Nota | La red mesh quedó **activada** en el móvil de pruebas durante las pruebas (probablemente un gesto del script cayó en «Activar»). Se apaga en Mensajes → ⚙️ |

### Hecho 21 nov (tarde, sin el móvil) — Packs, arreglos y Reticulum por wifi

| Qué | Detalle |
|---|---|
| Mi kit → **Packs** | En toda la app y las guías, 4 idiomas (PT «Pacotes»); concordancia revisada a mano |
| Arreglos de la prueba | Aviso de carpeta sin packs en lenguaje sencillo; «agua»/«water» abren con las guías de Agua (eval 96,3 % igual); alturas en las curvas gruesas (copia suavizada para la etiqueta; **ver en el móvil**); smoke.sh (teclado, Buscar/Ajustes/Licencias, pestaña Packs) |
| **Reticulum por wifi** | `org.offark.app.rns`: AutoInterface + anuncios + mensajes de un paquete + **links** (DIRECT). Habla con Sideband/MeshChat/NomadNet en la misma wifi o punto de acceso. Mensajes → «Cerca por wifi». Probado contra Python (RNS 1.6.1, LXMF 1.3.1). **Falta probarlo en el móvil con Sideband** y los mensajes grandes («Resource») |
| APK | `..\pruebas\offark-21nov.apk` (todo lo de hoy) |
| Tests | 558, 0 fallos (+ RnsInteropTest con `OFFARK_RNS_PYTHON`) |

Encontrado 1–4 y 8: **arreglados** (falta verlos en el móvil).

### Ideas del dueño (21 nov) — pendiente de decidir

- Probar más adelante con la app **recién instalada, sin nada descargado**, para revisar bien cómo se descarga el contenido extra.
- «Mi kit» confunde: la app ya es el kit. Lo que se descarga es **conocimiento / extras** (propuesta: «Packs de conocimiento»).
- La **home** debe reflejar todo lo que la app ofrece y podrá ofrecer con los extras; «Tu preparación» ocupa demasiado.

### Siguiente (en este orden)

1. El dueño cambia la microSD (apagar → nueva → **almacenamiento portátil**, no interno) y enchufa el móvil de pruebas.
2. Preguntar si se devuelven fotos/música a la tarjeta nueva o se quedan solo en el PC.
3. 🔴 **Relieve**: descargar relieve «Mi zona» (8–15 MB, wifi) en Capas → Relieve y ver sombras + curvas.
4. Prueba 1.5: mapas en la SD. Luego Ajustes/Licencias a mano.
5. Pendrive: 1.6 (quitarlo a mitad de copia), 2.4 bibliotecas, 2.6 kit desde el PC (comprobar que es USB-C u OTG).
6. Arreglar los puntos 1–4 de arriba y hacer commit (con `smoke.sh`).
7. Resto de `docs/PRUEBA_MOVIL.md` e IA (`docs/ia/DISENO_IA.md` §6, instalar `offark-ia.apk` encima).

Datos del móvil: adb (número de serie fuera del repositorio), memoria interna al 88 % (6 GB libres),
una sola ranura microSD. adb en `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`
(no está en el PATH).

## Para probar en el móvil (lo siguiente)

| Qué | Dónde |
|---|---|
| APK normal (45,8 MB) | `..\pruebas\offark.apk` |
| APK «OffArk + IA» (50,2 MB) | `..\pruebas\offark-ia.apk` (se instala encima, sin perder datos) |
| Kit desde el PC (Windows) | `..\pruebas\OffArk-preparar-kit-windows-x64.zip` |
| Script de prueba | `tools\device\smoke.cmd` (instala, abre 19 pantallas, capturas en `..\pruebas\capturas\`) |
| Lista de comprobación | `docs\PRUEBA_MOVIL.md` (prioridad 1: primeros auxilios y mapas, ~70 min) |
| Lista de la IA | `docs\ia\DISENO_IA.md` §6 |

Móvil de pruebas: arm64 (su número de serie, fuera del repositorio). Nada de lo de abajo se ha
probado aún en un móvil real.

### Riesgos a mirar primero

| Riesgo | Qué comprobar |
|---|---|
| 🔴 Relieve | Que MapLibre dibuje las sombras de los montes (raster-dem WebP desde PMTiles local) |
| 🟡 Curvas | Que salgan bien y el mapa no vaya lento en gama baja |
| 🟡 IA | Tiempo hasta la primera palabra, RAM, calor, batería; «Parar» corta; sin botón en preguntas de salud; decidir si Qwen 0.5B se queda (en PC respondió pobre) |
| 🟡 Voz | Dictado sin conexión y «Escuchar» |
| 🟡 Necesitan algo más | Otro móvil (QR largos, recibir con pantalla apagada, mesh), pendrive OTG (bibliotecas, kit), cielo de noche (estrellas) |

## Hecho 19–20 nov

| Tarea | Resumen |
|---|---|
| Plan de noche (6/6) | Voz (F21), bibliotecas PDF/portada/ZIM partidos, QR múltiples (F6b), pizarra compartible + «Mis pizarras» + 99 pictogramas, mapa de estrellas (F31), prueba en móvil de pruebas (script + lista, tests mesh estables) |
| Francés y portugués | Pantallas, 164 guías (176 desde el 23 nov), 60 consejos, búsqueda, voz. FR de Francia, PT de Brasil. Revisión nativa pendiente en `docs/I18N_REVISION.md` (alta: 24 guías sanitarias por idioma) |
| Curvas de nivel (F5) | Relieve por zona (Mapterhorn: Copernicus GLO-30 + IGN), sombras + curvas calculadas en el móvil, en Capas → Relieve. 8–15 MB «Mi zona», 147 MB España peninsular |
| IA local (F19) | llama.cpp b12470 (MIT) en la variante «OffArk + IA» (build type `ia`, `assembleIa`). Responde solo desde las guías, nunca en salud. Pack aparte con tres niveles (Qwen2.5 0.5B / 1.5B, Qwen3 4B Instruct 2507, Apache-2.0); Gemma, Llama y Phi-4 mini opcionales |

## Pendiente

| Qué | Estado |
|---|---|
| Probar en el móvil de pruebas | En curso (ver «Retomar aquí» arriba) |
| Dudas médicas | Que las revise un profesional: `docs/medico/CONTRASTE_PRIMEROS_AUXILIOS.md` |
| Revisión nativa FR/PT | `docs/I18N_REVISION.md`; decidir si valen los documentos locales (carte Vitale, cartão do SUS…) |
| Menores | Asistente del PC no pregunta por el relieve (solo `--add maps_relief`); búsqueda en ZIM sin raíces en FR/PT |
| Más adelante (sin aprobar) | Mesh en móviles reales, F-Droid, Whisper para voz, estrellas «apuntar al cielo», pizarra por QR/mesh |
| Opcional | Borrar la carpeta de compilación de bergamot (fuera del repositorio) (~0,7 GB) si hace falta espacio |

## Reglas de trabajo

- Gradle con `--max-workers=2`, nunca emulador, máximo 2 agentes a la vez, `gradlew --stop` al acabar.
- Commits como `jmrgz <38158507+jmrgz@users.noreply.github.com>`, sin atribución a Claude.
- Nada de código GPL (libzim, kiwix, Xapian, Stellarium). No tocar `KitNetworkIsolationTest` sin el dueño.
- Informes: HTML autocontenido en local, nunca en claude.ai salvo que se pida.

**0.1.5 (rama `feat/0.1.5`, 20 dic 2026; no va a `main` hasta que la 0.1.4 esté en Play):** F79 (enlace a Archivos ya en la 0.1.4; Packs rehace su índice si la carpeta cambió fuera de la app; Compartir y Quitar en Documentos), progreso al comprobar las fuentes («Comprobando 12 de 46 · título»; una comprobación normal tarda ~10 s), plantas: solo la región del país del móvil y ya en Esencial, F69 aviso de tormenta con la app cerrada (sin probar en un móvil con barómetro: el de pruebas no tiene y el emulador se quedó «offline»). versionCode 7; AAB en `..\entrega-0.1.5\offark-0.1.5.aab` (misma firma). 812 pruebas.
