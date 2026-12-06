# Diseño: fase 2, pendrive USB OTG

> Estado: propuesta, 17 nov 2026. Investigación con fuentes enlazadas.
> **[?]** = no verificado, hay que probarlo en un dispositivo real.

> **Implementado (17 nov 2026), pasos 2–6 del §8:** manifest + esquema (`catalog/offark-manifest.schema.json`),
> `builder/make-manifest.mjs`, pestaña Mi kit (antes "Pendrive") y enlaces `usb:` de las guías. Detalles en `builder/README.md`
> y `app/README.md` ("Mi kit tab"). Cambios respecto a §3: `signer_sha256` es una lista y `critical` es un
> campo de cada item. Probado en el emulador con una carpeta falsa en `Download/OffArk`: SAF, lectura del
> manifest, "Abrir Archivos" en `OffArk/apk`, copia al móvil, SHA-256, pendrive ausente y **reenvío del
> permiso SAF a otra app** (visor HTML del sistema). Sigue pendiente todo el §9 con hardware real, y el paso 7
> (variante `full` con `PackageInstaller`) y la comprobación de `signer_sha256` antes de instalar.

## 0. Resumen: lo que cambia los planes

| # | Hallazgo | Impacto |
|---|---|---|
| 1 | **Kiwix tiene dos variantes** desde la 3.12.0. Play Store `org.kiwix.kiwixmobile` **solo lee ZIM en sus carpetas reservadas** (`Android/media/org.kiwix.kiwixmobile/`). La versión completa `org.kiwix.kiwixmobile.standalone` (download.kiwix.org / IzzyOnDroid) abre ZIM desde cualquier sitio ([README](https://github.com/kiwix/kiwix-android)) | El `kiwix_apk` del pendrive debe ser la **standalone**. Lanzar con ese paquete primero |
| 2 | Kiwix declara `ACTION_VIEW` para `content://…/*.zim` (y `.zimaa` partidos) en su [manifest](https://github.com/kiwix/kiwix-android/blob/main/app/src/main/AndroidManifest.xml) | Podemos abrir un ZIM del USB con un `content://` + permiso de lectura. Leer ZIM grandes desde USB: probar el rendimiento [?] |
| 3 | **Organic Maps no importa mapas `.mwm`** por intent: solo marcadores y rutas (KML/KMZ/GPX/GeoJSON) ([manifest](https://github.com/organicmaps/organicmaps/blob/master/android/app/src/main/AndroidManifest.xml), [FAQ](https://organicmaps.app/faq/bookmarks/how-to-import/)). Copiarlos a mano a `Android/data/app.organicmaps/` ya no funciona en Android 11+ ([issue #1801](https://github.com/organicmaps/organicmaps/issues/1801)) | **Mapas offline del USB → OsmAnd.** Organic Maps solo vale si los mapas se descargaron antes de la crisis |
| 4 | **OsmAnd** acepta `ACTION_VIEW` con `content://` para `.obf`, `.obf.zip`, `.gpx`, `.kml`, `.kmz`, `.sqlitedb`, `.osf` ([manifest](https://github.com/osmandapp/OsmAnd/blob/master/OsmAnd/AndroidManifest.xml)). El import de `.obf` está documentado como tipo soportado ([docs](https://docs.osmand.net/docs/user/personal/import-export)) | Abrimos el `.obf` del USB con OsmAnd y él lo importa (lo copia a su almacenamiento [?]: hace falta espacio) |
| 5 | **PocketPal** (`com.pocketpalai`, MIT) **no tiene intent** para GGUF. "+ → archivo local" usa un selector y **copia** el modelo a su almacenamiento interno (`RNFS.copyFile` a `DocumentDirectoryPath/models/local`, ver [ModelsScreen.tsx](https://github.com/a-ghorbani/pocketpal-ai/blob/main/src/screens/ModelsScreen/ModelsScreen.tsx)) | Solo podemos lanzar la app y explicar los pasos. Avisar del espacio: 1–2 GB por modelo |
| 6 | **Verificación de desarrolladores de Android**: desde el 30 sep 2026 en Brasil, Indonesia, Singapur y Tailandia; **global en 2027**, en dispositivos certificados. Habrá un "advanced flow" para instalar apps no verificadas ([oficial](https://developer.android.com/developer-verification)) | Las APK del pendrive deben ser las **firmadas por sus autores**. Las firmadas por F-Droid pueden fallar en 2027 [?]. Riesgo para "instalar apps desde el USB" |
| 7 | exFAT: depende del fabricante. vold lo soporta desde 2018, pero hacen falta el driver del kernel **y** los binarios `fsck/mkfs.exfat`. Un Pixel 6 Pro con 12L **no** montaba exFAT, con 13 sí ([Esper](https://www.esper.io/blog/android-dessert-bites-27-exfat-on-pixel-532176849/)). Samsung tiene driver propio con licencia | Pendrive **exFAT** (ZIM > 4 GB) + comprobación en la app + plan B documentado |

## 1. Acceso al USB sin root (Android 8–16)

| Opción | Uso | Permisos | Veredicto |
|---|---|---|---|
| **SAF `ACTION_OPEN_DOCUMENT_TREE`** + `takePersistableUriPermission` | El usuario elige la carpeta `OffArk/` del pendrive una vez. La app lee el árbol con `DocumentsContract` | **ninguno** ([doc](https://developer.android.com/training/data-storage/shared/documents-files)) | ✅ **Elegida** |
| `StorageVolume.createOpenDocumentTreeIntent()` (API 29+) | El mismo selector, pero abre directamente en el volumen USB | ninguno | ✅ como atajo en 29+ [?] confirmar el nivel de API en la referencia |
| `StorageVolume.getDirectory()` (API 30+) + `java.io.File` | Ruta `/storage/XXXX-XXXX` | leer otros ficheros exigiría `MANAGE_EXTERNAL_STORAGE` (Play lo restringe) | ❌ |
| `UsbManager` + libusb/FAT propio (libaums) | Sin montar el volumen | permiso USB por diálogo | ❌ complejo, solo si el sistema no monta el exFAT |

Restricciones de Android 11+ en `OPEN_DOCUMENT_TREE`: no se puede elegir la raíz del almacenamiento interno, **la raíz de cada tarjeta SD que el fabricante considere "fiable"**, ni `Download` ([doc](https://developer.android.com/training/data-storage/shared/documents-files#grant-access-directory)). No está claro si un pendrive OTG cuenta como "fiable" [?]. **Solución:** todo el contenido va dentro de una carpeta `OffArk/` en la raíz y el usuario elige esa carpeta, no la raíz.

Detalles:
- Recorrer con `DocumentsContract.buildChildDocumentsUriUsingTree` + `ContentResolver.query`. **No** usar `DocumentFile.listFiles()` en árboles grandes (la doc avisa del rendimiento).
- No hace falta recorrer: el manifest (§3) lista las rutas y la app solo comprueba si existen.
- Al volver a conectar el **mismo** pendrive (mismo UUID de volumen) el permiso persistente debería seguir valiendo [?]. Comprobar con `contentResolver.persistedUriPermissions`. Si se formatea, cambia el UUID → pedir de nuevo.

### 1.1 Detectar conexión y desconexión

| API | Nivel | Nota |
|---|---|---|
| `StorageManager.registerStorageVolumeCallback` | 30+ | Avisa de `MEDIA_MOUNTED` / `UNMOUNTED` ([ref](https://developer.android.com/reference/android/os/storage/StorageManager#registerStorageVolumeCallback(java.util.concurrent.Executor,%20android.os.storage.StorageManager.StorageVolumeCallback))) |
| Receptor de `ACTION_MEDIA_MOUNTED` / `UNMOUNTED` / `EJECT` / `REMOVED` / `BAD_REMOVAL` | 26–29 (y todas) | Están en la lista de excepciones de broadcasts implícitos ([doc](https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions)). Registrarlo **en tiempo de ejecución**, solo con la app abierta |
| `getStorageVolumes()` + `getState()` | 24+ | Sondeo al volver a la app (`onResume`) |

Comportamiento: mientras haya algo abierto desde el USB y se desconecte, se muestra "Pendrive retirado" y se cierra lo que se estaba leyendo. **No** registrar receptores en el manifest (no queremos que la app arranque sola).

### 1.2 exFAT

| Situación | Qué hacer |
|---|---|
| El sistema monta exFAT (Samsung, la mayoría de Android 13+ con kernel GKI 5.10+) | Normal |
| No lo monta (algunos 12/12L, gamas bajas) [?] | La app detecta "no hay volumen USB montado aunque hay un dispositivo USB" → explica el plan B: un pendrive **FAT32** "esencial" (ficheros < 4 GB; Wikipedia ES sin imágenes, de 13,3 GB, no cabe en un solo fichero) |
| Formato | El builder formatea exFAT, cluster por defecto, etiqueta `OFFARK` |

Fuentes: [Android kernel FS support](https://source.android.com/docs/core/architecture/android-kernel-file-system-support) ("exFAT supported in kernel 5.10 and later"; desde Android 13 solo valen los FS de GKI).

## 2. Estructura del pendrive

```
/ (raíz exFAT, etiqueta OFFARK)
├── LEEME.txt                 instrucciones en texto plano (ES/EN), por si no hay app
├── guia.html                 guía para PC (ya existe en el plan)
└── OffArk/                   ← la carpeta que el usuario elige en el selector
    ├── offark-manifest.json  catálogo de este pendrive (§3)
    ├── zim/      *.zim
    ├── maps/     *.pmtiles (zonas del mapa) · <zona>-relieve_<fecha>.pmtiles (relieve, F5) · osmand/*.obf · gpx/*.gpx
    ├── ai/       *.gguf
    ├── apk/      *.apk
    ├── lang/     paquetes de idioma (fr, pt…)
    ├── translate/ modelos del traductor (es-en/, en-es/…; F22, Herramientas → Traducir)
    └── critical/ copia pequeña de lo imprescindible (§6)
```

## 3. Manifest del pendrive

- Nombre: `OffArk/offark-manifest.json`. **JSON**, no YAML: la app ya lee `index.json` con kotlinx.serialization, sin parser nuevo.
- Lo genera el builder a partir de `catalog/manifest.yaml` + lo que de verdad copió.

```json
{
  "format": 1,
  "generated": "2026-11-17T10:00:00Z",
  "builder": "offark-builder 0.3.0",
  "profile": "completo",
  "min_app_version": 2,
  "volume_label": "OFFARK",
  "items": [
    { "id": "wikipedia_es_med", "type": "zim", "lang": "es", "category": "primeros_auxilios",
      "path": "zim/wikipedia_es_medicine_maxi_2026-10.zim", "size": 504365056,
      "sha256": "…", "license": "CC-BY-SA-4.0", "open_with": ["org.kiwix.kiwixmobile.standalone", "org.kiwix.kiwixmobile"] },
    { "id": "maps_osmand_es", "type": "obf", "region": "ES", "path": "maps/osmand/Spain_europe_2.obf",
      "size": 0, "sha256": "…", "license": "ODbL-1.0", "open_with": ["net.osmand.plus", "net.osmand"] },
    { "id": "kiwix_apk", "type": "apk", "path": "apk/kiwix-standalone-3.x.apk",
      "package": "org.kiwix.kiwixmobile.standalone", "version_code": 0,
      "signer_sha256": "…", "size": 0, "sha256": "…" },
    { "id": "qwen25_1_5b", "type": "gguf", "path": "ai/qwen2.5-1.5b-instruct-q4_k_m.gguf",
      "size": 0, "license": "Apache-2.0", "open_with": ["com.pocketpalai"], "needs_copy": true }
  ],
  "critical": [ { "path": "critical/…", "sha256": "…", "size": 0 } ]
}
```

| Campo | Para qué |
|---|---|
| `format` / `min_app_version` | Compatibilidad hacia delante: si `format` es mayor que el conocido → "Actualiza OffArk (está en `apk/`)" |
| `size` | Mostrar tamaños y comprobar espacio antes de copiar |
| `sha256` | Verificación **opcional y bajo demanda**: hashear 13 GB desde USB tarda mucho |
| `open_with` | Paquetes en orden de preferencia |
| `signer_sha256` | Comprobar que la APK es la del autor (`PackageManager.getPackageArchiveInfo` + firmas) antes de ofrecer instalarla |
| `needs_copy` | Avisar de que la app de destino copiará el fichero a su almacenamiento |

## 4. Abrir contenido en otras apps

Patrón común:

```kotlin
val doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, docIdDe(path))
val i = Intent(Intent.ACTION_VIEW).setDataAndType(doc, mime)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    .setPackage(paquete)          // probar open_with en orden; si ninguno está instalado → ofrecer la APK
startActivity(i)
```

- **Visibilidad de paquetes (Android 11+)**: para saber si Kiwix u OsmAnd están instalados hay que declarar `<queries><package android:name="…"/></queries>` en el manifest. No es un permiso.
- Reenviar a otra app un permiso de URI que viene de un árbol SAF debería funcionar con `FLAG_GRANT_READ_URI_PERMISSION` [?]. Es la pieza más crítica: probarla lo primero.

| App | Paquete(s) | Abrir fichero del USB | Notas |
|---|---|---|---|
| **Kiwix** | `org.kiwix.kiwixmobile.standalone` (completa), `org.kiwix.kiwixmobile` (Play) | ✅ `ACTION_VIEW`, `content://…/x.zim`, mime `application/octet-stream` o `*/*` (filtros por `pathPattern` `.zim`). También hay `kiwix://search` y el esquema `zim:` | La variante Play puede negarse a abrir fuera de sus carpetas [?]. GPL-3 (solo lanzamos, sin enlazar: no nos afecta) |
| **OsmAnd** | `net.osmand` (Play, gratis), `net.osmand.plus` (OsmAnd+ / F-Droid) [?] confirmar los IDs en cada tienda | ✅ `.obf` / `.gpx` / `.kml` por `ACTION_VIEW` con `content://` | Importa: necesita espacio interno. GPX: abre la ruta |
| **Organic Maps** | `app.organicmaps` | ⚠️ solo GPX/KML/KMZ/GeoJSON (por mime type: `application/gpx+xml`, etc.). **No** `.mwm` | `geo:lat,lon` sí (también `geo.offline`) |
| **PocketPal AI** | `com.pocketpalai` | ❌ no hay intent | Lanzar con `getLaunchIntentForPackage` + instrucciones "+ → Añadir modelo local → elige `OffArk/ai/…`". Copia el GGUF |
| Briar | `org.briarproject.briar.android` [?] | — | Solo lanzar/instalar |

Para los GPX propios (F3) el mime es `application/gpx+xml`: sirve para las dos apps de mapas.

## 5. Instalar APKs desde el USB

| Opción | Permisos | Flujo | Veredicto |
|---|---|---|---|
| **A. Sin permiso**: la app enseña la carpeta y explica "Abre `OffArk/apk/` con la app Archivos y toca la APK" | ninguno | El usuario autoriza "Instalar apps desconocidas" **para la app Archivos** | ✅ **v1 de la fase 2**: cero permisos |
| B. `REQUEST_INSTALL_PACKAGES` + `PackageInstaller` (sesión, se copia el stream desde SAF) | `REQUEST_INSTALL_PACKAGES` (sin él no se puede instalar desde API 26 ([blog Android O](https://android-developers.googleblog.com/2017/08/making-it-safer-to-get-apps-on-android-o.html))) + interruptor "Instalar apps desconocidas" para OffArk (`canRequestPackageInstalls()` → `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`) | Botón "Instalar Kiwix" → diálogo del sistema | ✅ en una variante **fuera de Play** |
| C. `ACTION_VIEW` / `ACTION_INSTALL_PACKAGE` con la APK | igual que B | `ACTION_INSTALL_PACKAGE` está **obsoleto desde API 29** ("use PackageInstaller instead") | ❌ |

- **Google Play** solo permite `REQUEST_INSTALL_PACKAGES` para navegación web, mensajería con adjuntos, gestión/transferencia de archivos, MDM, copias de seguridad y migración de dispositivo ([política](https://support.google.com/googleplay/android-developer/answer/12085295)). Una "app de supervivencia" no encaja con claridad → **dos variantes** (`play` sin el permiso, `full` con él), igual que hace Kiwix.
- Verificación de desarrolladores (2027, global): la opción A también se ve afectada si la APK no viene de un desarrollador verificado [?]. Llevar las APK oficiales de cada autor y documentar el "advanced flow" cuando Google lo publique.
- Antes de instalar: comprobar `signer_sha256` y que `version_code` es mayor que la instalada.

## 6. Copiar lo crítico al móvil

| Qué | Destino | Por qué |
|---|---|---|
| Paquetes de idioma (FR/PT…) | `filesDir/lang/` | La app los usa sin pendrive |
| ZIM pequeños críticos (water, knots, post-disaster, medicina: ~1 GB en total) | **Para Kiwix**: con la standalone se pueden dejar donde estén. Con la de Play, en `Android/media/org.kiwix.kiwixmobile/` (no podemos escribir ahí sin permisos → que lo haga el usuario desde Kiwix) [?] | Que funcione si se pierde el pendrive |
| Mapas `.obf` | Los importa OsmAnd | — |
| Mi plan, contactos, GPX propios | `filesDir/` (cifrado en "Mi plan") | — |

Espacio:
- `StorageManager.getAllocatableBytes(StorageManager.UUID_DEFAULT)` (API 26+) da el máximo que podemos ocupar. Puede ser mayor que `File.usableSpace` porque el sistema borraría cachés ([ref](https://developer.android.com/reference/android/os/storage/StorageManager#getAllocatableBytes(java.util.UUID))).
- Si no alcanza: `ACTION_MANAGE_STORAGE` + `EXTRA_REQUESTED_BYTES` para que el usuario libere espacio.
- Reservar con `allocateBytes(fd, size)` antes de copiar. Copiar a `*.part`, comprobar el tamaño (y el hash si es pequeño) y renombrar al final.
- Copia en primer plano con barra de progreso y la pantalla encendida. Si son minutos, servicio `dataSync` [?] (Android 15 lo limita; ver [FGS types](https://developer.android.com/develop/background-work/services/fgs/service-types)).

## 7. Riesgos

| Riesgo | Prob. | Mitigación |
|---|---|---|
| El móvil no monta exFAT | media en gama baja | Detectarlo + pendrive FAT32 "esencial" + aviso en el builder |
| El móvil no da corriente OTG suficiente o no tiene OTG | baja-media | Lista de compatibilidad; pendrive USB-C de bajo consumo; LEEME.txt |
| Reenviar el permiso SAF a otra app no funciona | media [?] | Prueba de concepto **primero**. Plan B: copiar a `cacheDir` + `FileProvider` (solo ficheros pequeños) |
| Kiwix Play no abre ZIM externos | alta | Incluir y preferir la standalone |
| Organic Maps sin mapas | alta | OsmAnd como app principal de mapas offline |
| Instalar APKs bloqueado por la verificación de 2027 | media-alta | APK oficiales de cada autor; instrucciones del "advanced flow"; instalar **antes** de la crisis (checklist "prepara tu móvil") |
| Desconexión en mitad de una lectura o copia | media | Callbacks de volumen; copias atómicas `.part` |
| ZIM grandes lentos desde USB 2.0 | media | Recomendar USB 3 / USB-C; copiar al móvil los críticos |
| Manifest corrupto o de otra versión | baja | `format`, valores por defecto, "Contenido sin catálogo: navegar carpetas" |

## 8. Plan paso a paso

| Paso | Entregable | Prueba |
|---|---|---|
| 1 | **Prueba de concepto** en `androidMain`: elegir `OffArk/` con SAF, persistir, abrir un `.zim` en Kiwix standalone y un `.obf` en OsmAnd con `FLAG_GRANT_READ_URI_PERMISSION` | Samsung (12+), Pixel (14+), un Xiaomi o gama baja; exFAT y FAT32 |
| 2 | Esquema `offark-manifest.json` (kotlinx.serialization en `commonMain`) + generación en `builder/` desde `catalog/manifest.yaml` | Tests de parseo y versiones |
| 3 | `expect interface UsbLibrary` (wasm: carpeta simulada o `showDirectoryPicker` en Chrome [?]); `actual` Android con SAF y callbacks de volumen | — |
| 4 | Pantalla "Pendrive": estado (conectado/no), categorías, tamaños, "abrir con…". Activar los enlaces `usb:` de las guías (ahora deshabilitados) | Guía → enlace `usb:` → abre Kiwix |
| 5 | `<queries>` + detección de apps instaladas + "falta la app → instalar desde el pendrive" (opción A) | — |
| 6 | Copiar lo crítico con comprobación de espacio | Llenar el móvil; desconectar a mitad |
| 7 | Variante `full` con `PackageInstaller` (opción B) | Instalar las 5 APK del catálogo |
| 8 | Actualizar `catalog/manifest.yaml`: `kiwix_apk` = standalone; nota en `organicmaps_apk`; añadir `trailsense_apk` (opcional) | — |

## 9. Pendiente de verificar

- [ ] Reenviar el permiso de lectura de un árbol SAF (USB) a Kiwix/OsmAnd.
- [ ] Si un pendrive OTG cuenta como volumen "fiable" (¿se puede elegir la raíz en Android 11+?).
- [ ] Persistencia del permiso al desconectar y volver a conectar.
- [ ] Kiwix Play (`org.kiwix.kiwixmobile`) con `content://` del USB.
- [ ] Si OsmAnd copia el `.obf` o lo lee en su sitio.
- [ ] IDs exactos de OsmAnd (Play/F-Droid) y de Briar.
- [ ] Nivel de API de `StorageVolume.createOpenDocumentTreeIntent`.
- [ ] Efecto real de la verificación de desarrolladores de 2027 sobre la instalación desde la app Archivos.
