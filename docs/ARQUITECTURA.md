# Arquitectura y decisiones

## Principio rector

> **Escenario base: sin internet, sin PC y sin red eléctrica.** Solo móviles (cargados con batería solar, por ejemplo) y el pendrive.
> Todo flujo crítico (consultar, copiar mapas o contenido) debe poder hacerse **con el móvil y el pendrive (OTG) desde la propia app**.
> El PC (builder) y las descargas online sirven para **preparar antes**, nunca son la vía principal. Ahorro de batería por defecto.

## Decisiones tomadas (17 nov 2026)

| Tema | Decisión |
|---|---|
| Plataforma | Android nativo (Kotlin). iOS fuera de la v1 |
| Guía | **Nativa en la app**, empaquetada: funciona sin pendrive |
| Contenido extendido | En el pendrive (exFAT). ZIM de Kiwix para bibliotecas grandes |
| Fuente de contenido | Markdown + SVG por idioma → genera app y `guia.html` (PC) |
| Idiomas | Arquitectura multi-idioma (y RTL) desde el día 1. Contenido: **ES + EN** en v1 → **FR + PT** cuando se cierre el resto de mejoras → AR y comunidad después. La app empaqueta ES + EN; el resto como paquetes en el USB. Si falta una traducción, se muestra EN |
| Nombre | **OffArk** (pendiente revisar marcas en EUIPO/OEPM, clases 9 y 42) |
| Apps externas | v1 lanza Kiwix, OsmAnd y PocketPal; integración nativa más adelante |
| Mesh | Sin hardware extra: sneakernet (QR/pendrive) → Bitchat (BLE) → Reticulum (wifi). Meshtastic solo opcional |
| Monetización | Aparcada |
| Datos personales | Nunca en el repo: solo plantillas vacías |

## Decisiones tomadas (18 nov 2026)

| Tema | Decisión |
|---|---|
| Mensajería | **Nativa en OffArk**, no depender de apps externas: v1 mensajes por QR/papel; v2 chat Bluetooth móvil a móvil (intentar compatibilidad con Bitchat). Wifi local (Reticulum) más adelante; Meshtastic como mucho abrir su app |
| Formato de mensajes | **LXMF** (compatible con Sideband/Reticulum; mensajes "en papel" por QR) |
| Permiso INTERNET | **Sí, solo para "Preparar pendrive"** (hoy **"Preparar Mi kit"**, ya implementado; decidido 18 nov 2026, opción A: una sola app). Se usa únicamente cuando el usuario lo pide, con aviso visible; nunca en los flujos de emergencia. Sin analítica, anuncios ni conexiones en segundo plano. |
| Mula | **Cada móvil con OffArk** lleva mensajes cifrados de otros y los entrega al cruzarse por Bluetooth; el pendrive y el QR en papel como apoyo. Con cuota de espacio y caducidad |
| Código de terceros | **Nunca código GPL ajeno dentro de la app.** Interoperar implementando especificaciones públicas, no copiando código |
| iOS | Posible más adelante (Compose Multiplatform), quizá de pago; la app Android base, siempre gratis |
| Licencia | **Confirmada:** código **Apache-2.0**, guías y SVG **CC BY-SA 4.0** (LICENSE, LICENSE-content, NOTICE). Registro de marca OffArk: aparcado |
| Repo | Solo commits locales hasta nuevo aviso |
| Red mesh | Diseño en [DISENO_MESH.md](DISENO_MESH.md), decisiones DM1–DM9 aceptadas (18 nov): Bluetooth LE + protocolo propio OAM con LXMF dentro; se activa al entrar en Mensajes; acuses y contador activados; mula 5 MB |
| Distribución | **APK (en Mi kit y web) + F-Droid** primero; Google Play cuando la app esté madura |

## Mapas (18 nov 2026)

