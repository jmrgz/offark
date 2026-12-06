# Diseño: red mesh automática (bloque 4 · F8, F9, F6f, F6g, F11)

> Estado: decisiones aceptadas (§10). **Núcleo M1 implementado** y **transporte Bluetooth LE, servicio, pantallas y versión de prueba implementados** (rama `feat/mesh-ble`, probado entre dos emuladores): ver [§12](#12-estado-de-la-implementación) y [§13](#13-bluetooth-servicio-y-pantallas-rama-featmesh-ble), que también recogen las desviaciones respecto a este texto. **Tablón (F11), responder (F6e) y compartir puntos (F5b/M2c) implementados** (rama `feat/tablon`): ver [§14](#14-tablón-responder-y-compartir-puntos-rama-feattablon).
> **[?]** = no verificado: hay que comprobarlo en un móvil real o en el código fuente.
> Parte de [ARQUITECTURA.md](ARQUITECTURA.md) (principio rector y decisiones del 18 nov), [DISENO_COMUNICACION.md](DISENO_COMUNICACION.md) (LXMF, Bitchat, Reticulum, licencias) y del código actual en `app/composeApp/src/commonMain/kotlin/org/offark/app/messages/`.

## Resumen: qué recomiendo y por qué

1. **Bluetooth LE como único transporte automático** (anuncio + escaneo filtrado + GATT). Funciona en todos los Android desde la 8, sin Play Services, sin wifi y con poco gasto. Wi-Fi Direct solo después, para envíos grandes con la pantalla encendida.
2. **Protocolo de enlace propio y pequeño ("OffArk Mesh", OAM v1)** que transporta **los mismos bytes LXMF** que ya usamos en papel. Clave: el mensaje "en papel" de LXMF es **idéntico byte a byte** al que guardan los nodos de propagación LXMF (`lxmf_data`), y nuestro `tid` ya es su `transient_id`. Seguimos siendo LXMF sin cargar con Reticulum ni Bitchat.
3. **Mula epidémica con límites**: cada móvil pasa a otro todo lo que este no tiene (sincronización con filtro GCS, 1 ida y vuelta), dentro de la cuota (5 MB), caducidad (90 días por defecto, SOS 3) y un máximo por encuentro.
4. **Acuse de entrega sin firma ni identidad**: el remitente esconde un secreto dentro del mensaje cifrado y pone su hash fuera. Solo el destinatario puede revelarlo; al verlo, las mulas borran su copia y el remitente ve ✅.
5. **Contador anónimo** de "en cuántos móviles está" con un bitmap de 16 bytes que se combina por OR (sin quién ni dónde).
6. **Privacidad**: enlace cifrado con Noise NN (un curioso con un escáner BLE no ve nada), IDs efímeros que rotan cada 15 min, el destinatario nunca se anuncia. Lo que sigue a la vista de una mula: el hash de destino LXMF (como hoy en el QR).
7. **Interop**: OffArk↔OffArk completo; Sideband/Columba por QR hoy y por BLE más adelante (`ble-reticulum`, especificación MIT); Bitchat y Meshtastic, no en v1.

> **Cómo funciona, en sencillo**
> Tu móvil emite en voz baja por Bluetooth "aquí hay un OffArk" y escucha a ratos. Cuando dos móviles con OffArk se cruzan (a menos de ~10–30 m), se conectan solos unos segundos, se dicen "esto es lo que tengo" de forma resumida y se pasan lo que le falta al otro. Los mensajes van cerrados con la llave del destinatario: quien los lleva no puede leerlos. Así un mensaje salta de bolsillo en bolsillo hasta que alguien se cruza con su destinatario. Cuando le llega, sale un "recibido" que viaja de vuelta igual, y los demás móviles borran su copia. Tú ves: 📤 creado → 🤝 lo lleva alguien → 🔁 está en unos N móviles → ✅ entregado. Gasta poca batería porque casi todo el tiempo el Bluetooth está dormido y el propio chip filtra los avisos. El QR en papel sigue escondido en Herramientas como plan B.

## 0. Hallazgos que deciden el diseño

| # | Hallazgo | Impacto |
|---|---|---|
| 1 | En LXMF, un mensaje propagado es `lxmf_data = destino (16) + encrypt(packed[16:])` y `transient_id = SHA-256(lxmf_data)`; el papel es `paper_packed = destino + encrypt(packed[16:])`: **mismo formato** ([LXMessage.py](https://github.com/markqvist/LXMF/blob/master/LXMF/LXMessage.py), métodos `pack` para `PROPAGATED` y `PAPER`) | Nuestros "llevados" (`CarriedItem`, `tid`) ya tienen el formato de un nodo de propagación. La mesh mueve esos bytes tal cual: compatibilidad LXMF gratis |
| 2 | Android, en `ScanManager` (AOSP main): con la pantalla apagada, **un escaneo sin filtro se para**; uno filtrado de una app no visible baja a `SCREEN_OFF` = ventana 512 ms cada 10 240 ms (5 %). `LOW_POWER` con pantalla encendida = 140/1400 ms (10 %) ([ScanManager.java](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/le_scan/ScanManager.java)) | **Escanear siempre con filtro por nuestro UUID** y dejar que el sistema haga el ciclo: no hacen falta temporizadores (que Doze retrasa) |
| 3 | FGS `connectedDevice`: basta con tener concedido `BLUETOOTH_CONNECT`/`SCAN`/`ADVERTISE`; sin límite de tiempo (a diferencia de `dataSync`, 6 h/día con target 15) y **sí** se puede iniciar desde `BOOT_COMPLETED` con target 15 ([tipos de FGS](https://developer.android.com/develop/background-work/services/fgs/service-types)) | Servicio en primer plano `connectedDevice` con notificación fija: única forma fiable de seguir con la pantalla apagada |
| 4 | Bitchat publica su formato binario en código **Unlicense**: cabecera v1 de 14 B (versión, tipo, TTL, timestamp 8 B, flags, longitud), IDs de 8 B, firma 64 B, zlib > 256 B; UUID de servicio `F47B5E2D-…-8E1D2C3A4B5C`; GCS con FPR 1 % y 400 B; ciclo BLE 5 s encendido / 10 s apagado; máx. 6 enlaces centrales ([BinaryProtocol.swift](https://github.com/permissionlesstech/bitchat/blob/main/localPackages/BitFoundation/Sources/BitFoundation/BinaryProtocol.swift), [BLEService.swift](https://github.com/permissionlesstech/bitchat/blob/main/bitchat/Services/BLE/BLEService.swift), [TransportConfig.swift](https://github.com/permissionlesstech/bitchat/blob/main/bitchat/Services/TransportConfig.swift), [GCSFilter.swift](https://github.com/permissionlesstech/bitchat/blob/main/bitchat/Sync/GCSFilter.swift)) | Interop a nivel de bytes **es posible sin tocar el Android GPL**, pero sus mensajes no son LXMF (Noise + formato propio) y el protocolo cambia a menudo. Copiamos ideas (GCS, spray, padding), no el protocolo |
| 5 | Bitchat lo admite: "Unlinkable presence is not a property this protocol currently provides"; su ID de par **no rota** ([WHITEPAPER §3](https://github.com/permissionlesstech/bitchat/blob/main/WHITEPAPER.md)) | En privacidad de presencia podemos hacerlo mejor con IDs efímeros |
| 6 | Hay una **especificación BLE para Reticulum** (`ble-reticulum`, MIT, v2.2): servicio `37145b00-442d-4a94-917f-8f42c5da28e3`, característica de identidad de 16 B, fragmentación; la usa **Columba** (MPL-2.0) ([BLE_PROTOCOL_v2.2.md](https://github.com/torlando-tech/ble-reticulum/blob/main/BLE_PROTOCOL_v2.2.md)) | Camino realista para hablar con Columba por BLE (fase posterior). Ojo: envía el hash de identidad en claro al conectar |
| 7 | Wi-Fi Direct sin diálogo: desde Android 10, `WifiP2pConfig.Builder.setNetworkName/setPassphrase` permite unirse a un grupo sin que el usuario acepte; Briar lo usa ([WifiP2pConfig.Builder](https://developer.android.com/reference/android/net/wifi/p2p/WifiP2pConfig.Builder), commit de Briar [public-mesh-testbed](https://code.briarproject.org/briar/public-mesh-testbed/-/commit/253ff24304cc0b2c0c0ea8f86bf1d21ae3aec734)) | Wi-Fi Direct automático es posible, pero gasta más y falla más; reservarlo para lotes grandes |
| 8 | iOS en segundo plano: los UUID anunciados van a un "overflow area" que **solo ve otro iPhone** que los busque; el escaneo se espacia y se agrupan detecciones ([Apple, Core Bluetooth background](https://developer.apple.com/library/archive/documentation/NetworkingInternetWeb/Conceptual/CoreBluetooth_concepts/CoreBluetoothBackgroundProcessingForIOSApps/PerformingTasksWhileYourAppIsInTheBackground.html)) | Un iPhone podría ser mula, pero Android↔iPhone en segundo plano será flojo [?] |

## 1. Transportes en Android sin hardware extra

| | **BLE (anuncio/escaneo + GATT)** | BLE L2CAP CoC | **Wi-Fi Direct** (P2P) | Wi-Fi Aware (NAN) | Bluetooth clásico (RFCOMM) | Google Nearby Connections |
|---|---|---|---|---|---|---|
| API mínima | 21 (periférico: según chip) | **29** (`createInsecureL2capChannel`) | 14; sin diálogo **29** | 26 | 5 | Play Services |
| Alcance real | 10–30 m interior, 50–100 m exterior [?] | igual que BLE | 50–100 m exterior [?] | parecido a wifi [?] | ~10–30 m | según medio |
| Velocidad útil | 5–100 KB/s según MTU, PHY y pareja de chips [?] | ~2–5× GATT [?] | 10–50 MB/s [?] | decenas de MB/s [?] | 50–200 KB/s [?] | elige el medio |
| Descubrimiento | ≤ 10 s con pantalla apagada (ventana cada 10,24 s, §0 #2) | — (usa BLE) | 5–30 s, mala en segundo plano [?] | segundos [?] | requiere "visible" con diálogo | segundos |
| Batería | **baja** (el chip filtra) | baja (solo al transferir) | alta mientras busca | media [?] | media | media-alta [?] |
| Pares a la vez | ~4–7 conexiones (Bitchat limita a 6) [?] | igual | 1 grupo, varios clientes | varios | ~7 | varios |
| Permisos 12+ | `BLUETOOTH_SCAN` (`neverForLocation`), `ADVERTISE`, `CONNECT` → diálogo "Dispositivos cercanos" | igual | `NEARBY_WIFI_DEVICES` (13+, `neverForLocation`), `ACCESS/CHANGE_WIFI_STATE`, **`INTERNET`** (sockets) | `NEARBY_WIFI_DEVICES` + `INTERNET` | `BLUETOOTH_CONNECT/SCAN` | los de la librería |
| Permisos 8–11 | `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION` (`maxSdkVersion=30`) y **ubicación activada** en muchos móviles ([permisos BT](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)) | — | `ACCESS_FINE_LOCATION` | `ACCESS_FINE_LOCATION` | ubicación | — |
| ¿Necesita INTERNET? | no | no | **sí** (abrir sockets) | sí | no | no (lo gestiona Play) |
| Disponibilidad | casi todos; algunos de gama baja no anuncian (solo central) | Android 10+ | casi todos | **parcial**: Pixel 2+, Samsung recientes; no hay cifra de cuota [?] ([AOSP](https://source.android.com/docs/core/connect/wifi-aware)) | todos | solo con GMS (no Huawei reciente, no móviles libres) |
| Veredicto | ✅ **base** | 🟡 v2, para lotes medianos | 🟡 fase posterior, lotes grandes y "compartir la app" (F36) | ❌ cobertura insuficiente | ❌ visibilidad pide diálogo y la MAC propia no es accesible | ❌ dependencia cerrada de Google; además no interopera con nadie |

Notas:
- `neverForLocation` en `BLUETOOTH_SCAN` filtra algunos beacons de los resultados, no nuestros anuncios ([doc](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)).
- En AOSP actual, un escaneo **filtrado** no exige tener la ubicación activada (`requiresLocationOn`); en 8–11 de fabricantes, sí puede [?] → probar.
- Con target ≥ 37 (Android 17), los sockets de red local pedirán `ACCESS_LOCAL_NETWORK` ([doc](https://developer.android.com/privacy-and-security/local-network-permission)); afectaría a Wi-Fi Direct [?], no a BLE.
- Anuncio BLE "legacy" = 31 B; un UUID de 128 bits ocupa 18. Cabe justo lo que necesitamos (§3.2). No usamos anuncios extendidos (BLE 5): la parte que escanea no siempre los soporta [?].

## 2. Funcionar en segundo plano (Android 8–16)

| Límite | Desde | Qué hace | Cómo lo esquivamos |
|---|---|---|---|
| Servicios en segundo plano | 8 | El sistema para servicios no visibles en ~1 min | **FGS `connectedDevice`** con notificación fija "Red mesh activa · N mensajes llevados" |
| Iniciar FGS desde segundo plano | 12 | `ForegroundServiceStartNotAllowedException` salvo exenciones ([restricciones](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)) | Arrancarlo al abrir la app o desde `BOOT_COMPLETED` (exención; con target 15 sigue permitido para `connectedDevice`) |
| Tipo de FGS obligatorio | 14 | Declarar tipo + `FOREGROUND_SERVICE_CONNECTED_DEVICE` y tener un permiso BT concedido ([tipos](https://developer.android.com/develop/background-work/services/fgs/service-types)) | Pedir "Dispositivos cercanos" antes de arrancar |
| Notificaciones | 13 | `POST_NOTIFICATIONS` es permiso de ejecución; sin él el FGS funciona pero la notificación no se ve | Pedirlo; si se niega, la mesh sigue |
| FGS descartable / parable | 13–14 | El usuario puede quitar la notificación y parar la app desde el gestor de tareas | Explicarlo; reanudar al abrir la app |
| Escaneo BLE con pantalla apagada | 8.1 | Escaneos **sin filtro** se paran; con filtro bajan a 5 % (§0 #2) | Siempre `ScanFilter` por nuestro UUID de servicio |
| Arranques de escaneo | 7 | > 5 arranques en 30 s → el sistema ignora en silencio ([Punch Through](https://punchthrough.com/android-ble-scan-errors/)) | Un escaneo continuo; reiniciarlo como mucho cada ~25 min (escaneos > 30 min pasan a "oportunistas" en algunas versiones [?]) |
| Doze / App Standby | 6 / 9 | Retrasa alarmas, trabajos y red; ignora wakelocks | El escaneo filtrado lo ejecuta el chip y nos despierta al ver un par; la interacción Doze ↔ FGS con callbacks GATT hay que medirla [?]. Ofrecer el ajuste "Sin restricciones de batería" (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`, sin permiso especial) |
| Matadores de los fabricantes | — | Xiaomi/HyperOS, Huawei/Honor, Samsung ("apps en suspensión"), OnePlus, Oppo/Realme matan FGS o cortan BT ([dontkillmyapp.com](https://dontkillmyapp.com)); en Huawei el escaneo deja de dar resultados ~1 min tras apagar la pantalla [?] ([informe AltBeacon](https://lightrun.com/answers/altbeacon-android-beacon-library-huawei-blocks-scans-when-screen-is-off)) | Pantalla de ayuda por fabricante (texto de dontkillmyapp, enlazado, no copiado), detectar si nos mataron (hueco en el registro) y avisar |

### Ciclo de trabajo y batería

| Modo | Cuándo | Anuncio | Escaneo | Conexiones |
|---|---|---|---|---|
| **Activo** | app abierta | continuo, `LOW_LATENCY` | continuo `BALANCED` | a cada par nuevo |
| **Normal** (por defecto) | FGS, pantalla apagada | continuo, `ADVERTISE_MODE_LOW_POWER` (~1 Hz) | continuo filtrado → el sistema lo deja en 512 ms / 10,24 s | solo si el resumen (§3.2) difiere; máx. 1 sesión por par cada 10 min |
| **Ahorro** | batería < 20 % o elegido | continuo, low power | 10 s cada 5 min (como Exposure Notification) | solo si el resumen difiere |
| Apagado | elegido | no | no | no (queda el QR) |

Estimación (a medir, §8): referencias reales:
- Exposure Notification (Google/Apple) escaneaba ~4 s cada ~5 min y anunciaba siempre ([spec BLE v1.2](https://www.blog.google/documents/62/Exposure_Notification_-_Bluetooth_Specification_v1.2.pdf), [arXiv 2005.10187](https://arxiv.org/pdf/2005.10187)); su gasto fue considerado despreciable [?].
- Nexus 5 (2014) escaneando sin parar: `LOW_POWER` ~5,8 %/h, `LOW_LATENCY` ~9,9 %/h ([Radius Networks](https://developer.radiusnetworks.com/2014/10/28/android-5.0-scanning.html)). En móviles modernos el filtrado va en el chip y es mucho menos [?].
- Escanear continuamente como servicio cuesta ~200 mW en móviles de la época de los estudios ([NSF](https://par.nsf.gov/servlets/purl/10127090)); anunciar es mucho más barato que escanear.

| Modo | Radio escuchando | Estimación propia [?] |
|---|---|---|
| Normal | 5 % del tiempo + ~1 anuncio/s + pocas conexiones de 2–5 s | **2–5 % de batería al día** |
| Ahorro | ~3 % del tiempo | **≤ 2 %/día** |
| Activo | 25–100 % | 2–5 %/h (como Bitchat abierto) |

Objetivo de aceptación: Normal ≤ 5 %/día en un Samsung A y un Xiaomi de gama media; si no, bajar a Ahorro por defecto.

## 3. Protocolo

### 3.1 Opciones evaluadas

| Opción | Interop | Licencia | Esfuerzo | Encaje | Veredicto |
|---|---|---|---|---|---|
| A. **Protocolo propio OAM** que lleva bytes LXMF | OffArk↔OffArk; LXMF intacto por dentro (QR, Sideband, nodos de propagación) | propio, Apache-2.0 | **M** | total: reutiliza `Lxmf.kt`, `CarriedItem`, cuota | ✅ **recomendado** |
| B. Protocolo Bitchat (desde Swift Unlicense + whitepaper) | con usuarios de Bitchat | libre (no tocar el Android GPL) | L (8–12 sem) | malo: identidad Noise propia, mensajes no LXMF, courier 16 KiB/24 h, 4–8 copias, protocolo en movimiento (v2, versiones cada pocos días) | 🟡 más tarde, solo canal público |
| C. Reticulum sobre `ble-reticulum` + LXMF | con Columba por BLE | spec MIT; implementación propia o `reticulum-kt` (MPL-2.0, "casi todo generado por IA") | L (8–12 sem + auditoría) | medio: hay que implementar transporte RNS (anuncios, rutas, links) | 🟡 fase de interop (§6) |
| D. Nearby Connections | ninguna | propietario (Play Services) | S | rompe "sin Play Services" | ❌ |

### 3.2 Capa de enlace OAM v1 (BLE)

**Descubrimiento**

| Paquete | Contenido | Bytes |
|---|---|---|
| Anuncio | Flags (3) + lista completa de UUID 128 bits = UUID de servicio OAM (18) | 21 / 31 |
| Respuesta de escaneo | Service Data con el UUID OAM: `ver/flags` (1) + **ID efímero** (8, aleatorio) + **resumen** (4) | 31 / 31 |

- **UUID de servicio**: uno propio (UUID v4 aleatorio, se fija al implementar). No el de Bitchat ni el de Reticulum.
- **ID efímero**: aleatorio, no derivado de la identidad; rota cada **15 min** a la vez que se reinicia el anuncio (y con él la MAC aleatoria) [?].
- **Resumen**: 4 primeros bytes de SHA-256 del conjunto ordenado de IDs que tengo (mensajes, acuses, avisos). Si coincide con el del par visto hace poco, no conectamos (ahorra batería entre móviles de la misma familia).
- Quién conecta: el del ID efímero menor hace de central → una sola conexión por pareja.

**Conexión y cifrado del enlace**

| Paso | Detalle |
|---|---|
| GATT | Servicio OAM; característica `rx` (write without response), `tx` (notify), `psm` (read, opcional para L2CAP). MTU pedido 517; tramas de longitud fija por MTU con fragmentación propia (tipo 1 B + longitud varint) |
| Handshake | **Noise `NN_25519_ChaChaPoly_SHA256`** ([spec Noise](https://noiseprotocol.org/noise.html), dominio público): 2 mensajes, claves efímeras, sin identidades. Bouncy Castle ya da X25519 y ChaCha20-Poly1305 |
| Por qué NN y no XX | Las cargas ya van cifradas extremo a extremo (LXMF). El enlace solo debe ocultar metadatos a un escucha pasivo y **no** revelar quién eres al par. Un atacante activo (MITM) aprende lo mismo que cualquier par: nada nuevo |
| Presupuesto | Normal: 30 s y 256 KB por sentido; Activo: sin tope práctico. Luego se cierra |

**Mensajes de sesión** (dentro de Noise)

| Tipo | Contenido |
|---|---|
| `HELLO` | versión, capacidades (L2CAP, Wi-Fi Direct, tablón, sellos), nº de elementos, máximo que acepto |
| `FILTER` | GCS de mis IDs (§3.3), más recientes primero |
| `ITEM` | un sobre (§3.4) |
| `DONE` | fin; ambos cierran |
| `SKETCHES`, `FIN`, `ERROR` | añadidos al implementar (§12): contadores de lo que ambos tenemos, "me llegó todo lo tuyo", error cifrado |

### 3.3 Sincronización: "¿qué tienes que yo no tenga?"

| Técnica | Tamaño para 5 000 IDs | Rondas | Complejidad | Nota |
|---|---|---|---|---|
| Lista de IDs (8 B) | 40 KB | 1 | trivial | demasiado por BLE en cada encuentro |
| Bloom (1 % FP) | ~6 KB | 1 | baja | — |
| **GCS / Golomb-Rice** (P = 10, FP ≈ 0,1 %) | **~7,5 KB**; con P = 7 (1 %) ~5,6 KB | 1 | baja | lo usa Bitchat (400 B, 1 %, ventana 6 h) |
| IBLT | ~ 1,5·d celdas (d = diferencias) | 1–2 | media; falla si d se estima mal | — |
| Negentropy (rangos, NIP-77) | ~ d·log n | 2–4 | media | MIT ([hoytech/negentropy](https://github.com/hoytech/negentropy)); ideal con 50 000+ elementos |

Recomendación: **GCS con sal por sesión** (la sal = hash del handshake Noise; cada elemento se mapea con `SHA-256(sal ‖ id)[0:8]`). Los falsos positivos cambian en cada encuentro, así que un mensaje "tapado" una vez pasa en el siguiente. Con la cuota de 2 MB (~5 000 mensajes) el filtro cabe en < 8 KB (< 1 s por BLE). Si la cuota sube a 20 MB, pasar a Negentropy.

Orden de envío de lo que falta: 1) mis mensajes propios, 2) acuses, 3) los que están en **menos móviles** (contador §4), 4) más nuevos. Así lo raro se reparte primero.

### 3.4 El sobre (lo que viaja y guarda la mula)

| Campo | Bytes | Mutable | Detalle |
|---|---|---|---|
| `type` | 1 | no | 1 = mensaje LXMF · 2 = acuse · 3 = aviso del tablón |
| `flags` | 1 | no | hay acuse, hay sello, hay contador |
| `created_day` | 2 | no | días desde 2020-01-01 (grano grueso: no da la hora) |
| `ttl_days` | 1 | no | ≤ 90; por defecto 14, SOS 3 (los valores actuales de `Messages.kt`) |
| `hops` | 1 | **sí** | +1 por salto; descartar > 32 |
| `ack_hash` | 16 | no | opcional, §4 |
| `sketch` | 16 | **sí** | opcional, contador anónimo §4 |
| `stamp` | 32 | no | opcional, sello de trabajo LXMF (§3.6) |
| `len` + `lxmf_data` | 2 + ≤ 2 210 | no | **bytes LXMF "papel"/propagado intactos**; ≤ `Lxmf.PAPER_MAX` → todo mensaje de la mesh cabe en un QR |

✅ Implementado en `mesh/Envelope.kt` (orden de los campos: el de la tabla; `ack_hash`, `sketch` y `stamp` solo si su bit de `flags` está puesto). Sobrecarga medida: 8 B sin opcionales, **40 B** con acuse y contador.

- **ID** = `transient_id` = SHA-256(`lxmf_data`): el mismo que LXMF y que el `tid` actual. Deduplicación por ID.
- Caduca en `created_day + ttl_days` (la mula rechaza fechas > hoy + 1). Corrige un fallo del modelo actual: hoy `CARRY_MAX_AGE` cuenta desde que **yo** lo recibí, así que una cadena de mulas podría llevarlo para siempre.
- Llegado por QR (sin sobre): se crea uno con `created_day` = hoy, `ttl_days` = 14.
- Migración: `CarriedItem` pasa de guardar el URI base64 a bytes + campos del sobre; la cuota cuenta bytes reales.

### 3.5 Encaminamiento de la mula

| Esquema | Entrega | Coste | Para nosotros |
|---|---|---|---|
| **Epidémico** ([Vahdat y Becker 2000](http://issg.cs.duke.edu/epidemic/epidemic.pdf)) | máxima con contactos escasos | copias en todos | ✅ con cuota, caducidad y acuses que purgan |
| Spray-and-wait ([Spyropoulos et al. 2005](https://dl.acm.org/doi/10.1145/1080139.1080143)) | buena con L copias | bajo | 🟡 si un día la mula se llena; Bitchat usa 4 → 8 |
| PRoPHET ([RFC 6693](https://www.rfc-editor.org/rfc/rfc6693)) | buena con rutinas repetidas | necesita saber quién ve a quién | ❌ obliga a anunciar identidades: choca con la privacidad |

Mensajes pequeños (~300–500 B) y cuota de 2 MB → **epidémico con límites**. Desalojo cuando falta sitio: caducados → con acuse visto → más extendidos (contador alto) → más antiguos → sin sello.

### 3.6 Antispam y DoS

| Medida | Detalle |
|---|---|
| Validar forma | tamaño mínimo (16 + 32 + 16 + 16 + 32 B), cifrado múltiplo de 16, ≤ 2 210 B, fechas razonables |
| Límites por encuentro | ≤ 500 elementos y ≤ 256 KB aceptados por sesión; 1 sesión por ID efímero cada 10 min; máx. 4 enlaces a la vez |
| Cuota | 2 MB (1/2/5/20) + 10 % aparte para acuses; los míos propios no cuentan |
| Sello de trabajo | Reutilizar el **sello de propagación LXMF** (prueba de trabajo sobre `transient_id`, `WORKBLOCK_EXPAND_ROUNDS_PN = 1000`) con coste bajo; v1: opcional y solo da prioridad al desalojar; obligatorio en el tablón. Medir cuánto tarda en un móvil de gama baja [?] |
| ¿Solo firmados? | Una mula **no puede** verificar firmas de mensajes privados (remitente cifrado). Sí en el tablón (§5) |
| Sybil / inundación | Sin defensa completa posible offline: la cuota y el orden de desalojo acotan el daño a "se pierden mensajes viejos" |

### 3.7 Privacidad de metadatos

| Quién | Qué ve | Qué no ve |
|---|---|---|
| Escucha BLE pasivo | que hay un OffArk cerca (UUID fijo: la app es reconocible), ID efímero (rota 15 min), resumen de 4 B | contenido, destinos, quién habla con quién (Noise NN) |
| Un par / mula | hash de destino LXMF (16 B, **estable**) de cada mensaje que lleva, día de creación, saltos, contador aproximado | remitente, texto, tipo (SOS o no), quién es el destinatario si no lo tiene como contacto |
| Quien conoce tu `lxma://` | que alguien te escribe y, por el momento en que aparece el acuse, cuándo/dónde más o menos lo recibiste | qué dice |
| El destinatario al recibir | nada se anuncia: descifra en silencio | — |

Mejora futura (opción "destino oculto"): quitar los 16 B de destino del sobre y que cada móvil pruebe a descifrar todo lo nuevo (1 X25519 + HMAC por mensaje, ~0,1–0,2 ms [?]; 5 000 → < 1 s). Rompe la compatibilidad directa con nodos de propagación LXMF, por eso no en v1. Alternativa de Bitchat: etiqueta de destinatario HMAC rotando cada día.

## 4. Acuses de entrega y estado de propagación (F6f, F6g)

| Pieza | Cómo | Privacidad |
|---|---|---|
| Secreto de acuse | El remitente genera `ack_secret` (16 B) y lo mete **dentro** del LXMF cifrado (`FIELD_CUSTOM_META`, clave `ack`; Sideband lo ignora). Fuera, en el sobre, va `ack_hash = SHA-256(ack_secret)[0:16]` | Nadie más puede fabricar el acuse |
| Acuse (sobre tipo 2) | Al abrir el mensaje, el destinatario emite `transient_id (32) + ack_secret (16) + caducidad (2)` = 50 B, que se propaga como cualquier elemento. *Implementado: la caducidad va en la cabecera común del sobre (`created_day` + `ttl_days` del mensaje), así que el cuerpo son 48 B y el acuse ocupa **56 B** en el cable* | No lleva identidad ni firma |
| Purga | Cada mula que tenga el mensaje comprueba el hash → borra la copia y guarda el acuse hasta la caducidad | — |
| ✅ para el remitente | Reconoce su propio secreto → "Entregado" + notificación local | — |
| 🤝 "lo lleva alguien" | Automático: nº de pares distintos a los que **yo** se lo pasé | local |
| 🔁 "en unos N móviles" | `sketch` de 128 bits: cada mula pone a 1 el bit `H(secreto_del_móvil ‖ transient_id) mod 128`; se combina con OR; estimación por conteo lineal `N ≈ −128·ln(ceros/128)` (útil hasta ~200) | Bit distinto por mensaje: no enlaza mensajes ni dice quién ni dónde |
| Desactivar | Remitente: "sin acuse" (no se pone `ack_hash`). Mula: "no contar" (no marca bit) | — |

Riesgo residual: una mula maliciosa puede reenvolver un mensaje con otro `ack_hash` y luego "acusarlo" para que lo borren los que reciban **esa** copia; las demás copias siguen. Equivale a tirar el mensaje, que una mula siempre puede hacer.

Estados en la UI (sustituyen al botón manual de v1, que queda para el QR): 📤 creado → 🤝 en manos de N → 🔁 visto en ~N móviles → ✅ entregado · ⌛ caducado.

## 5. Tablón y grupos (F11)

> ✅ Tablón implementado con cambios respecto a esta tabla: ver [§14](#14-tablón-responder-y-compartir-puntos-rama-feattablon). Los grupos siguen pendientes.

| Tema | Diseño |
|---|---|
| Aviso público | Sobre tipo 3: LXMF **firmado, sin cifrar**, con la clave pública del firmante (64 B) para que cualquiera verifique; destino = dirección bien conocida `tablon` (+ categoría: agua, refugio, médico, peligro) |
| Ámbito | Opcional: zona gruesa (geohash de 4 caracteres, ~20 km) para no llenar la mula de avisos lejanos |
| Caducidad | Obligatoria, ≤ 7 días |
| Antispam | Las mulas **verifican la firma** antes de llevarlo; sello de trabajo obligatorio; ≤ 1 KB; ≤ 3 avisos vivos por firmante en cada móvil; cuota propia (p. ej. 256 KB) |
| Confianza en la UI | "De un contacto verificado" / "Desconocido" + nº de firmas de apoyo de contactos [?] |
| Grupo familiar | v1: **una copia por miembro** (10 personas × ~400 B = 4 KB, sin cripto nueva). v2: clave de grupo (destino `GROUP` de LXMF, compatibilidad con Sideband [?]) |

## 6. Matriz de interoperabilidad

| Con | Hoy (QR) | Por la mesh | Coste | Recomendación |
|---|---|---|---|---|
| OffArk ↔ OffArk | ✅ | ✅ OAM v1 | M | v1 |
| **Sideband, MeshChat, NomadNet (Reticulum por wifi)** — 21 nov 2026 | ✅ `lxm://`, `lxma://` | ✅ **AutoInterface** (misma wifi o punto de acceso, sin internet ni hardware): anuncios, mensajes de un paquete (OPPORTUNISTIC) y por **link** (DIRECT, el de Sideband por defecto), acuses en los dos sentidos. Comprobado contra RNS 1.6.1 + LXMF 1.3.1 (`RnsInteropTest`, tools/rns). Falta: mensajes grandes por «Resource», sellos LXMF si el destinatario los exige, probar con Sideband real en dos móviles | hecho | `org.offark.app.rns` |
| Sideband / Columba (LXMF) por Bluetooth | ✅ `lxm://`, `lxma://` (falta probar, F6c) | Columba habla `ble-reticulum` (MIT): hay que implementar enlace BLE + paquetes RNS + entrega LXMF; o Wi-Fi local con AutoInterface (ya tendremos `INTERNET`) | L (8–12 sem) | Fase 5; es la interop natural porque el formato ya es LXMF |
| Nodos de propagación LXMF | — | Formato de almacén idéntico (§0 #1); subir/bajar por red cuando haya wifi | M sobre lo anterior | con F9 |
| Bitchat (iOS/Android) | ❌ | Bytes conocidos (Swift Unlicense); privados exigen Noise XX/X + identidad Bitchat; canal público es más fácil | L; protocolo cambia a menudo | Solo canal público, si hay demanda |
| Meshtastic | ❌ | No (radio LoRa; protobufs GPL-3) | — | Botón "Abrir Meshtastic" + compartir texto |

## 7. iOS más adelante

| Punto | Situación |
|---|---|
| Primer plano | Igual que Android: central + periférico, GATT y L2CAP (iOS 11+) |
| Segundo plano | Modos `bluetooth-central`/`bluetooth-peripheral`; UUID en "overflow" (solo iPhone↔iPhone), escaneo espaciado, detecciones agrupadas; ~10 s por despertar; restauración de estado ([Apple](https://developer.apple.com/library/archive/documentation/NetworkingInternetWeb/Conceptual/CoreBluetooth_concepts/CoreBluetoothBackgroundProcessingForIOSApps/PerformingTasksWhileYourAppIsInTheBackground.html)) |
| Android → iPhone dormido | Android no ve el UUID en "overflow" [?]; solo funciona si ya había conexión o la app está abierta |
| Conclusión | Un iPhone puede ser mula útil **con la app abierta** y algo en segundo plano. Diseñar OAM sin nada exclusivo de Android: GATT como base, L2CAP opcional, sin anuncios extendidos |

## 8. Plan por fases

| Fase | Entregable | Esfuerzo | Permisos nuevos |
|---|---|---|---|
| M0 | **Prueba de concepto** en 2–3 móviles (checklist para hacerla con la familia: [PRUEBA_MESH.md](PRUEBA_MESH.md)): anuncio + escaneo filtrado + GATT doble rol + FGS; medir descubrimiento, velocidad, batería 24 h | S (1 sem) | BLE + FGS |
| M1 | OAM v1: Noise NN, `HELLO/FILTER/ITEM`, sobre, migración de `CarriedItem`, modos Activo/Normal/Ahorro/Apagado, permisos con explicación, tarjeta "Mensajes · red mesh" en la home, QR pasa a plan B | M (3–4 sem) | `BLUETOOTH_*`, `FOREGROUND_SERVICE(_CONNECTED_DEVICE)`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` |
| M2 | Acuses + purga (F6f), estados y contador (F6g), notificaciones, orden de envío y desalojo | M (2–3 sem) | — |
| M3 | Tablón (F11), sellos de trabajo, límites antispam | M (2 sem) | — |
| M4 | L2CAP CoC para lotes medianos; Wi-Fi Direct para lotes grandes y "compartir la app" (F36) | M (2–3 sem) | `NEARBY_WIFI_DEVICES`, `ACCESS/CHANGE_WIFI_STATE`, `INTERNET` (ya decidido) |
| M5 | Interop Columba (`ble-reticulum` + RNS) **o** canal público Bitchat | L (8–12 sem) | — |
| M6 | Revisión externa de la cripto (Noise NN + LXMF + acuses) antes de publicar | — | — |
| iOS | Mismo protocolo en Compose Multiplatform | L | — |

### Pruebas en móviles reales

| Qué | Móviles |
|---|---|
| Matriz mínima (6) | Pixel (referencia), Samsung serie A (One UI), Xiaomi/Redmi (HyperOS), Honor/Huawei (sin GMS), Motorola o Realme de gama baja con Android 8–10 (reglas de ubicación), uno con Android 16 |
| Escenarios | 2 móviles en el bolsillo con pantalla apagada 8 h; cadena A → B → C (B camina y se cruza con C 1 h después); 10+ móviles juntos (límite de conexiones, refugio); 24 h de batería con la mesh en Normal frente a apagada; reinicio del móvil; app parada por el fabricante; 500 mensajes en la mula (tiempo de sincronización) |
| Métricas | tiempo hasta descubrir, % encuentros con sincronización completa, KB/s, % batería/día, mensajes entregados/creados |

## 9. Riesgos

| Riesgo | Prob. | Impacto | Mitigación |
|---|---|---|---|
| **Android/fabricantes cortan la mesh en el bolsillo** | alta | los mensajes no avanzan | FGS `connectedDevice`, escaneo filtrado, guía por fabricante, detectar cortes y avisar; medir en M0 antes de seguir |
| **Pocos móviles con OffArk** (la mula necesita densidad) | alta | entrega lenta o nula | Mula epidémica, 90 días, QR como plan B, "compartir la app" sin internet (F36), interop LXMF |
| **Batería**: el usuario la apaga | media | red más pobre | Modos, objetivo ≤ 5 %/día, mostrar el gasto real |
| Spam / inundación | media | se pierden mensajes viejos | Límites por encuentro, cuotas, sellos, desalojo |
| Metadatos (hash de destino estable, app reconocible por su UUID) | media | se infiere quién recibe | Explicarlo; "destino oculto" en el futuro; no prometer anonimato |
| Error en nuestra cripto (Noise, acuses) | media | fuga o mensajes borrados | Vectores de prueba, revisión externa (M6) |
| Política de Play con tipos de FGS (`connectedDevice` frente a `remoteMessaging`) | media | rechazo en tienda | Justificarlo en Play Console; canal APK/F-Droid sin ese problema [?] |
| Cambios de Android (p. ej. `ACCESS_LOCAL_NETWORK` en 17) | media | Wi-Fi Direct | BLE no depende de ello |

## 10. Decisiones para el propietario

> **Decidido el 18 nov 2026: todas según la recomendación.** DM1 OAM · DM2 al entrar en Mensajes, con explicación · DM3 Normal si M0 da ≤ 5 %/día · DM4 acuses y contador activados con interruptor · DM5 destino visible en v1 · DM6 cuota 5 MB (aplicada) · DM7 Columba · DM8 Wi-Fi Direct en M4 · DM9 **APK + F-Droid primero, Google Play cuando esté madura**.
> Prueba M0 en móviles reales: el propietario no tiene 2 Android; se hará **con móviles de la familia** cuando coincidan. Mientras, desarrollo con **dos emuladores** (Bluetooth virtual entre emuladores, API 33+) [?].

| # | Decisión | Opciones | Recomendación |
|---|---|---|---|
| DM1 | Protocolo de la mesh v1 | **OAM propio con LXMF dentro** / Bitchat / Reticulum BLE | OAM: el más pequeño, privado y compatible con lo ya hecho |
| DM2 | Mesh activada por defecto | sí, al instalar / **al entrar en Mensajes, con explicación** / solo manual | Al entrar en Mensajes: pide permisos y deja una notificación fija |
| DM3 | Modo por defecto | **Normal** / Ahorro | Normal si M0 da ≤ 5 %/día; si no, Ahorro |
| DM4 | Acuses y contador activos por defecto | **sí, con interruptor** / no | Sí: es lo que pidió el propietario (que no parezca "muerto") |
| DM5 | Destino visible (LXMF) u oculto | **visible en v1** / oculto | Visible ahora, oculto como opción más adelante |
| DM6 | Cuota de la mula con mesh | 2 MB / **5 MB** | Subir a 5 MB por defecto: ~12 000 mensajes, filtro < 20 KB |
| DM7 | Siguiente interop tras v1 | **Columba (LXMF)** / Bitchat | Columba: mismo formato de mensaje |
| DM8 | Wi-Fi Direct | M4 / descartar | M4, unido a "compartir la app" (F36) |
| DM9 | Canal de distribución (Play / F-Droid / APK) | — | Influye en el tipo de FGS y en pedir "sin restricciones de batería" |

## 11. Pendiente de verificar

- [ ] Batería real por modo en la matriz de §8 (es la incógnita principal).
- [ ] Doze + FGS `connectedDevice`: ¿llegan los callbacks de escaneo y GATT con la pantalla apagada horas?
- [ ] Reinicio del anuncio para rotar ID y MAC a la vez; MAC aleatoria por `AdvertisingSet`.
- [ ] Velocidad GATT entre fabricantes (MTU 517, PHY 2M) y límite real de conexiones simultáneas.
- [ ] Escaneo filtrado sin ubicación activada en Android 8–11 de fabricantes.
- [ ] Coste de un sello de propagación LXMF de coste 8–12 en gama baja.
- [ ] Si los escaneos de > 30 min siguen pasando a oportunistas en Android 14–16.
- [ ] Android ve o no un iPhone en segundo plano.
- [ ] Campo `GROUP` de LXMF en Sideband para grupos familiares.

## 12. Estado de la implementación

> Núcleo **M1** (y la lógica de **M2**), rama `feat/mesh-core`, nov 2026. Paquete `org.offark.app.mesh` en `commonMain` (cripto `expect`/`actual`: Android con Bouncy Castle, la vista web sin mesh), puente con los mensajes en `messages/MessagesMesh.kt`. **Sin Bluetooth, sin FGS, sin permisos nuevos y sin cambios de pantallas.** Sin dependencias nuevas.

| Pieza | Dónde | Estado |
|---|---|---|
| Sobre (§3.4), con fecha y días de vida del remitente | `Envelope.kt` | ✅ decodificador estricto (tipo, flags, tamaños, sin bytes de más); el tablón (tipo 3) se rechaza en v1 |
| Sincronización GCS con sal por sesión (§3.3) | `Gcs.kt` | ✅ P = 10. Medido: **5 000 IDs → 7 244 B**, 12 000 → 17 379 B, FP **0,11 %** (200 000 pruebas); con P = 7, 5 370 B |
| Noise `NN_25519_ChaChaPoly_SHA256` (§3.2) | `Noise.kt`, `MeshCrypto` | ✅ escrito desde la especificación (rev. 34); pasa los vectores de **cacophony** (incl. hash del handshake) y de **snow** |
| Tramas y fragmentación (§3.2) | `Framing.kt` | ✅ registros `tipo + varint + cuerpo` cortados al tamaño del enlace; probado con MTU 23, 185, 244 y 512 |
| Sesión OAM v1 (§3.2) | `OamSession.kt`, `OamLink.kt` | ✅ máquina de estados sin E/S + conductor con corrutinas sobre una "tubería" abstracta; negociación de versión, presupuestos por encuentro, tiempos máximos, errores |
| IDs efímeros (15 min) y anuncio de 13 B con resumen (§3.2, §3.7) | `EphemeralId.kt` | ✅ |
| Mula epidémica, cuota, desalojo (§3.5) y límites (§3.6) | `MuleBox.kt`, `PeerGate` | ✅ cuota 5 MB (la de Ajustes) + 10 % para acuses; los míos no cuentan; ≤ 500 elementos / 256 KB por sesión (Normal), 1 sesión por ID efímero cada 10 min, máx. 4 enlaces |
| Acuses y contador (§4) | `Receipts.kt`, `MuleBox`, `Messages` | ✅ secreto en `FIELD_CUSTOM_META["ack"]`, purga en las mulas, ✅ en el remitente, bitmap de 16 B por OR; interruptores `mesh.receipts` y `mesh.counter` (activados) |
| Integración con `Messages` | `Messages.kt`, `MessagesMesh.kt` | ✅ `CarriedItem`, `SentItem` y el documento JSON ganan campos opcionales: los archivos viejos se leen igual y una versión vieja ignora los nuevos |
| Simulador | `androidUnitTest/.../mesh/MeshSim.kt` | ✅ N móviles con tuberías falsas y encuentros al azar |
| Transporte BLE, FGS, permisos, UI, notificaciones, diagnóstico | ver §13 | ✅ rama `feat/mesh-ble`; falta la prueba en móviles reales ([PRUEBA_MESH.md](PRUEBA_MESH.md)) |
| Tablón (§5) con sello de trabajo propio | `Board.kt`, ver §14 | ✅ rama `feat/tablon` |
| Sellos de trabajo en mensajes (§3.6), destino oculto | — | ⏳ más adelante (el sobre ya admite `stamp`) |

**Resultados de los tests** (unitarios, JVM): cadena A → B → C con acuse de vuelta y purga; 20 móviles, 40 mensajes y 600 encuentros al azar con MTU variables y cuota de 30 KB: **40/40 entregados una sola vez, 40/40 acuses en el remitente, 0 copias sobrantes**, cuota respetada; el contador llega al remitente (~5 con 5 móviles reales); caducados descartados; tramas alteradas o basura (miles al azar) terminan la sesión sin excepciones; el mensaje de referencia de LXMF Python (m1) cruza dos mulas **sin cambiar un byte** y lo abre el lector de siempre.

### Desviaciones y concreciones respecto al texto anterior

| Tema | Diseño | Implementado | Por qué |
|---|---|---|---|
| Tamaño del acuse | 50 B (tid + secreto + caducidad) | cuerpo 48 B; caducidad en la cabecera común → **56 B** en el cable | un solo formato de sobre, sin campos duplicados |
| ID de un acuse | — | SHA-256(0x02 ‖ cuerpo) | único y sin chocar con el `transient_id` |
| Mensajes de sesión | `HELLO`, `FILTER`, `ITEM`, `DONE` | + `SKETCHES` (≤ 128 × 24 B), `FIN`, `ERROR` | sin `SKETCHES` el contador nunca vuelve al remitente (el filtro evita reenviar lo que ya tiene); `FIN` confirma la recepción antes de contar 🤝 |
| Filtro | IDs que tengo | + los `tid` ya entregados ("lápidas") | evita que nos vuelvan a ofrecer un mensaje purgado |
| Negociación de versión | "versión" en `HELLO` | `"OAM"` + versión mín./máx. en claro en el 1.er mensaje Noise (va al hash del handshake); la elegida, cifrada en el 2.º; prólogo `OffArk-OAM` | se decide antes de cifrar y queda autenticado |
| Tramas | tramas de longitud fija por MTU | sin cabecera por trama: flujo de registros cortado al tamaño del enlace | GATT/L2CAP ya son fiables y ordenados; cualquier alteración rompe la etiqueta AEAD y corta la sesión |
| Filtro grande | — | máx. 24 KB (~16 500 IDs, los más recientes primero) | un solo registro; lo que no quepa solo provoca duplicados que se descartan |
| Errores dentro de un `ITEM` | — | se salta el elemento; 3 malformados seguidos cierran la sesión; pasar del límite anunciado cierra con `LIMIT` | — |
| Cuándo se emite el acuse | "al abrir el mensaje" | al descifrarlo (llegue por mesh o por QR) | automático; el usuario no tiene que abrirlo |
| Interruptor de acuses | remitente "sin acuse" | también el destinatario: con él apagado no revela acuses | coherente con "desactivarlo por privacidad" |
| Contador | bit de cada mula | también el del remitente | N = móviles que lo tienen, incluido el mío |
| `CarriedItem` | guardar bytes en vez del URI | sigue el URI `lxm://` + campos del sobre + `bytes` (lo que cuenta la cuota) | compatibilidad con la pantalla del QR y con el JSON guardado |
| Llevados por QR | `created_day` = hoy, **90 días** (decisión del propietario, 18 nov: que duren mientras haya espacio) | igual (antes: 90 días desde que lo recibí). Los guardados antes de la mesh conservan sus 90 días | la caducidad real la pone el remitente; corrige la cadena "para siempre" |
| Desalojo por QR | más antiguo primero | el mismo orden que la mesh (más extendido → más antiguo → sin sello) | una sola política |
| Saltos | descartar > 32 | quien recibe suma 1; se rechaza lo que llega con 32 | — |

### Preguntas abiertas

- ¿Acuse al descifrar (ahora) o cuando el usuario abre el mensaje? Lo segundo revela menos (si nunca lo mira, no hay acuse) pero retrasa el ✅.
- Caducidad: **90 días por defecto** (SOS 3) en lo enviado y en lo llevado por QR, por decisión del propietario (18 nov): que los mensajes duren mientras haya espacio; la cuota de la mula borra primero los más difundidos y antiguos.
- `MeshDay` es UTC: un mensaje creado a las 00:30 en España cuenta del día anterior (±1 día de margen ya aceptado).
- Cuota de acuses: 10 % (500 KB con 5 MB ≈ 9 000 acuses). Revisar con datos reales.
- ✅ Resuelto en §13: el servicio mantiene **un** `MessagesMesh.Bridge` (`MessagesMeshStore`) y hace `commit` + reapertura cuando no hay ninguna sesión en marcha.

## 13. Bluetooth, servicio y pantallas (rama `feat/mesh-ble`)

> Nov 2026. Detalle técnico y comandos en `app/README.md` → "Mesh". Sin dependencias nuevas; sin código de terceros (ni de Bitchat).

| Pieza | Dónde | Estado |
|---|---|---|
| Motor (decide a quién conectar, lanza sesiones, guarda) | `mesh/MeshEngine.kt`, `mesh/MeshPeers.kt` (common) | ✅ un solo hilo (el principal); probado en JVM con radios falsas |
| Transporte BLE | `androidMain/.../mesh/ble/BleTransport.kt` | ✅ anuncio legacy conectable (UUID `3480c7f0-0a02-4c1b-84f7-3831facc9e42` + potencia TX, 24/31 B) y respuesta de escaneo de 13 B (31/31); escaneo filtrado; GATT servidor y cliente en cada móvil; `rx` = escritura con respuesta (control de flujo), `tx` = notificación (una a una); MTU 517 → tramas de 512 B |
| Servicio | `MeshService` (FGS `connectedDevice`), `MeshBootReceiver` | ✅ notificación fija "OffArk mesh activa · N móviles cerca", "Apagar", arranque tras reinicio/actualización solo si estaba activada, detección de cierres, avisos de mensaje nuevo, 🤝 y ✅ |
| Pantallas | `messages/ui/MeshUi.kt` | ✅ explicación + permisos al entrar en Mensajes la 1.ª vez (DM2), guía de batería por marca, estado, ajustes, Enviados con 🤝/🔁/✅, tarjeta en la home, QR como "Por QR (sin mesh)" |
| Versión de prueba | `MeshTestKit`, `MeshDiag`, tarea `meshTestApk` | ✅ "Probar la mesh", "Diagnóstico mesh", "Enviar 50 de prueba", "Guardar informe" (JSON en Mi kit o "guardar como"), `offark-mesh-prueba.apk` |
| L2CAP CoC | — | ⏳ M4: GATT basta para v1 y funciona desde Android 8 |

### Ciclo de trabajo implementado

| Perfil | Escaneo | Anuncio | Enlaces | Nueva sesión con el mismo par |
|---|---|---|---|---|
| **Normal** (por defecto, app en segundo plano) | continuo `LOW_POWER` filtrado (con la pantalla apagada Android lo deja en 512 ms / 10,24 s) | ~1 s, potencia media | 4 | 1 min después de un cambio; 10 min si no hay resumen |
| Activo (app en pantalla) | `BALANCED` | 250 ms | 4 | 20 s después de un cambio; sin presupuesto práctico |
| **Ahorro** | 10 s cada 5 min | ~1 s, potencia baja | 2 | 5 min después de un cambio; 30 min |
| Prueba (prueba automática en marcha) | `LOW_LATENCY` | 100 ms | 4 | 5 s después de un cambio |

### Prueba entre dos emuladores (este PC)

**Funciona.** Con el emulador 36.2.12, el Bluetooth virtual (netsim; `netsimd.exe` arranca con el primer emulador) une a todos los emuladores del PC **sin opciones especiales**. Segundo AVD `OffArk_Mesh_B` creado copiando el `config.ini` del existente (4 núcleos, 2 GB, datos propios). Comprobado (API 36): anuncio + escaneo filtrado con respuesta de escaneo, GATT en los dos sentidos con MTU 517, Noise + sincronización, primer intercambio a los ~2,4 s de empezar la prueba, 50 mensajes de prueba en ~1,9 s (**~9 KB/s**), acuse de vuelta (✅), mensaje para un tercero llevado por el otro emulador (🤝 1 · 🔁 2), notificaciones, y reinstalar la app → `MY_PACKAGE_REPLACED` rearranca el servicio y el hueco queda como "cierre" con su motivo. El emulador da un RSSI de **+20 dBm** (falso): la distancia sale "?". Coste: ~2–2,6 GB de RAM y ~30–37 % de un núcleo por emulador en reposo.

No se puede medir en emulador (queda para [PRUEBA_MESH.md](PRUEBA_MESH.md)): batería, pantalla apagada horas (Doze), fabricantes que cierran apps, alcance real y chips distintos.

### Desviaciones y concreciones

| Tema | Diseño | Implementado | Por qué |
|---|---|---|---|
| Frecuencia por par | 1 sesión por ID efímero cada 10 min | sin cambios en ningún lado no se conecta nunca; con un cambio, al cabo de 1 min (Normal); 10 min solo si no llegó el resumen | que un mensaje recién escrito no espere 10 min con alguien al lado; los resúmenes iguales ya evitan el gasto |
| GATT | `rx` write **without** response | write **with** response | la respuesta es el control de flujo (sin colas que se pierdan) |
| Respuesta de escaneo | se reinicia el anuncio al cambiar el resumen | `setScanResponseData` sin reiniciar (máx. 1 cada 2 s); reinicio (y MAC nueva) solo al rotar el ID cada 15 min | Android limita los reinicios. Medido en emulador: el otro móvil ve la respuesta nueva en ~1–2 s (escaneo `ALL_MATCHES`). Si un escáner no la viera, cubre el "plan B" de abajo |
| Quién conecta | solo el de ID menor | el de ID menor; el otro, como plan B, si los resúmenes llevan distintos 1,5 × la espera (90 s en Normal) y nadie ha venido | un cambio nunca se queda sin viajar porque el otro escáner no lo vea |
| Sin anuncio (móviles que no pueden anunciarse) | — | ese móvil conecta siempre, aunque su ID sea mayor | nadie lo puede encontrar |
| Mensajes de prueba | — | LXMF real a una identidad de prueba **pública**, 1 día de vida, sin acuse ni contador | prueban el camino real de la mula sin tocar la bandeja |
| Permiso de batería | `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (permiso `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), con la lista de ajustes y la ficha de la app como respaldo | permitido en APK/F-Droid (DM9); revisar antes de Google Play |

### Reconexión con un móvil ya sincronizado (rama `fix/mesh-reconexion`)

> Nov 2026. Síntoma (§14): con dos emuladores ya sincronizados, una lápida del tablón no viajó en 10 min; el siguiente encuentro llegó con la rotación del ID a los ~15 min. Afecta igual a un mensaje nuevo entre móviles ya sincronizados.

**Lo que no era.** Medido con registros en los dos emuladores: Android **sí** entrega la respuesta de escaneo nueva de un móvil ya visto (escaneo `CALLBACK_TYPE_ALL_MATCHES`, `setReportDelay(0)`): el otro la ve a los ~1–2 s de `setScanResponseData`, y el de ID menor conecta en cuanto pasa la espera. El anuncio sigue activo después de cada conexión.

**Causas encontradas:**

| # | Dónde | Qué pasaba | Efecto |
|---|---|---|---|
| 1 | `Tablon.delete` / `Messages.mutateAndSave` | La pantalla lanzaba el borrado en el ámbito de la **tarjeta del aviso**. El bloque quita el aviso de la lista → la tarjeta desaparece → su ámbito se cancela **a mitad del guardado**: el fichero se escribía, pero `version++`, el aviso a la mesh (`poke`) y `reload()` no llegaban. La mesh seguía con la foto anterior (mismo resumen) hasta que otro cambio o un reinicio del proceso volvía a leer el almacén. Depende de cuánto tarda la escritura frente al repintado: a veces sí y a veces no (reproducido en emulador: borrar y salir a la pantalla de inicio → resumen sin cambiar durante > 2 min; tras reinstalar, la lápida salió sola) | **La "lápida que no viaja" de §14** |
| 2 | `MeshEngine` (contador de enlaces) | Si un móvil se veía a veces **sin** su respuesta de escaneo (frecuente en móviles reales con escaneo de bajo consumo), se trataba como otro móvil (`mac:…`) y se pedía una segunda conexión a la misma dirección. La radio la rechaza ("already connected") y ese fallo **borraba el registro de la primera**: al llegar su enlace se cerraba sin descontarlo. Quedaba `links` = 1 para siempre y ese ID marcado "conectando": no se volvía a conectar con él hasta que rotaba (15 min), y con `links` > 0 el motor **nunca** volvía a leer el almacén (ni guardaba lo recibido) | Reproducido en JVM con radios falsas (test nuevo) |
| 3 | `MeshEngine.maybeConnect` (fragilidad) | La decisión de conectar solo se tomaba **al ver un anuncio**. Un escáner que informa de un móvil solo cuando su anuncio cambia (cachés de respuesta de escaneo, "primera coincidencia") perdía un cambio llegado dentro de la espera de 1 min, y el móvil que cambiaba, si no era el de ID menor, nunca podía conectar | Reproducido en JVM (test nuevo) |

**Arreglo:**

- `Messages.mutateAndSave` y `save` no se pueden cancelar una vez empezados (`NonCancellable`): el cambio en memoria ya es visible, así que guardado, versión y aviso a la mesh van siempre juntos. `Tablon.delete` entero (también el sello de trabajo) termina aunque se cierre la pantalla.
- Enlaces **derivados**, no contados: `links = conexiones pendientes + sesiones en marcha`; nunca dos enlaces a la misma dirección; una vista sin respuesta de escaneo en una dirección ya conocida es ese mismo ID (no un `mac:` nuevo); una marca "conectando" de más de 60 s ya no bloquea.
- **Revisión sin anuncio**: al cambiar mi resumen, en cada tick (15 s) y, mientras algún móvil cercano tenga un resumen distinto, cada 5 s (solo CPU, sin radio), el motor vuelve a decidir con lo último que vio de cada móvil reciente (visto dentro de la ventana de "cerca": 2 min Normal, 6 min Ahorro). Así la sesión sale justo al acabar la espera aunque el escáner no vuelva a informar.
- **Plan B ("poke")**: el de ID mayor también conecta si los resúmenes llevan distintos 1,5 × la espera (90 s en Normal, 30 s en Activo, 7,5 min en Ahorro) y ya pasó la espera desde su última sesión con él. Normalmente el de ID menor llega antes y el plan B no se usa (en el diagnóstico sale como `fallback-connect`). Si dos móviles no pueden igualar sus resúmenes (avisos de un autor que uno oculta, cuota llena…), el plan B hace como mucho una sesión de más por ID (la regla "nada cambió desde la última sesión" lo para).
- No se reinicia el anuncio al cambiar el resumen: medido que no hace falta, y cada reinicio cambia la MAC y cuenta para el límite de Android.

**Medido en los dos emuladores** (API 36, netsim; A = el de ID mayor, el que no conecta; B en segundo plano, perfil Normal):

| Prueba | Tiempo |
|---|---|
| Mensaje A → B con los dos sincronizados y sin sesión en el último minuto | **1,3–1,4 s** desde "Enviar" (dos veces) |
| Acuse ✅ de vuelta (cambio en B dentro de la espera de 1 min) | **61–62 s** (la espera de 1 min + ~1 s) |
| Borrar un aviso en A y salir a inicio 1 s después (el caso que fallaba), 25 s después de otra sesión | lápida en B a los **27 s** (sale al acabar la espera de 1 min desde la sesión anterior, lanzada por la revisión sin anuncio) |
| Publicar un aviso / borrar con la app abierta | 1,7 s / ~1 s tras el sello |

El sello de 18 bits tardó en el emulador entre ~0,5 y ~9 s (azar del sello y CPU emulada), mucho más que los 17–42 ms del PC: hay que medirlo en un móvil real ([PRUEBA_MESH.md](PRUEBA_MESH.md)).

**Batería:** sin cambios de radio (mismo escaneo, mismo anuncio, ningún reinicio nuevo). Lo añadido es CPU: una revisión cada 5 s solo mientras un móvil cercano tenga un resumen distinto (unas pocas comparaciones de 4 B), y como mucho una conexión de más (plan B) por par y cambio, con la misma espera mínima que antes por perfil (1 min Normal, 5 min Ahorro). En Ahorro la revisión puede conectar fuera de la ventana de escaneo con un móvil visto en los últimos 6 min; si ya no está, falla y aplica la espera exponencial de siempre.

Tests nuevos en `MeshEngineTest`: `syncedPhonesMeetAgainWhenScanResponsesGoMissing` (sin el arreglo queda un enlace abierto para siempre), `aChangeDuringTheWaitIsNotLostWithDedupingScanners` (sin el arreglo la respuesta nunca llega), `peerTableFallbackAndStaleConnecting`. La radio falsa ahora rechaza una segunda conexión a la misma dirección y tarda 100 ms en dar el enlace, como `BleTransport`.

### Preguntas abiertas

- Al reiniciarse el proceso (cierre o actualización) la prueba automática vuelve al perfil normal; los mensajes de prueba se siguen anotando. ¿Debe recordarse "prueba en marcha"?
- "Borrar mis datos" no apaga la mesh: al volver a usarse, Mensajes crea una identidad nueva y la mesh sigue con ella.
- En Android 8–11 el escaneo puede exigir la ubicación **activada** en algunos fabricantes [?]: hoy no se avisa.

## 14. Tablón, responder y compartir puntos (rama `feat/tablon`)

> Nov 2026. F11 (tablón), F6e (responder, remitentes desconocidos) y F5b/M2c (compartir puntos). Sin dependencias, sin permisos nuevos, sin red; perfiles de batería de la mesh sin cambios. Detalle de pantallas en `app/README.md` → "Tablón".

| Pieza | Dónde | Estado |
|---|---|---|
| Aviso (sobre tipo 3): formato, firma, sello, lectura estricta | `mesh/Board.kt` (`Board`, `BoardNotice`, `BoardCategory`, `BoardPrecision`), `mesh/Envelope.kt` | ✅ |
| Política de la mula del tablón: verificación, límites por autor, lápidas, caducidad, cuota, ocultos | `mesh/Board.kt` (`BoardBox`), `MeshNode.board` | ✅ |
| Capacidad en `HELLO` (`CAP_BOARD`) | `mesh/OamSession.kt` | ✅ solo se envían avisos a quien la anuncia |
| Guardado (dentro del JSON cifrado de Mensajes: "Borrar mis datos" los borra) y puente con la mesh | `messages/Tablon.kt`, `Messages.board`, `MessagesMesh` | ✅ |
| Pantallas: lista (filtros por tipo, más nuevos / más cercanos), nuevo aviso, borrar, ocultar autor, añadir autor a contactos | `messages/ui/BoardUi.kt`, herramienta `tool:tablon` | ✅ |
| Capa del mapa ("Avisos del tablón") y ficha del aviso | `maps/mine/MyMapGeo.kt`, `maps/ui/MapUi.kt`, `MyMapUi.kt` (`BoardMapCard`), iconos en `MapPlatform.android.kt` | ✅ |
| Responder y añadir remitentes desconocidos (F6e) | `messages/SharedPoint.kt` (`SenderKey`), `Messages.kt`, `MessagesUi.kt` | ✅ |
| Compartir puntos por mensaje o tablón (F5b/M2c) | `SharedPoint`, `MsgKind.POINT`, `MyMapUi.kt` (`SharePointDialog`) | ✅ |

### Formato del aviso (sobre tipo 3)

```
envelope: type 3 | flags = STAMP (exactamente) | created_day | ttl_days (1..7) | hops | stamp (32) | len | body
body    = clave pública del autor (64)
        ‖ LXMF "packed": dest (16) = SHA-256("offark.board")[0:16] ‖ source (16) = dirección lxmf.delivery del autor
          ‖ firma Ed25519 (64) ‖ msgpack [timestamp, título "", texto, campos]
campos  : 0xFB CUSTOM_TYPE = "org.offark.board"
          0xFD CUSTOM_META = {"c": categoría, "d": created_day, "t": ttl_days, ["la","lo","p": decimales], ["x": id del aviso que borra]}
          0xFC CUSTOM_DATA = punto compartido (opcional, mismo formato que en los mensajes)
id      = SHA-256(0x03 ‖ body)
sello   = SHA-256("OffArk-board-stamp" ‖ id ‖ stamp) empieza por 18 bits a cero
```

- La cabecera del sobre no va firmada: por eso `created_day` y `ttl_days` se repiten **dentro** de lo firmado y deben coincidir (una mula no puede alargar la vida de un aviso).
- La mula comprueba todo antes de llevarlo: sello (1 hash), dirección = hash de la clave incluida, firma (la misma que LXMF: `dest + source + payload + message_id`), tamaños, categoría, texto ≤ 280 caracteres, fechas. La firma se comprueba **antes** de leer el msgpack.
- Tamaño medido: **316 B** en el cable para un aviso de 37 caracteres con lugar; máximo 1 900 B de cuerpo (280 emojis + un punto).
- Categorías: `aviso` 📢, `agua` 💧, `comida` 🍲, `ayuda` 🙋, `peligro` ⚠️, `buscado` 🔎 (se busca / perdido), `oferta` 🤝.

### Compatibilidad con LXMF

LXMF no tiene tablón ni mensajes públicos sin cifrar a un destino de grupo que podamos reutilizar sin Reticulum (el destino `GROUP` usa una clave simétrica compartida, §5). Por eso es **un tipo propio (3) del sobre OAM**, con dos concesiones a LXMF: el cuerpo es un mensaje LXMF "packed" válido (misma firma, mismo `message_id`, campos LXMF estándar `CUSTOM_TYPE`/`CUSTOM_META`/`CUSTOM_DATA`), así que un puente futuro podría entregarlo a cualquier lector LXMF que conozca la clave; y el destino es una dirección fija derivada como las de LXMF (no es un destino Reticulum real: nadie tiene su clave privada). Sideband/Columba **no** ven los avisos (no hablan OAM). Los móviles con una versión anterior de OffArk tampoco: no anuncian `CAP_BOARD` en `HELLO` y nunca se les envían (para ellos un tipo 3 es un elemento mal formado y 3 seguidos cortan la sesión; probado con `SessionConfig(caps = 0)`).

### Antispam: decisiones

| Medida | Valor | Por qué |
|---|---|---|
| Sello de trabajo | 18 bits (2^18 hashes de media). Medido en el PC (JVM): **17–42 ms** por aviso; comprobarlo, 0,55 µs. En un móvil de gama baja se espera < 1 s [?] | Encarece el spam masivo sin molestar a quien publica un aviso. No es el sello LXMF (va ligado a un destino y es mucho más caro) |
| Por autor y día de creación | ≤ 5 avisos y ≤ 5 lápidas aceptados por cada móvil | Lo pedido. Un autor que borra y vuelve a publicar queda acotado a ~10/día |
| Vivos por autor | ≤ 10 | Con 7 días × 5 serían 35 |
| Caducidad | **Cambiado el 21 nov 2026 (dueño):** 1–180 días, por defecto según la categoría (personas 180, refugio 90, aviso/ayuda/busco/ofrezco 60, agua/comida 30, peligro 14); el autor puede renovar («Sigue vigente») | Encontrar a la familia lleva meses; la antigüedad se muestra y el autor renueva o borra |
| Cuota | **4 MB** (21 nov 2026; antes 1 MB) propia en cada móvil (~12 000 avisos), aparte de los 5 MB de mensajes | Que el tablón nunca expulse mensajes privados. El diseño (§5) decía 256 KB: se quedaba corto para un refugio grande |
| Desalojo | primero los más antiguos, luego los que más han viajado; los míos nunca | Lo reciente y cercano es lo útil |
| Ocultar a este autor | solo en mi móvil: no se muestran **ni se llevan** | Una mula no tiene por qué cargar con spam que ya ha identificado |
| Sybil (muchas identidades) | sin defensa completa offline | El sello y la cuota acotan el daño a "se pierden avisos viejos", igual que con los mensajes (§3.6) |
| Lo que no hacemos | sin firmas de apoyo de contactos ni zona geohash (§5) | La UI ya distingue "Tú / Ana (contacto) / Desconocido · código"; el radio de la mesh ya es local |

### Privacidad: decisiones

- **Firmado con la identidad de mensajes**: tus contactos reconocen tus avisos ("Ana (contacto)") y pueden escribirte. Contrapartida: todos tus avisos llevan la misma dirección (enlazables entre sí) y quien tenga tu `lxma://` sabe que son tuyos. Se dice en la pantalla. Alternativa futura: "publicar anónimo" con una clave de un solo uso (pierde el límite por autor).
- **Lugar redondeado a 3 decimales** (~110 m norte-sur, ~85 m este-oeste en España) **antes** de firmar; el autor puede elegir "Exacto" (5 decimales) o "Sin lugar". Lo mismo para el punto compartido dentro del aviso. Por defecto se usa la última posición guardada (no se enciende el GPS).
- **Alijos, casas y puntos de encuentro**: al publicarlos en el tablón sale un aviso fuerte ("TODO EL MUNDO CERCA VERÁ DÓNDE ESTÁ") y se sugiere "Enviar a un contacto".
- El aviso lleva la hora exacta de publicación (timestamp LXMF): sirve para "hace 20 min"; no se redondea.
- Borrar no deshace lo leído: la lápida solo evita que siga difundiéndose.

### Responder y remitentes desconocidos (F6e)

Un mensaje LXMF "en papel" solo trae el **hash** de origen, no la clave pública; Sideband aprende las claves por los anuncios de Reticulum, que no tenemos. Decisión: OffArk mete su clave pública (64 B, la misma de su QR de contacto) en `FIELD_CUSTOM_META["pk"]`, **dentro del cifrado** (solo la ve el destinatario; las mulas no). Activado por defecto con el interruptor **"Incluir mi tarjeta de contacto"** (Ajustes → Red mesh): si escribes a alguien es para que te pueda contestar; cuesta ~70 B. Al recibir: si la clave da la dirección de origen y verifica la firma del mensaje, se guarda (`InboxItem.senderKey`) y la pantalla ofrece "Añadir como contacto" con el código de 8 cifras para compararlo en voz alta; si no viene (Sideband, o el interruptor apagado), "pídele su QR de contacto". Desde el tablón también se puede añadir al autor (su clave va en el aviso). "Responder" abre el editor con el contacto elegido.

### Compartir puntos (F5b / M2c)

"Compartir" en la ficha de un punto del mapa abre tres opciones: como texto (lo de antes), **enviar a un contacto** (mensaje LXMF cifrado, `CUSTOM_TYPE = "org.offark.point"`, `CUSTOM_DATA = {n, t, la, lo, s, c, o}`: nombre, tipo, coordenadas, estado, "comprobado el", nota; el texto del mensaje repite lo esencial y un `geo:` para Sideband) o **publicar en el tablón** (categoría según el tipo: agua, comida, peligro, ofrezco para provisiones; aviso para el resto). Quien lo recibe ve "Añadir a mis puntos" y "Ver en el mapa".

### Pruebas (`androidUnitTest/.../mesh/BoardTest.kt`)

| Prueba | Resultado |
|---|---|
| Formato: ida y vuelta, redondeo ~100 m / exacto / sin lugar, punto dentro, límites (281 caracteres, 8 días), 280 emojis caben | ✅ |
| Falsificaciones: texto cambiado (con sello rehecho), clave cambiada, `ttl`/`created_day` de la cabecera alterados, sin sello, flags/ttl del sobre | ✅ todas rechazadas |
| Fuzz: 20 000 sobres tipo 3 al azar, mutados o cortados → `Envelope.decode`, `Board.parse`, `BoardBox.offer`; msgpack con longitudes enormes y anidamiento profundo | ✅ solo errores de formato; como mucho 1 mutante aceptado (el byte `hops`, que no cambia el id) |
| Límite por autor: 7 → 5 aceptados; 4 días × 5 → 10 vivos; lápidas 7 → 5 | ✅ |
| Lápida antes o después del aviso; otro autor no puede borrarlo; caducidad; autor oculto; cuota (los más viejos fuera, los míos nunca) | ✅ |
| Simulador, 8 móviles, encuentros al azar: el aviso llega a los 8 (con un mensaje privado viajando a la vez y su acuse de vuelta); la lápida lo borra de los 8; una copia vieja ofrecida otra vez se rechaza; a los 3 días no queda nada | ✅ |
| Spammer con 30 avisos propios: cada uno de los otros 5 móviles guarda exactamente 5 | ✅ |
| Móvil con versión anterior (`caps = 0`): sesión completa, 0 rechazados, recibe su mensaje, 0 avisos | ✅ |
| Punto compartido + clave del remitente por una mula (A → mula → B): el punto llega igual, la clave es la de A, el acuse vuelve; una clave ajena se ignora | ✅ |

**Dos emuladores** (OffArk_Mesh_B en inglés ↔ el otro en español con Noche roja, BLE de netsim): un aviso de agua publicado en B apareció en A a los ~20 s con el nombre del contacto ("X (contacto)"); un aviso de peligro con lugar aproximado sale en el mapa como cuadrado rojo con su ficha. La lápida de B **no** llegó a A en los 10 min siguientes (no hubo encuentro hasta la rotación del ID a los 15 min). ✅ **Resuelto** en la rama `fix/mesh-reconexion` ([§13 → Reconexión](#reconexión-con-un-móvil-ya-sincronizado-rama-fixmesh-reconexion)): no era el Bluetooth, sino que el borrado se cancelaba a mitad del guardado (la tarjeta del aviso desaparecía y con ella su ámbito) y la mesh no se enteraba; además se corrigió una fuga del contador de enlaces que bloqueaba a un par hasta la rotación. Medido después: lápida en el otro emulador a los 27 s (dentro de la espera de 1 min tras la sesión anterior) y mensaje nuevo entre emuladores ya sincronizados en ~1,4 s. Queda comprobarlo en móviles reales.

**Corrección de paso**: el lector msgpack ya no reserva memoria por una longitud declarada mayor que los bytes que quedan ni admite más de 64 niveles de anidamiento (antes, un mensaje dirigido a mí, o ahora un aviso, podía pedir un `List` de 2^31 elementos).

### Preguntas abiertas

- ¿Notificar avisos de **peligro** cercanos (con la mesh en segundo plano)? Hoy no se notifica ningún aviso: solo se ven al abrir el tablón o el mapa.
- ¿Publicar anónimo (clave de un solo uso)? Rompe el límite por autor; habría que subir el sello para esos avisos.
- Medir el sello de 18 bits en un móvil de gama baja ([PRUEBA_MESH.md](PRUEBA_MESH.md)).
- Un punto suelto por QR (sin mensaje) para quien no tiene la mesh.

## 15. Mensajes largos en varios QR (F6b, rama `feat/qr-multiple`)

Un mensaje que no cabe en un QR (papel LXMF > 2 210 bytes) se enseña como **N códigos QR estáticos numerados "QR 1 de N"…**. El que fotografía puede hacerlo **en cualquier orden**; OffArk los junta.

| Tamaño del mensaje en papel | Cómo viaja |
|---|---|
| ≤ 2 210 B | **Un** QR `lxm://` estándar, exactamente igual que antes (Sideband lo lee) |
| 2 211 – 7 200 B | 4 a 10 QR `lxmpart://` (solo OffArk) |
| > 7 200 B | No se puede enviar: "Demasiado largo, incluso repartido en 10 códigos QR" |

**Formato v1** (`messages/QrParts.kt`):

```
"lxmpart://" + base64url sin relleno(
    versión (1 B, = 1)
    id del mensaje (8 B) = SHA-256(papel completo)[0:8]   ← también es la suma de comprobación del todo
    índice (1 B, desde 0)
    total (1 B, 2..10)
    trozo del papel (≤ 720 B; todos iguales salvo el último)
)
```

- Se trocea el **papel ya cifrado y firmado** (igual que el QR único): los trozos no revelan nada más.
- Con 720 B por trozo cada enlace mide ≤ 985 caracteres → cabe en un QR versión 25 con corrección media, más fácil de fotografiar que un QR único y denso.
- Versión desconocida mayor → "hecho con un OffArk más nuevo"; cabecera imposible → "dañado".

**Recepción** (`PartsCollector`): los trozos se guardan cifrados en el almacén de Mensajes (`partials`), así que el progreso **sobrevive a salir de la pantalla** o cerrar la app. Se ignoran los repetidos ("Este QR ya lo tenías"); un trozo con el mismo id pero otro total se ignora como dañado; un trozo de **otro** mensaje se guarda aparte sin mezclarse y se avisa en palabras sencillas. Al tener todos, se comprueba el SHA-256: si no cuadra se descartan todos y se pide repetir. Límite: **5 mensajes a medias**, cada uno se olvida a los **7 días** del último trozo. Al completarse, el mensaje entra exactamente como si fuera un QR único (bandeja, "lo llevo para otra persona", acuse, contacto…).

**Mesh y mula**: el sobre de la mesh (§3.4) solo admite un QR de papel, así que un mensaje largo **no viaja por la red automática**: ni el remitente lo ofrece ni la mula lo pasa por Bluetooth (no tiene sobre; `MessagesMesh.envelopeOf` devuelve null y se salta). Una mula que lo recibe por QR sí lo guarda y lo vuelve a enseñar en varios QR. El secreto de acuse va dentro igualmente: si el destinatario lo lee, el acuse sí vuelve por la mesh. Esto se dice en la pantalla de escribir y en la de los QR.

**Pantallas**: al escribir, a partir de 2 210 B aparece "Mensaje largo: irá en N códigos QR. Solo lo puede leer otro móvil con OffArk (Sideband no) y no viaja por la red automática" y desaparece el botón de la red. El QR se enseña de uno en uno, grande, con Anterior/Siguiente, barra de progreso, "Pasar solo cada 5 segundos" (apagado por defecto) y "Guardar los N como imágenes" (elige carpeta, sin permisos; cada PNG lleva escrito "QR 2 de 4"). "Copiar texto" y "Compartir" siguen dando el enlace `lxm://` completo, que otro OffArk lee pegándolo. Al recibir: diálogo "2 de 4 recibidos · Faltan: 1, 3" con botón "Foto del siguiente", y en Mensajes la tarjeta "Mensajes largos a medias" con su progreso y papelera. Los enlaces `lxmpart://` también abren OffArk desde el lector QR de la cámara del sistema.

**Pruebas** (`androidUnitTest/.../messages/QrPartsTest.kt`): QR único intacto, ida y vuelta (y el mensaje unido se abre), cada trozo cabe en v25-M, tope de 10 y rechazo de más, cualquier orden, repetidos, corrupción (suma que no cuadra, texto dañado, versión nueva), mensajes mezclados, límite y caducidad de los "a medias", y paso por JSON del almacén.

### Preguntas abiertas
- ¿Leer varios QR de una sola foto (p. ej. una hoja impresa con todos)? Hoy, una foto = un QR.
- ¿Elegir varias imágenes a la vez en "Elegir imagen" para leer todos los trozos guardados de golpe?
- Si algún día el sobre de la mesh admite mensajes mayores, los largos podrían viajar también por Bluetooth.