| Tema | Decisión |
|---|---|
| Motor | MapLibre (BSD) con teselas vectoriales OpenStreetMap en **PMTiles** (un archivo por zona) |
| Capas | Mundo básico (zoom bajo, pequeño) + país + zona con detalle |
| Almacén | **El pendrive**. El móvil lleva solo la zona actual y **copia zonas nuevas desde el USB en la propia app** |
| Preparación | **Vía principal: desde el móvil con wifi** ("Preparar Mi kit", antes "Preparar pendrive"; recorta la zona por rangos del mapa mundial, sin servidor propio). Alternativa: builder del PC |
| Perfiles del pendrive | Esencial y Completo (`catalog/manifest.yaml`; el antiguo Total se unió a Completo el 29 nov 2026). Los mapas van aparte: mundo básico + las zonas que se elijan (país, continente o el planeta entero) |
| Tamaño de la app | Aceptado hasta ~12 MB por el motor de mapas |
| Descargar mapa (con internet) | `tool:mapa?v=descargar`: "Mi zona actual" (radio) o **cualquier sitio del mundo** de una lista incluida en la app (`files/maps/places.json`, ~340 KB, de Natural Earth, dominio público; `tools/maps/make-places.mjs`): mundo, continentes, países, regiones, ciudades grandes, con nombre ES/EN, búsqueda sin tildes y lo más cercano primero. Tamaño "aprox." medido para cada sitio sobre el build de Protomaps (`tools/maps/measure-sizes.mjs`, `MapSizes`). El móvil recorta como máximo 80 M teselas (`KitSizes.PHONE_MAX_TILES`): las zonas enormes bajan con menos zoom (mundo hasta z12). Lo que no cabe en el móvil se manda a "Preparar Mi kit" con la zona ya añadida |
| Dónde se guardan las zonas | Memoria del móvil (`files/maps`) o **tarjeta SD** (carpeta propia de la app en el volumen extraíble, sin permisos). El índice `zones.json` vive siempre en la memoria del móvil y guarda el volumen de cada zona (`volume`; sin él = memoria del móvil). Una zona en una tarjeta que no está puesta se conserva y se marca, nunca se borra |
| Relieve (F5, 19 nov 2026) | Un archivo de relieve por zona (`<zona>-relieve_<fecha>.pmtiles`), recortado de `planet.pmtiles` de **Mapterhorn** (elevación WebP *terrarium*, datos abiertos con atribución) con el mismo motor de rangos que los mapas. Sombras con la capa `hillshade` de MapLibre; **curvas de nivel calculadas en el móvil** al dibujar (fuente `CustomGeometrySource`), sin guardar nada más. Opcional: casilla al descargar, "Añadir relieve" por zona, `maps_relief` en el kit, `make-maps.mjs --relief` |

## Descargas seguras de "Preparar Mi kit" (F37, 18 nov 2026)

Objetivo: que el kit sea fiable aunque una fuente oficial se mueva, desaparezca o sirva un fichero alterado.
Todo el código de red sigue solo en `org.offark.app.kit` (`KitNetworkIsolationTest`) y todo va por HTTPS.

| Pieza | Cómo |
|---|---|
| Orden de fuentes | Por fichero: **URL oficial → réplicas oficiales → fuentes alternativas** del catálogo (`alt`). Réplicas: las del `.meta4` de Kiwix en ese momento + el mapa `mirrors` del catálogo (por prefijo de URL: `ftp.fau.de`, `mirrors.dotsrc.org`, `ftp.nluug.nl` para Kiwix; `dumps.wikimedia.org` para los ZIM de Wikimedia; `mirrors.dotsrc.org` para f-droid.org). Los listados e índices también caen a las réplicas |
| Cuándo se pasa a la siguiente | 404/410/403, errores de red tras reintentos (3 por réplica, 7 en la última), tamaño distinto (réplica desfasada, sin reintentar), **SHA-256 que no cuadra** o **firma de APK que no cuadra**. Sin red del todo: pausa, no salta |
| Reanudar | Con `Range` en cada réplica: si el fichero tiene SHA-256 publicado, lo bajado de una copia se continúa en la siguiente (el hash final lo valida todo). Sin hash, nunca se mezclan bytes de dos copias |
| Integridad | SHA-256 oficial pedido **al descargar** (no fijado en el repo salvo Hugging Face): Kiwix `.meta4`/`.sha256` (solo en download.kiwix.org), GitHub `digest`, índice F-Droid. Sin hash publicado: **firma del APK fijada** en el catálogo (OsmAnd, Kiwix, Organic Maps, Briar). Mapas: se recortan en el móvil, sin hash previo (TLS + estructura PMTiles). Copia mala: se borra, se cuenta y se dice ("copia dañada o alterada descartada") |
| Registro en el kit | `offark-manifest.json` lleva el SHA-256 de cada fichero (lo comprueban las copias móvil↔móvil y USB→móvil sin red). Además `OffArk/.offark-sources.json` (oculto) guarda por fichero: hash, tamaño, URL de origen, qué lo avaló (`sha256`/`signer`/`tls`/`self`) y cuándo. Al reescribir el manifiesto se usa ese hash avalado antes que recalcular |
| Actualizaciones parciales | Al preparar con un kit existente: lo que ya está y es la versión actual queda **"Ya en tu kit"**; las versiones nuevas se marcan **"actualización"** y el botón dice **"Actualizar kit (X GB)"**. El fichero viejo se borra solo cuando el nuevo está completo, verificado y renombrado. Las zonas de mapa no se rehacen si tienen menos de 30 días respecto al build más reciente de Protomaps; si el build más reciente falla, se prueban los 2 anteriores |
| Catálogo firmado | Diseño pendiente de decisión (custodia de la clave): [DISENO_CATALOGO_FIRMADO.md](DISENO_CATALOGO_FIRMADO.md). Hoy el catálogo va dentro del APK (firmado con el APK) |

## Hoja de ruta

| Fase | Qué |
|---|---|
| 0 | Base del repo, manifest, taxonomía y formato de guías |
| 1 | App v1: guías rápidas nativas (ES + EN), sin pendrive |
| 2 | La app detecta el pendrive: bibliotecas, mapas, IA (lanzando apps externas) |
| 3 | Más contenido + builder (PC y desde la app) |
| 4 | Comunicar, nativo: QR/papel (LXMF) → Bluetooth móvil a móvil con mula → wifi local |
| 5 | Lector ZIM, mapas e IA nativos (sin libkiwix/libzim, que son GPL: lector propio a partir de la especificación ZIM, o seguir abriendo Kiwix). **Lector ZIM: fase B hecha** (ver abajo) |

## Lector ZIM propio (18 nov 2026, F44)

| Tema | Decisión |
|---|---|
| Código | **Sala limpia:** `org.offark.app.zim` escrito solo desde la especificación pública openZIM (wiki.openzim.org). Nada de libzim, kiwix-js, kiwix-android, java-libkiwix ni python-libzim (GPL) |
| Lectura | Lecturas posicionales (`FileChannel` sobre el descriptor del archivo, también por SAF desde el USB) con caché LRU de páginas de 32 KB y de 4 clústeres; nunca mmap ni el archivo entero. Todo offset del archivo se comprueba (archivo dañado = `ZimFormatException`) |
| Descompresión | zstd con **zstd-jni** (BSD-2-Clause, `.aar` con código nativo; mismas ABI que la app), xz con **xz-java** (0BSD, Java puro), zlib del sistema. bzip2 no |
| Búsqueda | Títulos por prefijo: búsqueda binaria en `X/listing/titleOrdered/v1` + caché normalizada (sin acentos) en `cache/zim/` para archivos de hasta 800 000 títulos. Texto completo (fase C): índice BM25 propio por pasajes, `<archivo>.zim.offark-idx` junto al ZIM (o en la app), atado a su UUID/tamaño/MD5; se construye en el móvil (servicio `dataSync`, con consentimiento, reanudable) o en el PC (`:composeApp:zimTextIndex`) |
| Visor | WebView sin red: responde **todas** las peticiones (el origen falso `b<id>.zim.offark.invalid` desde el ZIM; el resto, 403), `blockNetworkLoads`, sin Safe Browsing, sin JavaScript, sin acceso a archivos. Es el único WebView fuera de `org.offark.app.kit` (lo vigila `ZimOfflineTest`) |
| PDF | Vista de texto (lector PDF propio, `ZimPdfText.kt`). Las páginas como imágenes con `android.graphics.pdf.PdfRenderer` del sistema (`zim/ui/ZimPdfPages.android.kt`): se abren solas si el PDF no tiene texto (escaneado) y con «Ver páginas» si lo tiene. El PDF se copia del ZIM a `cache/zim/pdf/` a trozos de 1 MB (`ZimFile.copyContent`, hasta 512 MB; se guardan las 3 últimas copias); solo se dibujan las páginas en pantalla, del ancho de la pantalla, máx. 1440 px y 3 Mpx (12 MB) cada una, y se reciclan al salir. Zoom con dos dedos (hasta 4x) o doble toque. En el navegador (wasmJs) solo el texto |
| Kiwix | **Quitado** (24 nov 2026): nada manda a la app Kiwix. Los ZIM se siguen descargando de download.kiwix.org |

